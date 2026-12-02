package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.data.vault.ArchiveNaming
import com.genoma.shiftrecorder.data.vault.IntegrityReport
import com.genoma.shiftrecorder.data.vault.Labels
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.RecordingGrouping
import com.genoma.shiftrecorder.data.vault.YearStat
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

/**
 * Archivio: quanto spazio occupa la storia, cosa c'e' per anno e per etichetta,
 * se le prove sono ancora integre. Da qui si esporta e, solo con conferma, si libera spazio.
 */
@Composable
fun ArchiveScreen(
    viewModel: ShiftViewModel,
    onBack: () -> Unit,
    onOpenFolders: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var years by remember { mutableStateOf<List<YearStat>>(emptyList()) }
    var used by remember { mutableStateOf(0L) }
    var free by remember { mutableStateOf(0L) }
    var report by remember { mutableStateOf<IntegrityReport?>(null) }
    var checking by remember { mutableStateOf(false) }
    var exportTarget by remember { mutableStateOf<Pair<List<RecordingEntity>, String>?>(null) }
    var purgeTarget by remember { mutableStateOf<YearStat?>(null) }
    val recordingsFlow by viewModel.recordings.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        years = viewModel.yearStats()
        used = viewModel.vaultBytes()
        free = viewModel.freeSpaceBytes()
    }

    val all = recordingsFlow
    val labels = remember(all) {
        all.flatMap { it.labelList }.groupingBy { it }.eachCount().toList()
            .sortedByDescending { it.second }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = stringResource(R.string.day_back))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.archive_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.archive_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            // In cima, con freccia: i fascicoli sono una stanza dell'archivio, non un'icona in piu' nella testata.
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("folders_entry")
                    .clickable(onClick = onOpenFolders),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(22.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.folders_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            stringResource(R.string.folders_entry_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            CloudCard(viewModel = viewModel)
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.archive_space_title), fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(R.string.archive_space_used, formatBytes(used)),
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        stringResource(R.string.archive_space_free, formatBytes(free)),
                        fontFamily = FontFamily.Monospace,
                    )
                    if (free < 500L * 1024 * 1024) {
                        Text(
                            stringResource(R.string.archive_space_critical),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else if (free < 2L * 1024 * 1024 * 1024) {
                        Text(
                            stringResource(R.string.archive_space_low),
                            color = MaterialTheme.colorScheme.tertiary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        stringResource(R.string.archive_never_delete),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.archive_integrity_title),
                            modifier = Modifier.weight(1f),
                            fontWeight = FontWeight.SemiBold,
                        )
                        OutlinedButton(
                            enabled = !checking,
                            onClick = {
                                checking = true
                                scope.launch {
                                    report = viewModel.verifyIntegrity()
                                    checking = false
                                }
                            },
                        ) { Text(stringResource(R.string.archive_integrity_run)) }
                    }
                    val current = report
                    if (current == null) {
                        Text(
                            stringResource(R.string.archive_integrity_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (current.healthy) Icons.Rounded.Verified else Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = if (current.healthy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(
                                    R.string.archive_integrity_result,
                                    current.total,
                                    current.ok,
                                    current.missing,
                                    current.mismatch,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                stringResource(R.string.archive_years_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (years.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.archive_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(years, key = { it.year }) { stat ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${stat.year}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(
                            R.string.archive_year_row,
                            stat.count,
                            formatBytes(stat.bytes),
                            formatDuration(stat.durationMs),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val from = LocalDate.of(stat.year, 1, 1).toEpochDay()
                                    val to = LocalDate.of(stat.year + 1, 1, 1).toEpochDay()
                                    val items = all.filter { RecordingGrouping.dayKey(it.startedAtEpochMs) in from until to }
                                    exportTarget = items to ArchiveNaming.forMonth(stat.year, 0)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.width(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.archive_export_year))
                        }
                        OutlinedButton(onClick = { purgeTarget = stat }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.archive_free_space))
                        }
                    }
                }
            }
        }

        if (labels.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.archive_labels_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    labels.take(4).forEach { (label, count) ->
                        AssistChip(
                            onClick = {
                                scope.launch {
                                    exportTarget = viewModel.recordsByLabel(label) to ArchiveNaming.forContact(label)
                                }
                            },
                            label = { Text("$label · $count") },
                        )
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.archive_labels_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    exportTarget?.let { (records, base) ->
        ExportSheet(
            records = records,
            baseName = base,
            onExport = { list, name, audio, csv, json, manifest ->
                viewModel.buildArchive(list, name, audio, csv, json, manifest)
            },
            onShare = viewModel::shareArchive,
            onDismiss = { exportTarget = null },
        )
    }

    val target = purgeTarget
    if (target != null) {
        PurgeDialog(
            stat = target,
            onDismiss = { purgeTarget = null },
            onExportFirst = {
                scope.launch {
                    val from = LocalDate.of(target.year, 1, 1).toEpochDay()
                    val to = LocalDate.of(target.year + 1, 1, 1).toEpochDay()
                    val items = all.filter { RecordingGrouping.dayKey(it.startedAtEpochMs) in from until to }
                    exportTarget = items to ArchiveNaming.forMonth(target.year, 0)
                    purgeTarget = null
                }
            },
            onConfirm = {
                scope.launch {
                    val from = LocalDate.of(target.year, 1, 1).toEpochDay()
                    val to = LocalDate.of(target.year + 1, 1, 1).toEpochDay()
                    val ids = all
                        .filter { RecordingGrouping.dayKey(it.startedAtEpochMs) in from until to }
                        .map { it.id }
                    viewModel.deleteRecords(ids)
                    years = viewModel.yearStats()
                    used = viewModel.vaultBytes()
                    free = viewModel.freeSpaceBytes()
                    purgeTarget = null
                }
            },
        )
    }
}

@Composable
private fun PurgeDialog(
    stat: YearStat,
    onDismiss: () -> Unit,
    onExportFirst: () -> Unit,
    onConfirm: () -> Unit,
) {
    var armed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.archive_purge_title, stat.year)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        R.string.archive_purge_body,
                        stat.count,
                        formatBytes(stat.bytes),
                    ),
                )
                Text(
                    stringResource(R.string.archive_purge_warning),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!armed) {
                    TextButton(onClick = { armed = true }) {
                        Text(stringResource(R.string.archive_purge_arm))
                    }
                } else {
                    Text(
                        stringResource(R.string.archive_purge_armed),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                TextButton(onClick = onExportFirst) {
                    Text(stringResource(R.string.archive_purge_export_first))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = armed) {
                Text(stringResource(R.string.archive_purge_confirm), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.targets_cancel)) }
        },
    )
}

private fun emptyLabels(): List<String> = Labels.SUGGESTED
