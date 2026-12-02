package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.data.vault.NumberMatcher
import com.genoma.shiftrecorder.data.vault.RecordingPolicy
import com.genoma.shiftrecorder.service.shift.ContactEntry

@Composable
fun TargetsScreen(viewModel: ShiftViewModel, onBack: () -> Unit) {
    val targets by viewModel.targets.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var query by rememberSaveable { mutableStateOf("") }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val currentPolicy = RecordingPolicy.fromKey(state.policy)
    val selectedNumbers = remember(targets) { targets.map { it.normalizedNumber } }
    val selectedNormalized = remember(targets) { targets.map { it.normalizedNumber }.toSet() }

    val filteredContacts = remember(contacts, query) {
        val digits = NumberMatcher.normalize(query)
        if (query.isBlank()) {
            contacts
        } else {
            contacts.filter { contact ->
                contact.displayName?.contains(query, ignoreCase = true) == true ||
                    (digits.isNotEmpty() && NumberMatcher.normalize(contact.number).contains(digits))
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = stringResource(R.string.targets_back))
                }
                Text(
                    text = stringResource(R.string.targets_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.targets_policy_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            RecordingPolicy.entries.forEach { policy ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.updatePolicy(policy) }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = currentPolicy == policy,
                                        onClick = { viewModel.updatePolicy(policy) },
                                    )
                                    Column {
                                        Text(policyLabel(policy), style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            policyHelp(policy),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.targets_auto_import),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = state.autoImportWhatsApp,
                                    onCheckedChange = viewModel::updateAutoImport,
                                )
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = viewModel::importWhatsApp,
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.targets_import_whatsapp)) }
                        OutlinedButton(
                            onClick = viewModel::importAddressBook,
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.targets_import_book)) }
                    }
                }

                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(stringResource(R.string.targets_search)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (selectedNormalized.isNotEmpty()) {
                    item {
                        Text(
                            text = "${stringResource(R.string.targets_selected_section)} (${selectedNormalized.size})",
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    items(targets, key = { "sel-${it.id}" }) { target ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = target.displayName ?: target.normalizedNumber,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = target.normalizedNumber,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = if (target.source == "MANUAL") {
                                    stringResource(R.string.targets_manual_badge)
                                } else {
                                    target.source.lowercase()
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            IconButton(onClick = { viewModel.removeTarget(target.normalizedNumber) }) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = "Rimuovi",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = stringResource(R.string.targets_contacts_section),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }

                if (filteredContacts.isEmpty()) {
                    item {
                        Text(
                            text = if (contacts.isEmpty()) {
                                stringResource(R.string.targets_empty)
                            } else {
                                stringResource(R.string.targets_no_results)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(filteredContacts, key = { "c-${NumberMatcher.normalize(it.number)}" }) { contact ->
                        ContactRow(
                            contact = contact,
                            selected = selectedNormalized.any { NumberMatcher.matches(it, contact.number) },
                            onToggle = { viewModel.toggleContact(contact) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.targets_add_number))
                }
            }
        }
    }

    if (showAddDialog) {
        AddNumberDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { number, name ->
                viewModel.addNumber(number, name)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun ContactRow(contact: ContactEntry, selected: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = selected, onCheckedChange = { onToggle() })
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = contact.displayName ?: contact.number,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = contact.number,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (contact.isWhatsApp) {
            Text(
                text = stringResource(R.string.targets_whatsapp_badge),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun AddNumberDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String?) -> Unit,
) {
    var number by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.targets_add_number)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = it },
                    label = { Text(stringResource(R.string.targets_add_number_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.targets_add_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(number, name.takeIf { it.isNotBlank() }) },
                enabled = NumberMatcher.normalize(number).length >= 6,
            ) { Text(stringResource(R.string.targets_add_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.targets_cancel)) }
        },
    )
}

@Composable
fun policyLabel(policy: RecordingPolicy): String = when (policy) {
    RecordingPolicy.SELECTED_PLUS_UNKNOWN -> stringResource(R.string.targets_policy_selected_plus_unknown)
    RecordingPolicy.SELECTED_ONLY -> stringResource(R.string.targets_policy_selected_only)
    RecordingPolicy.ALL -> stringResource(R.string.targets_policy_all)
}

@Composable
private fun policyHelp(policy: RecordingPolicy): String = when (policy) {
    RecordingPolicy.SELECTED_PLUS_UNKNOWN -> stringResource(R.string.targets_policy_selected_plus_unknown_help)
    RecordingPolicy.SELECTED_ONLY -> stringResource(R.string.targets_policy_selected_only_help)
    RecordingPolicy.ALL -> stringResource(R.string.targets_policy_all_help)
}
