package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.genoma.shiftrecorder.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Backup cifrato: consenso esplicito, codice di recupero e stato.
 *
 * La scheda non usa elementi flottanti: vive nel flusso dell'archivio e ogni azione
 * delicata passa da un dialogo con la spiegazione di cosa succede.
 */
@Composable
fun CloudCard(viewModel: ShiftViewModel) {
    val state by viewModel.cloudState.collectAsStateWithLifecycle()
    val entitlements by viewModel.entitlementState.collectAsStateWithLifecycle()
    val insufficientCoins by viewModel.insufficientCoins.collectAsStateWithLifecycle()
    val trialInviteVisible by viewModel.cloudTrialInviteVisible.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val uiContext = androidx.compose.ui.platform.LocalContext.current
    var consentOpen by remember { mutableStateOf(false) }
    var consentAck by remember { mutableStateOf(false) }
    var savedAck by remember { mutableStateOf(false) }
    var disableOpen by remember { mutableStateOf(false) }
    var codeOpen by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var restoreOpen by remember { mutableStateOf(false) }
    var restoreCode by remember { mutableStateOf("") }
    var premiumOpen by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cloud_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    if (state.enabled) Icons.Rounded.CloudDone else Icons.Rounded.CloudUpload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(22.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.cloud_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (state.enabled) stringResource(R.string.cloud_active) else stringResource(R.string.cloud_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.busy) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }

            if (!state.enabled) {
                if (state.canResume) {
                    Text(
                        stringResource(R.string.cloud_last_backup, formatWhen(state.lastBackupAtMs)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = { consentOpen = true },
                    enabled = !state.busy,
                    modifier = Modifier.testTag("cloud_enable"),
                ) {
                    Text(stringResource(if (state.canResume) R.string.cloud_resume else R.string.cloud_enable))
                }
            } else {
                Text(
                    stringResource(
                        R.string.cloud_last_backup,
                        if (state.lastBackupAtMs == 0L) stringResource(R.string.cloud_never)
                        else formatWhen(state.lastBackupAtMs),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    stringResource(R.string.cloud_files, state.lastFiles),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.cloudBackupNow() },
                        enabled = !state.busy,
                        modifier = Modifier.testTag("cloud_backup_now"),
                    ) {
                        Text(stringResource(if (state.busy) R.string.cloud_running else R.string.cloud_backup_now))
                    }
                    OutlinedButton(onClick = { codeOpen = true }, enabled = !state.busy) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.cloud_reveal), Modifier.padding(start = 6.dp))
                    }
                }
                if (state.needsLogin) {
                    OutlinedButton(onClick = { viewModel.cloudSignInAgain(uiContext) }, enabled = !state.busy) {
                        Text(stringResource(R.string.cloud_sign_in_again))
                    }
                }
                TextButton(onClick = { disableOpen = true }, enabled = !state.busy) {
                    Text(stringResource(R.string.cloud_disable))
                }
            }

            state.error?.let {
                Text(
                    stringResource(
                        when (it.code) {
                            "session_expired" -> R.string.cloud_error_session
                            "login_cancelled", "login_no_account", "login_failed" -> R.string.cloud_error_login
                            else -> R.string.cloud_error_generic
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val balanceText = when {
                    entitlements == null -> "Piano: locale"
                    entitlements!!.unlimited -> "Premium • Monete illimitate"
                    else -> "Piano: ${entitlements!!.plan} • ${entitlements!!.credits} monete"
                }
                Text(
                    balanceText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("cloud_premium_summary"),
                )
                OutlinedButton(
                    onClick = {
                        viewModel.refreshEntitlements()
                        premiumOpen = true
                    },
                    modifier = Modifier.testTag("cloud_premium_open"),
                ) {
                    Text("Premium")
                }
            }

            TextButton(
                onClick = { restoreOpen = true },
                enabled = !state.busy && !state.restoring,
                modifier = Modifier.testTag("cloud_restore"),
            ) {
                Icon(Icons.Rounded.SettingsBackupRestore, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.cloud_restore), Modifier.padding(start = 6.dp))
            }
            if (state.restoring) {
                Text(
                    stringResource(R.string.cloud_restore_running, state.restoreDone, state.restoreTotal),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            state.restoreSummary?.let { summary ->
                Text(
                    stringResource(
                        R.string.cloud_restore_done,
                        summary.recordings,
                        summary.messages,
                        summary.folders,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("cloud_restore_done"),
                )
            }
            state.restoreError?.let {
                Text(
                    stringResource(
                        when (it.code) {
                            "wrong_code", "bad_code" -> R.string.cloud_restore_wrong_code
                            "no_backup", "no_key", "no_manifest" -> R.string.cloud_restore_none
                            "corrupt", "hash_mismatch" -> R.string.cloud_restore_corrupt
                            else -> R.string.cloud_error_generic
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (consentOpen) {
        AlertDialog(
            onDismissRequest = { consentOpen = false },
            title = { Text(stringResource(R.string.cloud_consent_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.cloud_consent_body))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = consentAck, onCheckedChange = { consentAck = it })
                        Text(stringResource(R.string.cloud_consent_ack), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { consentOpen = false; viewModel.cloudStartEnrollment(uiContext) },
                    enabled = consentAck && !state.busy,
                ) {
                    Text(stringResource(R.string.cloud_continue_google))
                }
            },
            dismissButton = {
                TextButton(onClick = { consentOpen = false }) { Text(stringResource(R.string.cloud_cancel)) }
            },
        )
    }

    val code = state.recoveryCode
    if (code != null) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text(stringResource(R.string.cloud_recovery_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.cloud_recovery_body))
                    Text(
                        code,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = savedAck, onCheckedChange = { savedAck = it })
                        Text(stringResource(R.string.cloud_recovery_saved), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.cloudConfirmRecovery() },
                    enabled = savedAck && !state.busy,
                ) {
                    Text(stringResource(R.string.cloud_activate))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cloudCancelEnrollment() }) {
                    Text(stringResource(R.string.cloud_cancel))
                }
            },
        )
    }

    if (codeOpen) {
        val revealed = viewModel.cloudRevealCode()
        AlertDialog(
            onDismissRequest = { codeOpen = false; copied = false },
            title = { Text(stringResource(R.string.cloud_recovery_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.cloud_recovery_body))
                    Text(
                        revealed ?: "—",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        revealed?.let { clipboard.setText(AnnotatedString(it)) }
                        copied = true
                    },
                    enabled = revealed != null,
                ) {
                    Text(stringResource(if (copied) R.string.cloud_recovery_copied else R.string.cloud_recovery_copy))
                }
            },
            dismissButton = {
                TextButton(onClick = { codeOpen = false; copied = false }) {
                    Text(stringResource(R.string.cloud_cancel))
                }
            },
        )
    }

    if (restoreOpen) {
        AlertDialog(
            onDismissRequest = { if (!state.restoring) restoreOpen = false },
            title = { Text(stringResource(R.string.cloud_restore_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.cloud_restore_body))
                    OutlinedTextField(
                        value = restoreCode,
                        onValueChange = { restoreCode = it },
                        singleLine = true,
                        enabled = !state.restoring,
                        label = { Text(stringResource(R.string.cloud_recovery_title)) },
                        modifier = Modifier.testTag("cloud_restore_code"),
                    )
                    if (state.restoring) {
                        Text(
                            stringResource(R.string.cloud_restore_running, state.restoreDone, state.restoreTotal),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    state.restoreError?.let {
                        Text(
                            stringResource(
                                when (it.code) {
                                    "wrong_code", "bad_code" -> R.string.cloud_restore_wrong_code
                                    "no_backup", "no_key", "no_manifest" -> R.string.cloud_restore_none
                                    "corrupt", "hash_mismatch" -> R.string.cloud_restore_corrupt
                                    else -> R.string.cloud_error_generic
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.cloudRestore(uiContext, restoreCode) },
                    enabled = restoreCode.trim().length >= 8 && !state.restoring,
                ) {
                    Text(stringResource(R.string.cloud_restore_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { restoreOpen = false }, enabled = !state.restoring) {
                    Text(stringResource(R.string.cloud_cancel))
                }
            },
        )
    }

    if (disableOpen) {
        AlertDialog(
            onDismissRequest = { disableOpen = false },
            title = { Text(stringResource(R.string.cloud_disable)) },
            text = { Text(stringResource(R.string.cloud_disable_body)) },
            confirmButton = {
                TextButton(onClick = { disableOpen = false; viewModel.cloudDisable() }) {
                    Text(stringResource(R.string.cloud_disable))
                }
            },
            dismissButton = {
                TextButton(onClick = { disableOpen = false }) { Text(stringResource(R.string.cloud_cancel)) }
            },
        )
    }

    if (premiumOpen) {
        AlertDialog(
            onDismissRequest = {
                premiumOpen = false
                viewModel.refreshEntitlements(resumePendingImport = true)
            },
            title = { Text("Premium e Monete") },
            text = {
                PremiumSheetContent(
                    state = entitlements,
                    onSelectPlan = { item -> viewModel.startPremiumCheckout(uiContext, item.id) },
                    onRefresh = { viewModel.refreshEntitlements(resumePendingImport = true) },
                    onSignInGoogle = {
                        premiumOpen = false
                        if (state.enabled) {
                            viewModel.cloudSignInAgain(uiContext)
                        } else {
                            consentOpen = true
                        }
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        premiumOpen = false
                        viewModel.refreshEntitlements(resumePendingImport = true)
                    },
                ) {
                    Text("Chiudi")
                }
            },
        )
    }

    insufficientCoins?.let { prompt ->
        InsufficientCoinsDialog(
            requiredCoins = prompt.requiredCoins,
            currentBalance = prompt.currentBalance,
            onBuyCoins = {
                viewModel.dismissInsufficientCoins()
                premiumOpen = true
            },
            onDismiss = { viewModel.dismissInsufficientCoins() },
        )
    }

    if (trialInviteVisible && !state.enabled) {
        CloudTrialInviteDialog(
            onStartTrial = {
                viewModel.dismissCloudTrialInvite()
                consentOpen = true
            },
            onStayLocal = { viewModel.dismissCloudTrialInvite() },
        )
    }
}
private fun formatWhen(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    val format = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
    return format.format(Date(epochMs))
}

