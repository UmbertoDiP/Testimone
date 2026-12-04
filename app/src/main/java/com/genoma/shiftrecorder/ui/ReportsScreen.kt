package com.genoma.shiftrecorder.ui


import android.net.Uri
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.genoma.shiftrecorder.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Tipi di materiale allegabile a una segnalazione append-only.
 */
enum class ReportEvidenceKind(@StringRes val labelRes: Int) {
    AUDIO(R.string.report_kind_audio),
    VIDEO(R.string.report_kind_video),
    IMAGE(R.string.report_kind_image),
    DOCUMENT(R.string.report_kind_document),
    TEXT(R.string.report_kind_note);

    companion object {
        fun fromMimeOrName(mime: String?, name: String?): ReportEvidenceKind {
            val m = mime?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (m.startsWith("audio/")) return AUDIO
            if (m.startsWith("video/")) return VIDEO
            if (m.startsWith("image/")) return IMAGE
            if (m.startsWith("text/plain")) return DOCUMENT
            val ext = name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
            return when (ext) {
                "mp3", "m4a", "aac", "ogg", "opus", "wav", "amr", "3gp" -> AUDIO
                "mp4", "mkv", "mov", "webm", "avi" -> VIDEO
                "jpg", "jpeg", "png", "webp", "gif", "heic" -> IMAGE
                else -> DOCUMENT
            }
        }
    }
}

/**
 * Record di un caso di segnalazione (append-only).
 */
data class ReportCaseRecord(
    val id: String,
    val title: String,
    val description: String,
    val createdAtEpochMs: Long,
    val itemCount: Int = 0,
)

/**
 * Elemento immutabile della timeline di una segnalazione.
 */
data class ReportTimelineItem(
    val id: String,
    val caseId: String,
    val kind: ReportEvidenceKind,
    val title: String,
    val origin: String,
    val sizeBytes: Long,
    val createdAtEpochMs: Long,
    val noteBody: String? = null,
    val sourceUri: String? = null,
)

/**
 * Interfaccia minima contro `data:vault` per operazioni append-only su Segnalazioni.
 */
interface ReportVaultPort {
    fun listCases(): Flow<List<ReportCaseRecord>>
    suspend fun createCase(title: String, description: String): ReportCaseRecord
    fun itemsForCase(caseId: String): Flow<List<ReportTimelineItem>>
    suspend fun addItem(
        caseId: String,
        kind: ReportEvidenceKind,
        title: String,
        origin: String,
        sizeBytes: Long,
        noteBody: String? = null,
        sourceUri: String? = null,
    ): ReportTimelineItem
}

/**
 * Implementazione in-memory append-only di default finche' il repository `data:vault` non e' cablato.
 */
class InMemoryReportVaultPort : ReportVaultPort {
    private val _cases = MutableStateFlow<List<ReportCaseRecord>>(emptyList())
    private val _items = MutableStateFlow<Map<String, List<ReportTimelineItem>>>(emptyMap())

    override fun listCases(): Flow<List<ReportCaseRecord>> = _cases.asStateFlow()

    override suspend fun createCase(title: String, description: String): ReportCaseRecord {
        val record = ReportCaseRecord(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            description = description.trim(),
            createdAtEpochMs = System.currentTimeMillis(),
            itemCount = 0,
        )
        _cases.update { current -> listOf(record) + current }
        return record
    }

    override fun itemsForCase(caseId: String): Flow<List<ReportTimelineItem>> =
        _items.map { map ->
            map[caseId].orEmpty().sortedBy { it.createdAtEpochMs }
        }

    override suspend fun addItem(
        caseId: String,
        kind: ReportEvidenceKind,
        title: String,
        origin: String,
        sizeBytes: Long,
        noteBody: String?,
        sourceUri: String?,
    ): ReportTimelineItem {
        val item = ReportTimelineItem(
            id = UUID.randomUUID().toString(),
            caseId = caseId,
            kind = kind,
            title = title,
            origin = origin,
            sizeBytes = sizeBytes.coerceAtLeast(0L),
            createdAtEpochMs = System.currentTimeMillis(),
            noteBody = noteBody,
            sourceUri = sourceUri,
        )
        _items.update { current ->
            val updated = current[caseId].orEmpty() + item
            current + (caseId to updated)
        }
        _cases.update { list ->
            list.map { c ->
                if (c.id == caseId) c.copy(itemCount = (_items.value[caseId]?.size ?: 0))
                else c
            }
        }
        return item
    }
}

data class ReportsUiState(
    val cases: List<ReportCaseRecord> = emptyList(),
    val selectedCaseId: String? = null,
    val timelineItems: List<ReportTimelineItem> = emptyList(),
    val loading: Boolean = false,
    val busy: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)

/**
 * Schermata Segnalazioni:
 * - Elenco casi con creazione nuovo caso e stato vuoto esplicito.
 * - Dettaglio append-only con timeline cronologica (data/ora, tipo, origine, dimensione)
 *   e azioni per aggiungere file (audio/video/immagine/documento) o nota testuale.
 * - Nessuna azione di modifica o eliminazione sui contenuti gia' acquisiti.
 */
@Composable
fun ReportsScreen(
    viewModel: ShiftViewModel,
    onBack: () -> Unit,
    initialSharedUri: Uri? = null,
    onConsumeSharedUri: () -> Unit = {},
) {
    val reportsState by viewModel.reportsState.collectAsStateWithLifecycle()
    val cases = reportsState.cases
    val selectedCaseId = reportsState.selectedCaseId
    val selectedCase = remember(cases, selectedCaseId) {
        cases.firstOrNull { it.id == selectedCaseId }
    }

    var createDialogOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.loadReportCases()
    }

    LaunchedEffect(selectedCaseId, cases) {
        if (selectedCaseId != null && selectedCase == null && !reportsState.loading) {
            viewModel.closeReportDetail()
        }
    }

    BackHandler(enabled = selectedCase != null) {
        viewModel.closeReportDetail()
    }

    if (selectedCase != null) {
        ReportCaseDetailScreen(
            reportCase = selectedCase,
            items = reportsState.timelineItems,
            busy = reportsState.busy,
            errorMessage = reportsState.errorMessage,
            statusMessage = reportsState.statusMessage,
            initialSharedUri = initialSharedUri,
            onConsumeSharedUri = onConsumeSharedUri,
            onBack = { viewModel.closeReportDetail() },
            onAddUri = { uri, origin ->
                viewModel.addReportItemFromUri(selectedCase.id, uri, origin)
            },
            onAddTextNote = { title, body ->
                viewModel.addReportTextNote(selectedCase.id, title, body)
            },
            onClearMessages = { viewModel.clearReportMessages() },
        )
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 16.dp)
                .testTag("reports_screen"),
            contentPadding = PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionScreenHeader(
                    title = stringResource(R.string.report_title),
                    subtitle = stringResource(R.string.report_subtitle),
                    backContentDescription = stringResource(R.string.report_back_calendar),
                    onBack = onBack,
                    action = {
                        IconButton(
                            onClick = { createDialogOpen = true },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("reports_create_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.report_new),
                            )
                        }
                    },
                )
            }

            reportsState.errorMessage?.let { err ->
                item {
                    ReportBannerCard(
                        text = err,
                        isError = true,
                        onDismiss = { viewModel.clearReportMessages() },
                    )
                }
            }

            reportsState.statusMessage?.let { status ->
                item {
                    ReportBannerCard(
                        text = status,
                        isError = false,
                        onDismiss = { viewModel.clearReportMessages() },
                    )
                }
            }

            if (cases.isEmpty()) {
                item {
                    SectionEmptyStateCard(
                        title = stringResource(R.string.report_empty_title),
                        body = stringResource(R.string.report_empty_body),
                        testTag = "reports_empty_state",
                    )
                }
            } else {
                items(cases, key = { it.id }) { reportCase ->
                    ReportCaseRow(
                        reportCase = reportCase,
                        onOpen = { viewModel.openReportDetail(reportCase.id) },
                    )
                }
            }

            item {
                SectionPrimaryCta(
                    label = stringResource(R.string.report_new),
                    icon = Icons.Rounded.Report,
                    onClick = { createDialogOpen = true },
                    testTag = "reports_new_cta",
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.report_integrity_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (createDialogOpen) {
        CreateReportCaseDialog(
            onConfirm = { title, description ->
                viewModel.createReportCase(title, description)
                createDialogOpen = false
            },
            onDismiss = { createDialogOpen = false },
        )
    }
}

@Composable
private fun ReportCaseRow(
    reportCase: ReportCaseRecord,
    onOpen: () -> Unit,
) {
    Card(
        onClick = onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .testTag("report_case_row_${reportCase.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Report,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = reportCase.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (reportCase.description.isNotBlank()) {
                    Text(
                        text = reportCase.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stringResource(
                        R.string.report_created_line,
                        formatReportTimestamp(reportCase.createdAtEpochMs),
                        reportCase.itemCount,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AppendOnlyBadge()
        }
    }
}

@Composable
private fun ReportCaseDetailScreen(
    reportCase: ReportCaseRecord,
    items: List<ReportTimelineItem>,
    busy: Boolean,
    errorMessage: String?,
    statusMessage: String?,
    initialSharedUri: Uri?,
    onConsumeSharedUri: () -> Unit,
    onBack: () -> Unit,
    onAddUri: (Uri, String) -> Unit,
    onAddTextNote: (String, String) -> Unit,
    onClearMessages: () -> Unit,
) {
    var addSheetOpen by rememberSaveable { mutableStateOf(false) }
    var textNoteDialogOpen by rememberSaveable { mutableStateOf(false) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            onAddUri(uri, "file_picker")
        }
    }

    LaunchedEffect(initialSharedUri, reportCase.id) {
        if (initialSharedUri != null) {
            onAddUri(initialSharedUri, "share")
            onConsumeSharedUri()
        }
    }

    val orderedTimeline = remember(items) {
        items.sortedBy { it.createdAtEpochMs }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
            .testTag("report_detail_screen"),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionScreenHeader(
                title = reportCase.title,
                subtitle = stringResource(
                    R.string.report_created_line,
                    formatReportTimestamp(reportCase.createdAtEpochMs),
                    orderedTimeline.size,
                ),
                backContentDescription = stringResource(R.string.report_back_list),
                onBack = onBack,
                action = { AppendOnlyBadge() },
            )
        }

        if (reportCase.description.isNotBlank()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Text(
                        text = reportCase.description,
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        errorMessage?.let { err ->
            item {
                ReportBannerCard(
                    text = err,
                    isError = true,
                    onDismiss = onClearMessages,
                )
            }
        }

        statusMessage?.let { status ->
            item {
                ReportBannerCard(
                    text = status,
                    isError = false,
                    onDismiss = onClearMessages,
                )
            }
        }

        item {
            SectionPrimaryCta(
                label = stringResource(R.string.report_add_material),
                icon = Icons.Rounded.Add,
                enabled = !busy,
                onClick = { addSheetOpen = true },
                testTag = "report_add_material_btn",
            )
        }

        item {
            Text(
                text = stringResource(R.string.report_timeline_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (orderedTimeline.isEmpty()) {
            item {
                SectionEmptyStateCard(
                    title = stringResource(R.string.report_timeline_empty_title),
                    body = stringResource(R.string.report_timeline_empty_body),
                    testTag = "report_timeline_empty",
                )
            }
        } else {
            items(orderedTimeline, key = { it.id }) { entry ->
                ReportTimelineRow(item = entry)
            }
        }
    }

    if (addSheetOpen) {
        AddReportMaterialDialog(
            onPickMediaFile = {
                addSheetOpen = false
                filePickerLauncher.launch(
                    arrayOf(
                        "audio/*",
                        "video/*",
                        "image/*",
                        "application/pdf",
                        "text/plain",
                        "*/*",
                    ),
                )
            },
            onWriteTextNote = {
                addSheetOpen = false
                textNoteDialogOpen = true
            },
            onDismiss = { addSheetOpen = false },
        )
    }

    if (textNoteDialogOpen) {
        AddTextNoteDialog(
            onConfirm = { noteTitle, noteBody ->
                onAddTextNote(noteTitle, noteBody)
                textNoteDialogOpen = false
            },
            onDismiss = { textNoteDialogOpen = false },
        )
    }
}

@Composable
private fun ReportTimelineRow(item: ReportTimelineItem) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("report_timeline_item_${item.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReportKindBadge(kind = item.kind)
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatReportTimestamp(item.createdAtEpochMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (!item.noteBody.isNullOrBlank()) {
                Text(
                    text = item.noteBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.report_origin, reportOriginLabel(item.origin)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "·",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.report_size, formatBytes(item.sizeBytes)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ReportKindBadge(kind: ReportEvidenceKind) {
    val (container, content, icon) = when (kind) {
        ReportEvidenceKind.AUDIO -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            Icons.Rounded.AudioFile,
        )
        ReportEvidenceKind.VIDEO -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Rounded.VideoFile,
        )
        ReportEvidenceKind.IMAGE -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Rounded.Image,
        )
        ReportEvidenceKind.DOCUMENT -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.Description,
        )
        ReportEvidenceKind.TEXT -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Rounded.NoteAdd,
        )
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = container,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(kind.labelRes),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = content,
            )
        }
    }
}

@Composable
private fun AppendOnlyBadge() {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            text = stringResource(R.string.report_append_only),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun ReportBannerCard(
    text: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val container = if (isError) MaterialTheme.colorScheme.errorContainer
    else MaterialTheme.colorScheme.secondaryContainer
    val content = if (isError) MaterialTheme.colorScheme.onErrorContainer
    else MaterialTheme.colorScheme.onSecondaryContainer

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = content,
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.report_ok), color = content)
            }
        }
    }
}

@Composable
private fun CreateReportCaseDialog(
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var titleError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_new)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it.take(100)
                        titleError = false
                    },
                    label = { Text(stringResource(R.string.report_case_title)) },
                    placeholder = { Text(stringResource(R.string.report_case_title_hint)) },
                    singleLine = true,
                    isError = titleError,
                    supportingText = {
                        if (titleError) {
                            Text(
                                text = stringResource(R.string.report_case_title_required),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_case_title_input"),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(500) },
                    label = { Text(stringResource(R.string.report_case_desc)) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_case_desc_input"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val clean = title.trim()
                    if (clean.isEmpty()) {
                        titleError = true
                    } else {
                        onConfirm(clean, description.trim())
                    }
                },
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("report_case_confirm_btn"),
            ) {
                Text(stringResource(R.string.report_create))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.report_cancel))
            }
        },
    )
}

@Composable
private fun AddReportMaterialDialog(
    onPickMediaFile: () -> Unit,
    onWriteTextNote: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_add_material)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.report_add_material_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onPickMediaFile,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("report_pick_file_option"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AttachFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.report_file_option))
                }
                OutlinedButton(
                    onClick = onWriteTextNote,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("report_add_note_option"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NoteAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.report_note_option))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.report_close))
            }
        },
    )
}

@Composable
private fun AddTextNoteDialog(
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }
    var bodyError by remember { mutableStateOf(false) }
    val defaultNoteTitle = stringResource(R.string.report_note_option)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_note_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = noteTitle,
                    onValueChange = { noteTitle = it.take(100) },
                    label = { Text(stringResource(R.string.report_note_subject)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_note_title_input"),
                )
                OutlinedTextField(
                    value = noteBody,
                    onValueChange = {
                        noteBody = it.take(2000)
                        bodyError = false
                    },
                    label = { Text(stringResource(R.string.report_note_body)) },
                    minLines = 3,
                    maxLines = 6,
                    isError = bodyError,
                    supportingText = {
                        if (bodyError) {
                            Text(
                                text = stringResource(R.string.report_note_required),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_note_body_input"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanBody = noteBody.trim()
                    if (cleanBody.isEmpty()) {
                        bodyError = true
                    } else {
                        val cleanTitle = noteTitle.trim().ifEmpty { defaultNoteTitle }
                        onConfirm(cleanTitle, cleanBody)
                    }
                },
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("report_note_confirm_btn"),
            ) {
                Text(stringResource(R.string.report_add))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.report_cancel))
            }
        },
    )
}

private fun formatReportTimestamp(epochMs: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(epochMs))

/** Etichetta localizzata dell'origine di un elemento (i codici restano stabili nel vault). */
@Composable
private fun reportOriginLabel(origin: String): String = when (origin) {
    "file_picker" -> stringResource(R.string.report_origin_file_picker)
    "share" -> stringResource(R.string.report_origin_share)
    "manual_note" -> stringResource(R.string.report_origin_manual_note)
    else -> origin
}
