package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.genoma.shiftrecorder.data.vault.groups.GroupEntity
import com.genoma.shiftrecorder.data.vault.groups.GroupRules

/**
 * Schermata Gruppi:
 * - Mostra i suggerimenti locali (max 3 per giro per utenti normali; auto-approvati per admin);
 * - Conferma una tantum o rifiuto permanente;
 * - Rinomina libera in ogni momento;
 * - Dichiara esplicitamente se il permesso rubrica (READ_CONTACTS) e' negato e lavora sui soli metadati WhatsApp.
 */
@Composable
fun GroupsScreen(
    confirmedGroups: List<GroupEntity>,
    pendingSuggestions: List<GroupEntity>,
    contactsPermissionGranted: Boolean,
    isAdmin: Boolean,
    onRequestContactsPermission: () -> Unit,
    onRunAnalysis: () -> Unit,
    onConfirmSuggestion: (String) -> Unit,
    onRejectSuggestion: (String) -> Unit,
    onRenameGroup: (String, String) -> Unit,
    onCreateGroup: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var renamingGroup by remember { mutableStateOf<GroupEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var createOpen by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("groups_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Analisi intelligente locale",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (contactsPermissionGranted) {
                            "Rubrica e metadati WhatsApp analizzati solo sul telefono. Nessun contatto o messaggio lascia il dispositivo."
                        } else {
                            "Permesso rubrica non concesso: l'analisi usa solo i metadati WhatsApp locali. Concedi il permesso per suggerimenti piu' precisi."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("groups_contacts_status"),
                    )
                    if (isAdmin) {
                        Text(
                            text = "Modalita' admin: tutti i gruppi rilevati vengono auto-approvati.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("groups_admin_note"),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onRunAnalysis,
                            modifier = Modifier.testTag("groups_analyze_btn"),
                        ) {
                            Text("Analizza ora")
                        }
                        if (!contactsPermissionGranted) {
                            OutlinedButton(
                                onClick = onRequestContactsPermission,
                                modifier = Modifier.testTag("groups_request_contacts_btn"),
                            ) {
                                Text("Consenti rubrica")
                            }
                        }
                        OutlinedButton(
                            onClick = { createOpen = true },
                            modifier = Modifier.testTag("groups_create_btn"),
                        ) {
                            Text("Nuovo gruppo")
                        }
                    }
                }
            }
        }

        if (pendingSuggestions.isNotEmpty() && !isAdmin) {
            item {
                Text(
                    text = "Suggerimenti (max ${GroupRules.MAX_SUGGESTIONS_PER_ROUND} per giro)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            items(pendingSuggestions.take(GroupRules.MAX_SUGGESTIONS_PER_ROUND), key = { it.id }) { item ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_suggestion_${item.id}"),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Categoria: ${GroupRules.baseLabelFor(item.kind)} · confidenza ${(item.confidence * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onConfirmSuggestion(item.id) },
                                modifier = Modifier.testTag("group_confirm_${item.id}"),
                            ) {
                                Text("Conferma")
                            }
                            OutlinedButton(
                                onClick = {
                                    renamingGroup = item
                                    renameText = item.name
                                },
                                modifier = Modifier.testTag("group_rename_${item.id}"),
                            ) {
                                Text("Rinomina")
                            }
                            TextButton(
                                onClick = { onRejectSuggestion(item.id) },
                                modifier = Modifier.testTag("group_reject_${item.id}"),
                            ) {
                                Text("Rifiuta")
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Gruppi attivi (${confirmedGroups.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (confirmedGroups.isEmpty()) {
            item {
                Text(
                    text = "Nessun gruppo confermato. Avvia l'analisi locale o crea un gruppo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(confirmedGroups, key = { it.id }) { group ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_active_${group.id}"),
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
                                text = group.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = GroupRules.baseLabelFor(group.kind) +
                                    if (group.autoApproved) " · auto-approvato" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                renamingGroup = group
                                renameText = group.name
                            },
                            modifier = Modifier.testTag("group_edit_name_${group.id}"),
                        ) {
                            Text("Rinomina")
                        }
                    }
                }
            }
        }
    }

    renamingGroup?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingGroup = null },
            title = { Text("Rinomina gruppo") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(GroupRules.MAX_NAME_LENGTH) },
                    singleLine = true,
                    label = { Text("Nome del gruppo") },
                    modifier = Modifier.testTag("group_rename_input"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameGroup(target.id, renameText)
                        renamingGroup = null
                    },
                    enabled = renameText.trim().isNotEmpty(),
                ) {
                    Text("Salva")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingGroup = null }) { Text("Annulla") }
            },
        )
    }

    if (createOpen) {
        AlertDialog(
            onDismissRequest = { createOpen = false },
            title = { Text("Nuovo gruppo") },
            text = {
                OutlinedTextField(
                    value = createName,
                    onValueChange = { createName = it.take(GroupRules.MAX_NAME_LENGTH) },
                    singleLine = true,
                    label = { Text("Nome (es. Lavoro 2, Famiglia)") },
                    modifier = Modifier.testTag("group_create_input"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateGroup(createName, GroupRules.KIND_CUSTOM)
                        createName = ""
                        createOpen = false
                    },
                    enabled = createName.trim().isNotEmpty(),
                ) {
                    Text("Crea")
                }
            },
            dismissButton = {
                TextButton(onClick = { createOpen = false }) { Text("Annulla") }
            },
        )
    }
}

