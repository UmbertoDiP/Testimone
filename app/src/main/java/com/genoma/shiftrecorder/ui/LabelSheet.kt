package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.data.vault.Labels
import com.genoma.shiftrecorder.data.vault.RecordingEntity

/**
 * Etichette: libere, multiple, senza regole di cancellazione. Servono a ritrovare
 * una voce anni dopo e a esportare per argomento.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabelSheet(
    record: RecordingEntity,
    onToggle: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val existing = record.labelList
    var custom by rememberSaveable { mutableStateOf("") }
    val suggestions = remember(existing) { (Labels.SUGGESTED + existing).distinct() }

    GenomaSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(R.string.labels_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.labels_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.take(6).forEach { label ->
                    val active = label in existing
                    FilterChip(
                        selected = active,
                        onClick = { onToggle(label, !active) },
                        label = { Text(label) },
                        leadingIcon = if (active) {
                            {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.width(16.dp),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
            OutlinedTextField(
                value = custom,
                onValueChange = { custom = it.take(40) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.labels_custom_hint)) },
            )
            TextButton(
                onClick = {
                    val label = Labels.normalize(custom)
                    if (label.isNotEmpty()) {
                        onToggle(label, true)
                        custom = ""
                    }
                },
                enabled = Labels.normalize(custom).isNotEmpty(),
            ) { Text(stringResource(R.string.labels_add)) }
            Spacer(Modifier.width(4.dp))
        }
    }
}
