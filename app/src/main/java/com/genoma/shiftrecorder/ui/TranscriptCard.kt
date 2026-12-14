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
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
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
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.engine.transcription.TranscriptionPolicy
import com.genoma.shiftrecorder.transcription.TranscriptionPrefs
import com.genoma.shiftrecorder.transcription.TranscriptionScheduler
import java.util.Locale

/**
 * La trascrizione dentro il pannello della registrazione: testo quando c'e', motivo quando
 * non c'e', percentuale mentre il motore lavora. Nessun numero inventato: la confidenza
 * compare solo se il motore l'ha misurata.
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
    val prefs = remember(context) { TranscriptionPrefs.get(context) }
    val prefsState by prefs.observed.collectAsState()

    val info = works.lastOrNull()
    val running = info != null &&
        (info.state == WorkInfo.State.RUNNING || info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED)
    val progress = info?.progress?.getInt(TranscriptionScheduler.KEY_PROGRESS, 0) ?: 0

    val ready = transcript?.takeIf { it.isReady }
    val failed = transcript?.takeIf { !it.isReady }
    when {
        ready != null -> TranscriptReadyCard(ready, title)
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

@Composable
private fun TranscriptReadyCard(transcript: TranscriptEntity, title: String) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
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
            Text(
                text = transcript.text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("media_transcript_text"),
            )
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
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.transcribe_copy))
                }
                TextButton(
                    onClick = { ShareGateway.shareText(context, transcript.text, title) },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("media_transcript_share"),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.transcribe_share))
                }
            }
            TextButton(
                onClick = { TranscriptionScheduler.enqueue(context, transcript.recordingId, force = true) },
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("media_transcript_retry"),
            ) {
                Text(stringResource(R.string.transcribe_retry))
            }
        }
    }
}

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
private fun TranscriptUnavailableCard(transcript: TranscriptEntity, durationMs: Long) {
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
