package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class DeviceItemUi(
    val id: String,
    val platform: String,
    val appVersion: String?,
    val lastSeenAt: String?,
    val current: Boolean,
    val revoked: Boolean,
)

/**
 * Schermata Dispositivi (max 3 attivi per account) e Cancellazione Account (soft-delete
 * con conferma scritta `DELETE`, rimozione blob R2 entro 30 giorni).
 */
@Composable
fun DevicesScreen(
    devices: List<DeviceItemUi>,
    maxDevices: Int = 3,
    onRevokeDevice: (String) -> Unit,
    onDeleteAccount: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var deleteDialogOpen by remember { mutableStateOf(false) }
    var deleteConfirmText by remember { mutableStateOf("") }
    val activeCount = devices.count { !it.revoked }

    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("devices_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "Dispositivi collegati ($activeCount / $maxDevices)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Ogni account supporta fino a $maxDevices dispositivi attivi. Un quarto dispositivo puo' solo leggere finche' non ne revochi uno.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        items(devices, key = { it.id }) { dev ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("device_row_${dev.id}"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = buildString {
                                append(dev.platform.uppercase())
                                if (dev.current) append(" · questo dispositivo")
                                if (dev.revoked) append(" · revocato")
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "ID: ${dev.id.take(12)} · ultimo accesso: ${dev.lastSeenAt ?: "n/d"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!dev.revoked) {
                        OutlinedButton(
                            onClick = { onRevokeDevice(dev.id) },
                            modifier = Modifier.testTag("device_revoke_${dev.id}"),
                        ) {
                            Text("Revoca")
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Cancellazione account",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = "Soft-delete con finestra di annullamento di 30 giorni: tutti i dispositivi vengono revocati, i file cifrati su R2 vengono rimossi entro 30 giorni e i metadati/gruppi/contatti vengono cancellati (diritto all'oblio).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(
                        onClick = { deleteDialogOpen = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.testTag("account_delete_open"),
                    ) {
                        Text("Elimina account")
                    }
                }
            }
        }
    }

    if (deleteDialogOpen) {
        AlertDialog(
            onDismissRequest = { deleteDialogOpen = false },
            title = { Text("Conferma cancellazione account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Esporta prima i tuoi dati locali se vuoi conservarli. Scrivi DELETE per confermare la cancellazione dell'account e dei backup cloud (rimozione R2 entro 30 giorni).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = deleteConfirmText,
                        onValueChange = { deleteConfirmText = it },
                        singleLine = true,
                        label = { Text("Scrivi DELETE") },
                        modifier = Modifier.testTag("account_delete_confirm_input"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteAccount(deleteConfirmText.trim())
                        deleteConfirmText = ""
                        deleteDialogOpen = false
                    },
                    enabled = deleteConfirmText.trim() == "DELETE",
                    modifier = Modifier.testTag("account_delete_confirm_btn"),
                ) {
                    Text("Elimina definitivamente", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDialogOpen = false }) { Text("Annulla") }
            },
        )
    }
}

