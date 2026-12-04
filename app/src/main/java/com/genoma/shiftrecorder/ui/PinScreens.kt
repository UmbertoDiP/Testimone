package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.genoma.shiftrecorder.R

/**
 * Il PIN e' un interruttore, non una serratura: avvia e ferma il turno.
 * Nessuna email, nessun account, nessun codice: chi lo dimentica lo reimposta
 * senza perdere le registrazioni.
 */
@Composable
fun PinOnboardingCard(onSave: (String, String) -> Boolean) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var pin by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf(false) }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "${step + 1}/3",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            when (step) {
                0 -> {
                    Text(
                        stringResource(R.string.pin_onboarding_one_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(stringResource(R.string.pin_onboarding_one_body), style = MaterialTheme.typography.bodyMedium)
                }

                1 -> {
                    Text(
                        stringResource(R.string.pin_onboarding_two_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(stringResource(R.string.pin_onboarding_two_body), style = MaterialTheme.typography.bodyMedium)
                }

                else -> {
                    Text(
                        stringResource(R.string.pin_onboarding_three_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(stringResource(R.string.pin_onboarding_three_body), style = MaterialTheme.typography.bodySmall)
                    PinField(value = pin, onChange = { pin = it }, label = stringResource(R.string.pin_setup_hint))
                    PinField(
                        value = confirm,
                        onChange = { confirm = it },
                        label = stringResource(R.string.pin_setup_confirm),
                    )
                    if (error) {
                        Text(stringResource(R.string.pin_setup_error), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (step > 0) {
                    OutlinedButton(onClick = { step-- }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.pin_onboarding_back))
                    }
                }
                Button(
                    onClick = {
                        if (step < 2) step++ else {
                            error = !onSave(pin, confirm)
                            if (!error) {
                                pin = ""
                                confirm = ""
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        if (step < 2) stringResource(R.string.pin_onboarding_next)
                        else stringResource(R.string.pin_onboarding_create),
                    )
                }
            }
        }
    }
}

@Composable
fun PinUnlockCardV2(onUnlock: (String) -> Boolean, onReset: (String) -> Boolean) {
    var pin by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf(false) }
    var resetOpen by rememberSaveable { mutableStateOf(false) }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.pin_unlock_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(stringResource(R.string.pin_help), style = MaterialTheme.typography.bodySmall)
            PinField(value = pin, onChange = { pin = it }, label = stringResource(R.string.pin_setup_hint))
            if (error) {
                Text(stringResource(R.string.pin_unlock_error), color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = {
                    error = !onUnlock(pin)
                    if (!error) pin = ""
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.pin_unlock_action)) }
            TextButton(onClick = { resetOpen = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pin_forgot))
            }
        }
    }

    if (resetOpen) {
        ResetPinDialog(
            onDismiss = { resetOpen = false },
            onReset = { newPin ->
                val ok = onReset(newPin)
                resetOpen = false
                ok
            },
        )
    }
}

@Composable
fun ChangePinCard(onChange: (String, String) -> Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    var current by rememberSaveable { mutableStateOf("") }
    var next by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf(false) }
    var done by rememberSaveable { mutableStateOf(false) }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.pin_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (open) {
                PinField(value = current, onChange = { current = it }, label = stringResource(R.string.pin_change_current))
                PinField(value = next, onChange = { next = it }, label = stringResource(R.string.pin_change_new))
                if (error) {
                    Text(stringResource(R.string.pin_change_error), color = MaterialTheme.colorScheme.error)
                }
                if (done) {
                    Text(stringResource(R.string.pin_change_done), color = MaterialTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { open = false; done = false; error = false }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.targets_cancel))
                    }
                    Button(
                        onClick = {
                            val ok = onChange(current, next)
                            error = !ok
                            done = ok
                            if (ok) {
                                current = ""
                                next = ""
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.pin_change_action)) }
                }
            } else {
                OutlinedButton(onClick = { open = true; done = false; error = false }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.pin_change))
                }
            }
        }
    }
}

@Composable
private fun ResetPinDialog(onDismiss: () -> Unit, onReset: (String) -> Boolean) {
    var next by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pin_reset_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.pin_reset_body))
                PinField(value = next, onChange = { next = it }, label = stringResource(R.string.pin_reset_new))
                PinField(
                    value = confirm,
                    onChange = { confirm = it },
                    label = stringResource(R.string.pin_change_confirm),
                )
                if (error) {
                    Text(stringResource(R.string.pin_setup_error), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = !(next == confirm && onReset(next))
            }) { Text(stringResource(R.string.pin_reset_action)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.targets_cancel)) }
        },
    )
}

/**
 * Schermata di blocco dell'app: riutilizza il PIN esistente del turno come fallback
 * e offre la biometria quando disponibile. Nessun dato del vault viene montato finche'
 * l'utente non supera questo gate.
 */
@Composable
fun AppLockScreen(
    biometricAvailable: Boolean,
    biometricStatusMessage: String?,
    onRequestBiometric: () -> Unit,
    onUnlockWithPin: (String) -> Boolean,
) {
    var pin by rememberSaveable { mutableStateOf("") }
    var pinError by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 24.dp)
            .testTag("app_lock_screen"),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                    Text(
                        text = stringResource(R.string.app_lock_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("app_lock_title"),
                    )
                }

                Text(
                    text = stringResource(R.string.app_lock_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (biometricAvailable) {
                    Button(
                        onClick = onRequestBiometric,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("app_lock_biometric_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.app_lock_biometric_action))
                    }
                } else {
                    Text(
                        text = stringResource(R.string.app_lock_biometric_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (!biometricStatusMessage.isNullOrBlank()) {
                    Text(
                        text = biometricStatusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("app_lock_biometric_status"),
                    )
                }

                Spacer(Modifier.height(2.dp))

                Text(
                    text = stringResource(R.string.app_lock_pin_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                PinField(
                    value = pin,
                    onChange = {
                        pin = it
                        pinError = false
                    },
                    label = stringResource(R.string.pin_setup_hint),
                    modifier = Modifier.testTag("app_lock_pin_input"),
                )

                if (pinError) {
                    Text(
                        text = stringResource(R.string.pin_unlock_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("app_lock_pin_error"),
                    )
                }

                OutlinedButton(
                    onClick = {
                        val unlocked = onUnlockWithPin(pin)
                        pinError = !unlocked
                        if (unlocked) {
                            pin = ""
                        }
                    },
                    enabled = pin.length in 4..8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("app_lock_pin_submit"),
                ) {
                    Text(stringResource(R.string.app_lock_pin_action))
                }
            }
        }
    }
}

@Composable
private fun PinField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(8)) },
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        singleLine = true,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
}
