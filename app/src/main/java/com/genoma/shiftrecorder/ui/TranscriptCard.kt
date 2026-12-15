package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.widget.Toast
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.data.vault.TranscriptEntity
import com.genoma.shiftrecorder.data.vault.TranscriptReason
import com.genoma.shiftrecorder.data.vault.TranscriptSummarySource
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.engine.transcription.TranscriptionPolicy
import com.genoma.shiftrecorder.summary.SummaryScheduler
import com.genoma.shiftrecorder.transcription.TranscriptionPrefs
import com.genoma.shiftrecorder.transcription.TranscriptionScheduler
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * La trascrizione dentro il pannello della registrazione: il riassunto in pallini e' il
 * contenuto principale, il testo integrale si apre solo se serve. Nessun numero inventato:
 * la confidenza compare solo se il motore l'ha misurata, la fonte del riassunto e' dichiarata.
 */
@Composable
fun TranscriptCard(
    recordingId: Long,
    durationMs: Long,
    title: String,
) {
    val context = LocalContext.current
    val dao = remember(context) { VaultDatabase.get(context).transcriptDao() }
    val transcript by remember(recordingId) { dao.observeByRecording(recordingId) }
        .collectAsState(initial = null)
    val works by remember(recordingId) {
        WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkFlow(TranscriptionScheduler.workName(recordingId))
    }.collectAsState(initial = emptyList())
    val summaryWorks by remember(recordingId) {
        WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkFlow(SummaryScheduler.workName(recordingId))
    }.collectAsState(initial = emptyList())
    val prefs = remember(context) { TranscriptionPrefs.get(context) }
    val prefsState by prefs.observed.collectAsState()

    val info = works.lastOrNull()
    val running = info != null &&
        (info.state == WorkInfo.State.RUNNING || info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED)
    val progress = info?.progress?.getInt(TranscriptionScheduler.KEY_PROGRESS, 0) ?: 0
    val summaryInfo = summaryWorks.lastOrNull()
    val summaryRunning = summaryInfo != null &&
        (summaryInfo.state == WorkInfo.State.RUNNING ||
            summaryInfo.state == WorkInfo.State.ENQUEUED ||
            summaryInfo.state == WorkInfo.State.BLOCKED)

    val ready = transcript?.takeIf { it.isReady }
    val failed = transcript?.takeIf { !it.isReady }

    // Le trascrizioni nate prima del riassunto resterebbero senza: lo si chiede appena la card
    // mostra un testo pronto e nessuno l'ha ancora calcolato.
    LaunchedEffect(ready?.recordingId, ready?.summary, summaryRunning) {
        val current = ready ?: return@LaunchedEffect
        if (current.summary.isNullOrBlank() && !summaryRunning) {
            SummaryScheduler.enqueue(context, current.recordingId)
        }
    }

    when {
        ready != null -> TranscriptReadyCard(ready, title, summaryRunning)
        running -> TranscriptRunningCard(progress)
        prefsState.modelState == TranscriptionPrefs.MODEL_DOWNLOADING -> TranscriptModelCard(prefsState.modelProgress)
        prefsState.modelState == TranscriptionPrefs.MODEL_FAILED && failed == null -> TranscriptModelFailedCard()
        failed != null -> TranscriptUnavailableCard(failed, durationMs)
        else -> Unit
    }
}

@Composable
private fun TranscriptModelFailedCard() {
    val context = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().testTag("media_transcript_model_failed"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.transcribe_model_failed),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(
                onClick = {
                    TranscriptionScheduler.enqueueModelDownload(context)
                },
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("media_transcript_model_retry"),
            ) {
                Text(stringResource(R.string.transcribe_retry))
            }
        }
    }
}

/**
 * Card della trascrizione pronta. Ordine fisso: intestazione, riassunto, azioni, poi il testo
 * integrale solo su richiesta. Chi legge deve trovare il riassunto senza toccare niente.
 */
@Composable
fun TranscriptReadyCard(
    transcript: TranscriptEntity,
    title: String,
    summaryPreparing: Boolean = false,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var expanded by remember(transcript.id) { mutableStateOf(false) }
    val bullets = transcript.summaryBullets
    val summaryText = bullets.joinToString("\n") { "• $it" }
    val exportLabels = exportLabels()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().testTag("media_transcript_ready"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Subtitles,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.transcribe_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(
                        R.string.transcribe_engine,
                        TranscriptionPolicy.label(transcript.engine),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            transcript.confidenceOrNull?.let { confidence ->
                Text(
                    text = stringResource(
                        R.string.transcribe_confidence,
                        String.format(Locale.getDefault(), "%.2f", confidence),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Il riassunto e' il default: pallini subito leggibili, fonte dichiarata.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Summarize,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.transcribe_summary_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                summarySourceLabel(transcript.summarySource)?.let { source ->
                    Text(
                        text = source,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when {
                bullets.isNotEmpty() -> Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                        .testTag("transcript_summary"),
                )

                summaryPreparing -> Text(
                    text = stringResource(R.string.transcribe_summary_preparing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("transcript_summary"),
                )

                else -> Text(
                    text = stringResource(R.string.transcribe_summary_missing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("transcript_summary"),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("transcript_toggle_full"),
                ) {
                    Icon(
                        if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(
                            if (expanded) R.string.transcribe_toggle_hide else R.string.transcribe_toggle_full,
                        ),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(
                            if (expanded) R.string.transcribe_toggle_hide else R.string.transcribe_toggle_full,
                        ),
                    )
                }
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(summaryText))
                        Toast.makeText(context, R.string.transcribe_summary_copied, Toast.LENGTH_SHORT).show()
                    },
                    enabled = bullets.isNotEmpty(),
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("transcript_copy_summary"),
                ) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.transcribe_summary_copy),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.transcribe_summary_copy))
                }
                TextButton(
                    onClick = {
                        val fileName = TranscriptExport.fileName(transcript.createdAtEpochMs, title)
                        val content = TranscriptExport.content(
                            labels = exportLabels,
                            title = title,
                            createdAtEpochMs = transcript.createdAtEpochMs,
                            durationLabel = formatDuration(transcript.durationMs),
                            engineLabel = TranscriptionPolicy.label(transcript.engine),
                            confidenceOrNull = transcript.confidenceOrNull,
                            bullets = bullets,
                            text = transcript.text,
                        )
                        scope.launch {
                            val saved = withContext(Dispatchers.IO) {
                                TranscriptExport.save(context, fileName, content)
                            }
                            val message = if (saved) {
                                context.getString(R.string.transcribe_download_done, fileName)
                            } else {
                                context.getString(R.string.transcribe_download_failed)
                            }
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("transcript_download"),
                ) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.transcribe_download),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.transcribe_download))
                }
            }

            if (expanded) {
                Text(
                    text = transcript.text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                        .testTag("media_transcript_text"),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(transcript.text))
                        Toast.makeText(context, R.string.transcribe_copy_done, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("media_transcript_copy"),
                ) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.transcribe_copy),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.transcribe_copy))
                }
                TextButton(
                    onClick = { ShareGateway.shareText(context, transcript.text, title) },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("media_transcript_share"),
                ) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.transcribe_share),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.transcribe_share))
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = { TranscriptionScheduler.enqueue(context, transcript.recordingId, force = true) },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("media_transcript_retry"),
                ) {
                    Text(stringResource(R.string.transcribe_retry))
                }
                TextButton(
                    onClick = { SummaryScheduler.enqueue(context, transcript.recordingId, force = true) },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("transcript_regenerate"),
                ) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.transcribe_regenerate),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.transcribe_regenerate))
                }
            }
        }
    }
}

/** La fonte in chiaro: chi legge sa se il riassunto l'ha scritto un modello o il telefono. */
@Composable
private fun summarySourceLabel(source: String?): String? = when (source) {
    TranscriptSummarySource.DEEPSEEK -> stringResource(R.string.transcribe_summary_source_ai)
    TranscriptSummarySource.LOCAL -> stringResource(R.string.transcribe_summary_source_local)
    else -> null
}

@Composable
private fun exportLabels(): TranscriptExport.Labels = TranscriptExport.Labels(
    title = stringResource(R.string.transcribe_export_title),
    dateTime = stringResource(R.string.transcribe_export_datetime),
    duration = stringResource(R.string.transcribe_export_duration),
    engine = stringResource(R.string.transcribe_export_engine),
    confidence = stringResource(R.string.transcribe_export_confidence),
    summary = stringResource(R.string.transcribe_export_summary),
    fullText = stringResource(R.string.transcribe_export_fulltext),
)

@Composable
private fun TranscriptRunningCard(progress: Int) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().testTag("media_transcript_running"),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.transcribe_running),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (progress > 0) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun TranscriptModelCard(percent: Int) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().testTag("media_transcript_model"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.transcribe_model_preparing, percent),
                style = MaterialTheme.typography.bodyMedium,
            )
            LinearProgressIndicator(
                progress = { percent / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun TranscriptUnavailableCard(transcript: TranscriptEntity, durationMs: Long) {
    val context = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().testTag("media_transcript_unavailable"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.transcribe_unavailable, reasonText(transcript.reason)),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = formatDuration(durationMs),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = { TranscriptionScheduler.enqueue(context, transcript.recordingId, force = true) },
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("media_transcript_retry"),
            ) {
                Text(stringResource(R.string.transcribe_retry))
            }
        }
    }
}

/** Motivo leggibile: il codice vero e' uno solo, la frase la sceglie la lingua. */
@Composable
fun reasonText(reason: String): String = when (reason) {
    TranscriptReason.TOO_SHORT_AUDIO -> stringResource(R.string.transcribe_reason_short_audio)
    TranscriptReason.SILENT -> stringResource(R.string.transcribe_reason_silent)
    TranscriptReason.TEXT_TOO_THIN -> stringResource(R.string.transcribe_reason_thin_text)
    TranscriptReason.LOW_CONFIDENCE -> stringResource(R.string.transcribe_reason_low_confidence)
    TranscriptReason.EMPTY_TEXT -> stringResource(R.string.transcribe_reason_empty)
    else -> stringResource(R.string.transcribe_reason_engine)
}

/** Icona discreta nella riga della lista: niente spazio in piu', solo un segno che c'e'. */
@Composable
fun TranscriptBadge() {
    Box(modifier = Modifier.size(14.dp), contentAlignment = Alignment.Center) {
        Icon(
            Icons.Rounded.Subtitles,
            contentDescription = stringResource(R.string.vault_has_transcript),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(14.dp),
        )
    }
}
