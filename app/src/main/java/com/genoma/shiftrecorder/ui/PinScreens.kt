package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@Composable
private fun PinField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(8)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
}
