package com.genoma.shiftrecorder.ui

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.RecordingPolicy
import com.genoma.shiftrecorder.service.shift.ShiftMode
import com.genoma.shiftrecorder.service.shift.ShiftState
import java.io.File

@Composable
fun ShiftRoot(
    viewModel: ShiftViewModel,
    themeMode: com.genoma.shiftrecorder.ui.theme.ThemeMode = com.genoma.shiftrecorder.ui.theme.ThemeMode.AUTO,
    onChangeTheme: (com.genoma.shiftrecorder.ui.theme.ThemeMode) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lockState by viewModel.appLockState.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackground()
                Lifecycle.Event.ON_START -> viewModel.onAppForeground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Un solo riquadro sicuro per tutte le schermate: vedi AppFrame.
    AppFrame {
        if (lockState.isLocked) {
            var biometricStatus by rememberSaveable { mutableStateOf<String?>(null) }
            val promptTitle = stringResource(R.string.app_lock_prompt_title)
            val promptSubtitle = stringResource(R.string.app_lock_prompt_subtitle)
            val fallbackHint = stringResource(R.string.app_lock_biometric_fallback_hint)

            val launchBiometric: () -> Unit = {
                val activity = context.findFragmentActivity()
                if (activity != null && lockState.biometricAvailable) {
                    launchBiometricPrompt(
                        activity = activity,
                        title = promptTitle,
                        subtitle = promptSubtitle,
                        onSuccess = {
                            biometricStatus = null
                            viewModel.onBiometricAuthenticated()
                        },
                        onFallback = { reason ->
                            biometricStatus = reason ?: fallbackHint
                        },
                    )
                } else {
                    biometricStatus = fallbackHint
                }
            }

            LaunchedEffect(lockState.isLocked, lockState.biometricAvailable) {
                if (lockState.isLocked && lockState.biometricAvailable) {
                    launchBiometric()
                }
            }

            // Prima dell'autenticazione si compone SOLO la schermata di blocco:
            // nessun dato del vault viene montato nel DOM Compose.
            AppLockScreen(
                biometricAvailable = lockState.biometricAvailable,
                biometricStatusMessage = biometricStatus,
                onRequestBiometric = launchBiometric,
                onUnlockWithPin = { pin ->
                    val ok = viewModel.unlockAppWithPin(pin)
                    if (ok) biometricStatus = null
                    ok
                },
            )
        } else {
            ShiftRootContent(
                viewModel = viewModel,
                themeMode = themeMode,
                onChangeTheme = onChangeTheme,
            )
        }
    }
}

@Composable
private fun ShiftRootContent(
    viewModel: ShiftViewModel,
    themeMode: com.genoma.shiftrecorder.ui.theme.ThemeMode,
    onChangeTheme: (com.genoma.shiftrecorder.ui.theme.ThemeMode) -> Unit,
) {
    val context = LocalContext.current
    val settings = remember { com.genoma.shiftrecorder.service.shift.ShiftSettings(context) }
    var guideOpen by rememberSaveable { mutableStateOf(!settings.guideSeen()) }

    val state by viewModel.state.collectAsStateWithLifecycle()
    val lockState by viewModel.appLockState.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val targets by viewModel.targets.collectAsStateWithLifecycle()
    val exportFile by viewModel.export.collectAsStateWithLifecycle()
    val shizukuGuide by viewModel.shizukuGuide.collectAsStateWithLifecycle()

    // Il passo Shizuku non deve mai essere un bottone muto: qui si vede lo stato e si apre l'app.
    shizukuGuide?.let { status ->
        ShizukuGuideDialog(
            status = status,
            onOpenApp = viewModel::openShizukuApp,
            onRecheck = viewModel::recheckShizuku,
            onDismiss = viewModel::dismissShizukuGuide,
        )
    }

    var permissionTick by remember { mutableIntStateOf(0) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        permissionTick++
        viewModel.refreshContactsPermission()
    }
    val missingMandatory = remember(permissionTick) {
        MANDATORY_PERMISSIONS.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
    }
    val missingOptional = remember(permissionTick) {
        OPTIONAL_PERMISSIONS.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
    }

    // I permessi di sistema si cambiano fuori dall'app: al ritorno si rimisura tutto.
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val completeness = remember(state, missingOptional, resumeTick) {
        completenessItems(context, state, missingOptional)
    }
    if (missingMandatory.isNotEmpty()) {
        MandatoryPermissionsGate(
            missing = missingMandatory,
            onRequest = { permissionLauncher.launch(missingMandatory.toTypedArray()) },
        )
        return
    }

    // Il calendario e' la casa: il turno e i contatti sono stanze che si aprono da qui.
    var screen by rememberSaveable { mutableStateOf("calendar") }
    // Il tasto indietro non deve mai chiudere l'app da una stanza interna.
    var targetsBack by rememberSaveable { mutableStateOf("dashboard") }
    if (guideOpen) {
        GuideScreen(
            onFinish = { settings.markGuideSeen(); guideOpen = false },
            onOpenTargets = {
                settings.markGuideSeen()
                guideOpen = false
                targetsBack = "calendar"
                screen = "targets"
            },
        )
        return
    }
    if (screen == "targets") {
        BackHandler { screen = targetsBack }
        TargetsScreen(viewModel = viewModel, onBack = { screen = targetsBack })
        return
    }
    if (screen == "complete") {
        BackHandler { screen = "calendar" }
        CompletenessWizard(
            items = completeness,
            onBack = { screen = "calendar" },
            onAction = { action ->
                when (action) {
                    CompletenessAction.OPTIONAL_PERMISSIONS ->
                        permissionLauncher.launch(missingOptional.toTypedArray())
                    CompletenessAction.SHIZUKU -> viewModel.requestShizuku()
                    CompletenessAction.PIN -> {
                        screen = "dashboard"
                    }
                    else -> performCompletenessAction(context, action)
                }
            },
            onRecheck = { resumeTick++ },
        )
        return
    }
    if (screen == "live") {
        BackHandler { screen = "calendar" }
        LiveRecorderScreen(viewModel = viewModel, onBack = { screen = "calendar" })
        return
    }
    val isPrimaryDestination = screen in setOf("calendar", "folders", "reports")
    if (isPrimaryDestination) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f)) {
                when (screen) {
                    "folders" -> {
                        BackHandler { screen = "calendar" }
                        FoldersScreen(viewModel = viewModel, onBack = { screen = "calendar" })
                    }
                    "reports" -> {
                        BackHandler { screen = "calendar" }
                        ReportsScreen(viewModel = viewModel, onBack = { screen = "calendar" })
                    }
                    else -> {
                        VaultScreen(
                            viewModel = viewModel,
                            onOpenShift = { screen = "dashboard" },
                            onOpenGuide = { guideOpen = true },
                            onOpenLive = { screen = "live" },
                            onOpenFolders = { screen = "folders" },
                            onOpenGroups = { screen = "groups" },
                            onOpenDevices = { screen = "devices" },
                            optionalMissing = missingOptional,
                            onRequestOptional = { permissionLauncher.launch(missingOptional.toTypedArray()) },
                            completeness = completeness,
                            onOpenCompleteness = { screen = "complete" },
                            isDark = themeMode == com.genoma.shiftrecorder.ui.theme.ThemeMode.DARK,
                            onToggleTheme = {
                                onChangeTheme(
                                    if (themeMode == com.genoma.shiftrecorder.ui.theme.ThemeMode.DARK)
                                        com.genoma.shiftrecorder.ui.theme.ThemeMode.LIGHT
                                    else com.genoma.shiftrecorder.ui.theme.ThemeMode.DARK,
                                )
                            },
                        )
                    }
                }
            }
            NavigationBar(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("primary_bottom_nav"),
            ) {
                NavigationBarItem(
                    selected = screen == "calendar",
                    onClick = { screen = "calendar" },
                    icon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_calendar), maxLines = 1) },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("nav_tab_calendar"),
                )
                NavigationBarItem(
                    selected = screen == "folders",
                    onClick = { screen = "folders" },
                    icon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                    label = { Text(stringResource(R.string.folders_title), maxLines = 1) },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("nav_tab_folders"),
                )
                NavigationBarItem(
                    selected = screen == "reports",
                    onClick = { screen = "reports" },
                    icon = { Icon(Icons.Rounded.Report, contentDescription = null) },
                    label = { Text(stringResource(R.string.report_title), maxLines = 1) },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("nav_tab_reports"),
                )
            }
        }
        return
    }
    if (screen == "groups") {
        BackHandler { screen = "calendar" }
        LaunchedEffect(Unit) { viewModel.refreshContactsPermission() }
        val confirmed by viewModel.confirmedGroups.collectAsStateWithLifecycle()
        val suggestions by viewModel.groupSuggestions.collectAsStateWithLifecycle()
        val contactsGranted by viewModel.contactsPermissionGranted.collectAsStateWithLifecycle()
        GroupsScreen(
            confirmedGroups = confirmed,
            pendingSuggestions = suggestions,
            contactsPermissionGranted = contactsGranted,
            isAdmin = viewModel.isAdmin,
            onRequestContactsPermission = {
                permissionLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
            },
            onRunAnalysis = viewModel::runGroupAnalysis,
            onConfirmSuggestion = viewModel::confirmGroup,
            onRejectSuggestion = viewModel::rejectGroup,
            onRenameGroup = viewModel::renameGroup,
            onCreateGroup = { name, _ -> viewModel.createGroup(name) },
        )
        return
    }
    if (screen == "devices") {
        BackHandler { screen = "calendar" }
        LaunchedEffect(Unit) { viewModel.refreshDevices() }
        val devices by viewModel.devices.collectAsStateWithLifecycle()
        DevicesScreen(
            devices = devices,
            onRevokeDevice = viewModel::revokeDevice,
            onDeleteAccount = { viewModel.deleteAccount() },
        )
        return
    }
    if (screen == "calendar") {
        VaultScreen(
            viewModel = viewModel,
            onOpenShift = { screen = "dashboard" },
            onOpenGuide = { guideOpen = true },
            onOpenLive = { screen = "live" },
            onOpenFolders = { screen = "folders" },
            onOpenGroups = { screen = "groups" },
            onOpenDevices = { screen = "devices" },
            optionalMissing = missingOptional,
            onRequestOptional = { permissionLauncher.launch(missingOptional.toTypedArray()) },
            completeness = completeness,
            onOpenCompleteness = { screen = "complete" },
            isDark = themeMode == com.genoma.shiftrecorder.ui.theme.ThemeMode.DARK,
            onToggleTheme = {
                onChangeTheme(
                    if (themeMode == com.genoma.shiftrecorder.ui.theme.ThemeMode.DARK)
                        com.genoma.shiftrecorder.ui.theme.ThemeMode.LIGHT
                    else com.genoma.shiftrecorder.ui.theme.ThemeMode.DARK,
                )
            },
        )
        return
    }

    BackHandler { screen = "calendar" }

    val missingPermissions = remember(permissionTick) { missingRuntimePermissions(context) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
            .testTag("shift_list"),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            androidx.compose.material3.TextButton(onClick = { screen = "calendar" }) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.calendar_title))
            }
        }
        item { Header(state) }

        when {
            // Il PIN si chiede solo se l'utente lo ha acceso: con l'interruttore spento il turno
            // parte e si ferma senza codici (scelta di prodotto 2026-12-10).
            state.pinRequired && !state.pinConfigured -> item {
                PinOnboardingCard(onSave = viewModel::configurePin)
            }

            state.pinRequired && !state.unlocked -> item {
                PinUnlockCardV2(onUnlock = viewModel::unlock, onReset = viewModel::resetPin)
            }

            else -> {
                item { ModeCard(state, viewModel) }
                item { ShiftCard(state, viewModel) }
                // Dopo i comandi vitali: l'avviso non deve mai spingere PIN e turno fuori schermo.
                item { CompletenessBanner(completeness) { screen = "complete" } }
                item {
                    PinRequiredCard(
                        required = state.pinRequired,
                        onToggle = viewModel::setPinRequired,
                    )
                }
                if (state.pinConfigured) item { ChangePinCard(onChange = viewModel::changePin) }
                if (viewModel.isAdmin) {
                    item {
                        AdminScreenSecurityCard(
                            flagSecureEnabled = lockState.flagSecureEnabled,
                            onToggleFlagSecure = { enabled ->
                                viewModel.setAdminFlagSecureDisabled(!enabled)
                            },
                        )
                    }
                }
                item { EngineCard(state, viewModel) }
                item { TranscriptionSettingsCard() }
                item {
                    TargetsCard(
                        count = targets.size,
                        policy = RecordingPolicy.fromKey(state.policy),
                        onManage = { targetsBack = "dashboard"; screen = "targets" },
                    )
                }
                item { SignalsCard(state) }
            }
        }

        item { LiveRecorderCard(onOpen = { screen = "live" }) }

        item {
            PermissionsCard(
                missing = missingPermissions,
                onRequest = { permissionLauncher.launch(missingPermissions.toTypedArray()) },
                onAccessibility = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                onNotifications = {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                },
                onRefresh = { permissionTick++ },
            )
        }

        item {
            Text(
                text = stringResource(R.string.vault_section_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        if (recordings.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.vault_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(recordings, key = { it.id }) { record ->
                RecordingRow(record)
            }
        }

        item {
            ExportRow(
                exportFile = exportFile,
                onExport = viewModel::exportVault,
                onShare = { file ->
                    // Un solo percorso di condivisione (ClipData + FileProvider): SR-06.
                    ShareGateway.shareArchive(context, file, "Condividi archivio")
                    viewModel.clearExport()
                },
            )
        }

        state.lastEvent?.let { event ->
            item {
                Text(
                    text = "${stringResource(R.string.last_event)}: $event",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Header(state: ShiftState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.app_tagline),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(active = state.shiftRunning || state.alwaysOnActive)
            Spacer(Modifier.width(8.dp))
            Text(
                text = when {
                    state.alwaysOnActive -> stringResource(R.string.mode_always_title)
                    state.alwaysOnPaused -> stringResource(R.string.mode_paused)
                    state.shiftRunning -> stringResource(R.string.shift_running)
                    else -> stringResource(R.string.shift_idle)
                },
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.testTag("shift_status_label"),
            )
        }
    }
}

@Composable
private fun PinSetupCard(onSave: (String, String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    SectionCard(title = stringResource(R.string.pin_setup_title)) {
        OutlinedTextField(
            value = pin,
            onValueChange = {
                pin = it.filter(Char::isDigit).take(8)
                error = false
            },
            label = { Text(stringResource(R.string.pin_setup_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = confirm,
            onValueChange = {
                confirm = it.filter(Char::isDigit).take(8)
                error = false
            },
            label = { Text(stringResource(R.string.pin_setup_confirm)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error) {
            Text(
                text = stringResource(R.string.pin_setup_error),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Button(
            onClick = { error = !onSave(pin, confirm) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.pin_setup_action))
        }
    }
}

@Composable
private fun PinUnlockCard(onUnlock: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    SectionCard(title = stringResource(R.string.pin_unlock_title)) {
        OutlinedTextField(
            value = pin,
            onValueChange = {
                pin = it.filter(Char::isDigit).take(8)
                error = false
            },
            label = { Text(stringResource(R.string.pin_setup_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error) {
            Text(
                text = stringResource(R.string.pin_unlock_error),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Button(
            onClick = { error = !onUnlock(pin) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.pin_unlock_action))
        }
    }
}

@Composable
private fun ModeCard(state: ShiftState, viewModel: ShiftViewModel) {
    val alwaysOn = state.mode == ShiftMode.ALWAYS_ON.key
    SectionCard(title = stringResource(R.string.mode_section_title)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !alwaysOn,
                onClick = { if (alwaysOn) viewModel.setMode(ShiftMode.SHIFT) },
                label = { Text(stringResource(R.string.mode_shift_title), maxLines = 1) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("mode_shift"),
            )
            FilterChip(
                selected = alwaysOn,
                onClick = { if (!alwaysOn) viewModel.setMode(ShiftMode.ALWAYS_ON) },
                label = { Text(stringResource(R.string.mode_always_title), maxLines = 1) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("mode_always_on"),
            )
        }
        Text(
            text = stringResource(
                if (alwaysOn) R.string.mode_always_body else R.string.mode_shift_body,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("mode_body"),
        )
        if (alwaysOn) {
            Text(
                text = stringResource(R.string.mode_boot_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ShiftCard(state: ShiftState, viewModel: ShiftViewModel) {
    val alwaysOn = state.mode == ShiftMode.ALWAYS_ON.key
    SectionCard(title = stringResource(R.string.shift_section_title)) {
        Text(
            text = "Motore: ${state.engineKind ?: "in attesa"} · SIM: ${state.simPhase} · VoIP: " +
                if (state.voipActive) "attiva" else "libera",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // In "sempre attivo" non c'e' un turno da aprire: si mette in pausa o si riprende.
        when {
            alwaysOn && state.alwaysOnPaused -> Button(
                onClick = viewModel::resumeAlwaysOn,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mode_resume"),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.mode_resume))
            }

            alwaysOn -> OutlinedButton(
                onClick = viewModel::pauseAlwaysOn,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mode_pause"),
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.mode_pause))
            }

            else -> Button(
                onClick = {
                    if (state.shiftRunning) viewModel.stopShift() else viewModel.startShift()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shift_toggle"),
            ) {
                Icon(
                    imageVector = if (state.shiftRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.shiftRunning) {
                        stringResource(R.string.shift_stop)
                    } else {
                        stringResource(R.string.shift_start)
                    },
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = viewModel::ambient,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.shift_ambient))
            }
            if (state.engineActive) {
                OutlinedButton(
                    onClick = viewModel::stopRecording,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.shift_stop_recording))
                }
            }
        }

        OutlinedButton(onClick = viewModel::lock, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Lock, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.pin_lock_action))
        }
    }
}

@Composable
private fun EngineCard(state: ShiftState, viewModel: ShiftViewModel) {
    SectionCard(title = stringResource(R.string.engine_section_title)) {
        Text(
            text = if (state.shellAvailable) {
                stringResource(R.string.engine_shell)
            } else {
                stringResource(R.string.engine_standalone)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = state.shellReason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = viewModel::requestShizuku, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.engine_request_shizuku))
        }
        OutlinedButton(onClick = viewModel::refreshEngine, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.engine_refresh))
        }
    }
}

@Composable
private fun TargetsCard(count: Int, policy: RecordingPolicy, onManage: () -> Unit) {
    SectionCard(title = stringResource(R.string.targets_title)) {
        Text(
            text = stringResource(R.string.targets_summary, count, policyLabel(policy)),
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = onManage, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.targets_manage))
        }
    }
}

@Composable
private fun SignalsCard(state: ShiftState) {    SectionCard(title = stringResource(R.string.signals_section_title)) {
        SignalRow(stringResource(R.string.signals_sim), state.simPhase != "IDLE")
        SignalRow(stringResource(R.string.signals_voip), state.voipActive)
        SignalRow(stringResource(R.string.signals_accessibility), state.accessibilityConnected)
        SignalRow(stringResource(R.string.signals_notifications), state.notificationAccess)
    }
}

@Composable
private fun SignalRow(label: String, active: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = if (active) {
                stringResource(R.string.signals_on)
            } else {
                stringResource(R.string.signals_off)
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (active) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun PermissionsCard(
    missing: List<String>,
    onRequest: () -> Unit,
    onAccessibility: () -> Unit,
    onNotifications: () -> Unit,
    onRefresh: () -> Unit,
) {
    SectionCard(title = stringResource(R.string.permissions_section_title)) {
        if (missing.isEmpty()) {
            Text(
                text = stringResource(R.string.permissions_all),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            Button(onClick = onRequest, modifier = Modifier.fillMaxWidth()) {
                Text("${stringResource(R.string.permissions_grant)} (${missing.size})")
            }
        }
        OutlinedButton(onClick = onAccessibility, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.permissions_accessibility))
        }
        OutlinedButton(onClick = onNotifications, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.permissions_notifications))
        }
        OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.engine_refresh))
        }
    }
}

@Composable
private fun RecordingRow(record: RecordingEntity) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = record.displayContact() ?: stringResource(R.string.vault_unknown_contact),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = "${formatDateTime(record.startedAtEpochMs)} · " +
                    "${formatDuration(record.durationMs)} · ${record.engine} · " +
                    formatBytes(record.fileSizeBytes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "SHA-256 ${record.sha256.take(16)}…",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.secondary,
            )
            // T-213: un file con durata positiva ma senza segnale non e' "una voce valida".
            // Qui il verdetto misurato alla chiusura, senza inventare nulla per le righe storiche.
            if (record.quality.isNotEmpty() && record.quality != "OK") {
                Text(
                    text = stringResource(R.string.recording_quality_warning, record.quality) +
                        " · ${record.qualityBytesPerSecond} B/s",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("recording_quality_warning"),
                )
            }
        }
    }
}

@Composable
private fun ExportRow(exportFile: File?, onExport: () -> Unit, onShare: (File) -> Unit) {
    SectionCard(title = stringResource(R.string.vault_export)) {
        if (exportFile == null) {
            Button(onClick = onExport, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Download, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.vault_export))
            }
        } else {
            Text(
                text = exportFile.name,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
            Button(onClick = { onShare(exportFile) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Share, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.vault_share))
            }
        }
    }
}

@Composable
private fun PinRequiredCard(required: Boolean, onToggle: (Boolean) -> Unit) {
    SectionCard(title = stringResource(R.string.pin_required_title)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.pin_required_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = required,
                onCheckedChange = onToggle,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("pin_required_switch"),
            )
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
private fun StatusDot(active: Boolean) {
    // Il colore viene dal tema: leggibile sia chiaro sia scuro, mai un valore fisso.
    Box(
        modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(
                if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline,
            ),
    )
}


@Composable
private fun LiveRecorderCard(onOpen: () -> Unit) {
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Rounded.Mic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.live_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(R.string.live_entry_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AdminScreenSecurityCard(
    flagSecureEnabled: Boolean,
    onToggleFlagSecure: (Boolean) -> Unit,
) {
    SectionCard(title = stringResource(R.string.app_lock_admin_security_title)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.app_lock_admin_flag_secure_label),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.app_lock_admin_flag_secure_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = flagSecureEnabled,
                onCheckedChange = onToggleFlagSecure,
                modifier = Modifier.testTag("admin_flag_secure_switch"),
            )
        }
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

private fun launchBiometricPrompt(
    activity: FragmentActivity,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onFallback: (String?) -> Unit,
) {
    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                // Nessun lockout distruttivo: l'utente puo' sempre usare il PIN esistente del turno.
                val msg = when (errorCode) {
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                    BiometricPrompt.ERROR_USER_CANCELED,
                    BiometricPrompt.ERROR_CANCELED -> null
                    else -> errString.toString().takeIf { it.isNotBlank() }
                }
                onFallback(msg)
            }
        },
    )
    val promptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        )
        .build()
    runCatching { prompt.authenticate(promptInfo) }
        .onFailure { onFallback(null) }
}

private fun missingRuntimePermissions(context: Context): List<String> {
    val permissions = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    return permissions.filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }
}
