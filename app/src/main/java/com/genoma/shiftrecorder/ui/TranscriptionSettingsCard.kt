package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.transcription.TranscriptionPrefs
import com.genoma.shiftrecorder.transcription.TranscriptionScheduler

/**
 * Il consenso alla trascrizione: acceso di default perche' avviene sul telefono, e spento
 * con un tocco se l'utente non la vuole. Nessuna scelta nascosta: la frase dice dove gira.
 *
 * Seconda riga: il modello grande (whisper medium). Si accende solo qui, e il download parte
 * quando serve: 539 MB non devono arrivare a chi non li ha chiesti.
 */
@Composable
fun TranscriptionSettingsCard() {
    val context = LocalContext.current
    val prefs = remember(context) { TranscriptionPrefs.get(context) }
    val state by prefs.observed.collectAsState()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().testTag("settings_transcription_card"),
    ) {
        Column {
            SettingRow(
                title = stringResource(R.string.settings_transcribe_auto),
                hint = stringResource(R.string.settings_transcribe_auto_hint),
                checked = state.autoTranscribe,
                testTag = "settings_transcribe_auto",
                onCheckedChange = { prefs.autoTranscribe = it },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingRow(
                title = stringResource(R.string.settings_transcribe_quality),
                hint = stringResource(R.string.settings_transcribe_quality_hint),
                checked = state.maxQuality,
                testTag = "settings_transcribe_quality",
                onCheckedChange = { enabled ->
                    prefs.maxQuality = enabled
                    // Accendere la qualita' massima significa anche avere il modello: si scarica subito.
                    if (enabled) TranscriptionScheduler.enqueueModelDownload(context)
                },
            )
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    hint: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag(testTag),
        )
    }
}
