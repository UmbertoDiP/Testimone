package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.cloud.CloudBackupScheduler
import com.genoma.shiftrecorder.cloud.CloudPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object ReferralContract {
    const val INVITER_PERCENT = ShareGateway.REFERRAL_INVITER_PERCENT
    const val INVITER_MONTHS = ShareGateway.REFERRAL_INVITER_MONTHS
    const val INVITEE_DISCOUNT_PERCENT = ShareGateway.REFERRAL_INVITEE_DISCOUNT_PERCENT

    const val CARD_TITLE = "Invita un collega"
    const val SUBTITLE =
        "Guadagni il $INVITER_PERCENT% per $INVITER_MONTHS mesi dal primo pagamento; il collega ottiene il $INVITEE_DISCOUNT_PERCENT% di sconto."
    const val PREMIUM_BANNER =
        "Invita un collega: $INVITER_PERCENT% a te per $INVITER_MONTHS mesi, $INVITEE_DISCOUNT_PERCENT% di sconto per chi entra dal tuo link."
    const val LOGIN_PROMPT =
        "Accedi con Google per ottenere il tuo codice personale (?ref=CODE), condividere il link e monitorare le commissioni in EUR."

    fun buildCheckoutLink(baseUrl: String, code: String): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val cleanCode = code.trim()
        return if (cleanBase.contains("?")) "$cleanBase&ref=$cleanCode" else "$cleanBase/?ref=$cleanCode"
    }

    fun normalizeStatusLabel(rawStatus: String?): String =
        when (rawStatus?.trim()?.lowercase(Locale.ROOT)) {
            "pending", "in_attesa", "in attesa" -> "in attesa"
            "accrued", "maturata", "matured", "confirmed" -> "maturata"
            "paid", "pagata", "settled" -> "pagata"
            else -> "in attesa"
        }

    fun formatEur(centsOrEur: Double): String =
        String.format(Locale.ITALY, "%.2f EUR", centsOrEur)
}

internal data class ReferralCommissionItem(
    val id: String,
    val amountEur: Double,
    val statusLabel: String,
    val createdAt: String?,
)

internal data class ReferralDashboardData(
    val code: String,
    val link: String,
    val totalPendingEur: Double,
    val totalAccruedEur: Double,
    val totalPaidEur: Double,
    val commissions: List<ReferralCommissionItem>,
)

/**
 * Backup cifrato: consenso esplicito, codice di recupero, stato e programma referral.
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
    val scope = rememberCoroutineScope()
    var consentOpen by remember { mutableStateOf(false) }
    var consentAck by remember { mutableStateOf(false) }
    var savedAck by remember { mutableStateOf(false) }
    var disableOpen by remember { mutableStateOf(false) }
    var codeOpen by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var restoreOpen by remember { mutableStateOf(false) }
    var restoreCode by remember { mutableStateOf("") }
    var premiumOpen by remember { mutableStateOf(false) }
    // Stato locale per il toggle: SharedPreferences non e' osservabile, senza remember lo switch
    // resterebbe fermo fino alla prossima ricomposizione.
    var wifiOnly by remember { mutableStateOf(CloudPrefs(uiContext).wifiOnly) }

    var referralLoading by remember { mutableStateOf(false) }
    var referralError by remember { mutableStateOf<String?>(null) }
    var referralData by remember { mutableStateOf<ReferralDashboardData?>(null) }
    var referralLinkCopied by remember { mutableStateOf(false) }
    var referralReloadTrigger by remember { mutableStateOf(0) }

    val isAuthenticated = state.enabled && !state.needsLogin && entitlements != null

    LaunchedEffect(isAuthenticated, referralReloadTrigger) {
        if (!isAuthenticated) {
            referralLoading = false
            referralError = null
            referralData = null
            return@LaunchedEffect
        }
        referralLoading = true
        referralError = null
        val fetched = withContext(Dispatchers.IO) {
            fetchReferralDashboard(uiContext, viewModel)
        }
        referralLoading = false
        fetched.fold(
            onSuccess = { data ->
                referralData = data
                referralError = null
            },
            onFailure = { err ->
                referralError = err.message ?: "Impossibile caricare i dati referral."
            },
        )
    }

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
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("cloud_enable"),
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
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("cloud_backup_now"),
                    ) {
                        Text(stringResource(if (state.busy) R.string.cloud_running else R.string.cloud_backup_now))
                    }
                    OutlinedButton(
                        onClick = { codeOpen = true },
                        enabled = !state.busy,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.cloud_reveal), Modifier.padding(start = 6.dp))
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Switch(
                        checked = wifiOnly,
                        onCheckedChange = { checked ->
                            wifiOnly = checked
                            CloudPrefs(uiContext).wifiOnly = checked
                            CloudBackupScheduler.schedule(uiContext)
                        },
                        modifier = Modifier.testTag("cloud_wifi_only"),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.cloud_wifi_only_title),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            stringResource(R.string.cloud_wifi_only_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (state.needsLogin) {
                    OutlinedButton(
                        onClick = { viewModel.cloudSignInAgain(uiContext) },
                        enabled = !state.busy,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Text(stringResource(R.string.cloud_sign_in_again))
                    }
                }
                TextButton(
                    onClick = { disableOpen = true },
                    enabled = !state.busy,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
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
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("cloud_premium_open"),
                ) {
                    Text("Premium")
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            ReferralSection(
                isAuthenticated = isAuthenticated,
                loading = referralLoading,
                error = referralError,
                data = referralData,
                copied = referralLinkCopied,
                onSignIn = {
                    if (state.enabled) {
                        viewModel.cloudSignInAgain(uiContext)
                    } else {
                        consentOpen = true
                    }
                },
                onRetry = {
                    referralReloadTrigger += 1
                    scope.launch { viewModel.refreshEntitlements() }
                },
                onCopyLink = { link ->
                    if (link.isNotBlank()) {
                        clipboard.setText(AnnotatedString(link))
                        referralLinkCopied = true
                    }
                },
                onShareLink = { link ->
                    ShareGateway.shareReferralLink(
                        context = uiContext,
                        referralLink = link,
                        chooserTitle = ReferralContract.CARD_TITLE,
                    )
                },
            )

            TextButton(
                onClick = { restoreOpen = true },
                enabled = !state.busy && !state.restoring,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("cloud_restore"),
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

@Composable
private fun ReferralSection(
    isAuthenticated: Boolean,
    loading: Boolean,
    error: String?,
    data: ReferralDashboardData?,
    copied: Boolean,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    onCopyLink: (String) -> Unit,
    onShareLink: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("referral_card_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                ReferralContract.CARD_TITLE,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(18.dp)
                        .testTag("referral_loading"),
                    strokeWidth = 2.dp,
                )
            }
        }
        Text(
            ReferralContract.SUBTITLE,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (!isAuthenticated) {
            Text(
                ReferralContract.LOGIN_PROMPT,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("referral_login_prompt"),
            )
            OutlinedButton(
                onClick = onSignIn,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("referral_sign_in"),
            ) {
                Text(stringResource(R.string.cloud_continue_google))
            }
            return
        }

        if (error != null) {
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("referral_error"),
            )
            OutlinedButton(
                onClick = onRetry,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("referral_retry"),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Riprova", modifier = Modifier.padding(start = 6.dp))
            }
        }

        if (data != null) {
            Text(
                "Codice: ${data.code}",
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("referral_code"),
            )
            Text(
                data.link,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("referral_link"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { onCopyLink(data.link) },
                    enabled = data.link.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("referral_copy"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        if (copied) "Copiato" else "Copia",
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                Button(
                    onClick = { onShareLink(data.link) },
                    enabled = data.link.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("referral_share"),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Condividi", modifier = Modifier.padding(start = 6.dp))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("referral_commissions_summary"),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "Commissioni in EUR",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "In attesa: ${ReferralContract.formatEur(data.totalPendingEur)} • " +
                        "Maturata: ${ReferralContract.formatEur(data.totalAccruedEur)} • " +
                        "Pagata: ${ReferralContract.formatEur(data.totalPaidEur)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                data.commissions.take(5).forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            item.statusLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            ReferralContract.formatEur(item.amountEur),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

private fun fetchReferralDashboard(
    context: android.content.Context,
    viewModel: ShiftViewModel,
): Result<ReferralDashboardData> {
    val sessionToken = resolveSessionBearer(context, viewModel)
        ?: return Result.failure(IllegalStateException("Sessione non disponibile. Accedi di nuovo con Google."))
    val baseApiUrl = resolveWorkerBaseUrl(context, viewModel)
        ?: return Result.failure(IllegalStateException("Endpoint cloud non configurato."))

    return runCatching {
        val meJson = httpGetJson("$baseApiUrl/api/referral/me", sessionToken)
        if (!meJson.optBoolean("ok", false)) {
            throw IllegalStateException(meJson.optString("reason", "Errore caricamento codice referral"))
        }
        val referralObj = meJson.optJSONObject("referral") ?: meJson
        val code = referralObj.optString("code", "").trim()
        if (code.isEmpty()) {
            throw IllegalStateException("Codice referral non disponibile")
        }
        val rawLink = referralObj.optString("link", "").trim()
        val link = if (rawLink.isNotEmpty()) rawLink else ReferralContract.buildCheckoutLink(baseApiUrl, code)

        val commJson = httpGetJson("$baseApiUrl/api/referral/commissions", sessionToken)
        if (!commJson.optBoolean("ok", false)) {
            throw IllegalStateException(commJson.optString("reason", "Errore caricamento commissioni"))
        }

        val items = mutableListOf<ReferralCommissionItem>()
        val rows = commJson.optJSONArray("commissions") ?: commJson.optJSONArray("rows")
        var pendingEur = 0.0
        var accruedEur = 0.0
        var paidEur = 0.0

        if (rows != null) {
            for (i in 0 until rows.length()) {
                val obj = rows.optJSONObject(i) ?: continue
                val amountEur = extractAmountEur(obj)
                val statusLabel = ReferralContract.normalizeStatusLabel(
                    obj.optString("status", obj.optString("stato", "pending")),
                )
                when (statusLabel) {
                    "in attesa" -> pendingEur += amountEur
                    "maturata" -> accruedEur += amountEur
                    "pagata" -> paidEur += amountEur
                }
                items.add(
                    ReferralCommissionItem(
                        id = obj.optString("id", "comm_$i"),
                        amountEur = amountEur,
                        statusLabel = statusLabel,
                        createdAt = obj.optString("created_at", "").takeIf { it.isNotBlank() },
                    ),
                )
            }
        }

        val totalsObj = commJson.optJSONObject("totals")
        if (totalsObj != null) {
            pendingEur = extractNamedEur(totalsObj, "pending", pendingEur)
            accruedEur = extractNamedEur(totalsObj, "accrued", accruedEur)
            paidEur = extractNamedEur(totalsObj, "paid", paidEur)
        }

        ReferralDashboardData(
            code = code,
            link = link,
            totalPendingEur = pendingEur,
            totalAccruedEur = accruedEur,
            totalPaidEur = paidEur,
            commissions = items,
        )
    }
}

private fun extractAmountEur(obj: JSONObject): Double {
    if (obj.has("amount_eur") && !obj.isNull("amount_eur")) {
        return obj.optDouble("amount_eur", 0.0)
    }
    if (obj.has("amountEur") && !obj.isNull("amountEur")) {
        return obj.optDouble("amountEur", 0.0)
    }
    val cents = when {
        obj.has("amount_cents") && !obj.isNull("amount_cents") -> obj.optDouble("amount_cents", 0.0)
        obj.has("amountCents") && !obj.isNull("amountCents") -> obj.optDouble("amountCents", 0.0)
        else -> 0.0
    }
    return cents / 100.0
}

private fun extractNamedEur(totals: JSONObject, key: String, fallback: Double): Double {
    val eurKey = "${key}_eur"
    val centsKey = "${key}_cents"
    return when {
        totals.has(eurKey) && !totals.isNull(eurKey) -> totals.optDouble(eurKey, fallback)
        totals.has(centsKey) && !totals.isNull(centsKey) -> totals.optDouble(centsKey, fallback * 100.0) / 100.0
        totals.has(key) && !totals.isNull(key) -> totals.optDouble(key, fallback)
        else -> fallback
    }
}

private fun httpGetJson(urlString: String, bearerToken: String): JSONObject {
    val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 8_000
        readTimeout = 8_000
        setRequestProperty("Authorization", "Bearer $bearerToken")
        setRequestProperty("Accept", "application/json")
    }
    return try {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (text.isBlank()) {
            throw IllegalStateException("Risposta vuota dal server (HTTP $code)")
        }
        val parsed = JSONObject(text)
        if (code !in 200..299) {
            throw IllegalStateException(parsed.optString("reason", "Errore rete (HTTP $code)"))
        }
        parsed
    } finally {
        conn.disconnect()
    }
}

private fun resolveSessionBearer(context: android.content.Context, viewModel: ShiftViewModel): String? {
    val methodNames = listOf("cloudSessionToken", "getCloudSessionToken", "sessionToken", "authBearer")
    for (name in methodNames) {
        val value = runCatching {
            val m = viewModel.javaClass.methods.firstOrNull { it.name == name && it.parameterCount == 0 }
            m?.invoke(viewModel) as? String
        }.getOrNull()
        if (!value.isNullOrBlank()) return value.trim()
    }
    val prefsCandidates = listOf("shift_cloud", "cloud_prefs", "auth_prefs", "${context.packageName}_preferences")
    val keyCandidates = listOf("session_token", "cloud_session", "bearer_token", "session")
    for (prefName in prefsCandidates) {
        val prefs = context.getSharedPreferences(prefName, android.content.Context.MODE_PRIVATE)
        for (k in keyCandidates) {
            val v = prefs.getString(k, null)?.trim()
            if (!v.isNullOrEmpty()) return v
        }
    }
    return null
}

private fun resolveWorkerBaseUrl(context: android.content.Context, viewModel: ShiftViewModel): String? {
    val methodNames = listOf("cloudBaseUrl", "getCloudBaseUrl", "workerBaseUrl")
    for (name in methodNames) {
        val value = runCatching {
            val m = viewModel.javaClass.methods.firstOrNull { it.name == name && it.parameterCount == 0 }
            m?.invoke(viewModel) as? String
        }.getOrNull()
        if (!value.isNullOrBlank()) return value.trim().trimEnd('/')
    }
    val prefsCandidates = listOf("shift_cloud", "cloud_prefs", "${context.packageName}_preferences")
    val keyCandidates = listOf("base_url", "cloud_base_url", "worker_url")
    for (prefName in prefsCandidates) {
        val prefs = context.getSharedPreferences(prefName, android.content.Context.MODE_PRIVATE)
        for (k in keyCandidates) {
            val v = prefs.getString(k, null)?.trim()?.trimEnd('/')
            if (!v.isNullOrEmpty()) return v
        }
    }
    return null
}

private fun formatWhen(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    val format = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
    return format.format(Date(epochMs))
}
