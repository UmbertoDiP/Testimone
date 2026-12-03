package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.genoma.shiftrecorder.BuildConfig
import com.genoma.shiftrecorder.engine.audio.shizuku.ShizukuGuide
import com.genoma.testimone.bridge.starter.ServiceStarter
import android.os.Process

/**
 * Schermata "Motore avanzato" (Testimone Bridge): mostra stato del motore privilegiato,
 * verifica a 2 segnali (binder vivo + CAPTURE_AUDIO_OUTPUT), comando ADB pronto da copiare
 * e fallback opzionale all'app di compatibilita' se presente sul dispositivo.
 */
@Composable
fun ShizukuGuideDialog(
    status: ShizukuGuide.State,
    onOpenApp: () -> Unit,
    onRecheck: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    val apkPath = context.applicationInfo.sourceDir
    val packageName = context.packageName
    val adbCommand = remember(apkPath, packageName) {
        // Comando reale del Testimone Bridge in-app, non un'etichetta: stessa forma del motore.
        ServiceStarter.commandForUserService(
            appProcess = "app_process64",
            managerApkPath = apkPath,
            managerPackageName = packageName,
            token = "<token>",
            packageName = packageName,
            classname = "com.genoma.testimone.bridge.starter.ServiceStarter",
            processNameSuffix = "ShiftShellAudio",
            callingUid = Process.myUid(),
            signerDigests = emptySet(),
            debug = BuildConfig.DEBUG,
        )
    }

    val statusLabel: String
    val statusDescription: String
    when {
        !status.running && !status.installed -> {
            statusLabel = "Non attivo"
            statusDescription =
                "Avvia Testimone Bridge da PC via ADB con il comando qui sotto, poi premi Verifica."
        }
        !status.running -> {
            statusLabel = "Spento"
            statusDescription =
                "Il motore privilegiato non e' in esecuzione. Riavvialo via ADB oppure usa il fallback."
        }
        !status.granted -> {
            statusLabel = "Permesso mancante"
            statusDescription =
                "Il servizio risponde ma manca l'autorizzazione per Testimone. Conferma il permesso e verifica."
        }
        !status.shellCapture -> {
            statusLabel = "Permesso audio mancante"
            statusDescription =
                "Il binder e' attivo ma CAPTURE_AUDIO_OUTPUT non e' disponibile sul processo shell (UID 2000)."
        }
        else -> {
            statusLabel = "Pronto"
            statusDescription =
                "Testimone Bridge e' attivo e autorizzato per la cattura audio delle chiamate."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Motore avanzato") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Stato: $statusLabel",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = statusDescription,
                    style = MaterialTheme.typography.bodyMedium,
                )

                // Verifica a 2 segnali: binder vivo + CAPTURE_AUDIO_OUTPUT.
                Surface(
                    tonalElevation = 2.dp,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Segnale 1 — Binder attivo: ${if (status.running) "OK" else "NO"}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "Segnale 2 — CAPTURE_AUDIO_OUTPUT: ${if (status.shellCapture) "OK" else "NO"}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                if (!status.running || !status.shellCapture) {
                    Text(
                        text = "Comando ADB:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Surface(
                        tonalElevation = 1.dp,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = adbCommand,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(adbCommand))
                                copied = true
                            },
                        ) {
                            Text(if (copied) "Copiato" else "Copia comando")
                        }
                        if (status.installed) {
                            OutlinedButton(onClick = onOpenApp) {
                                Text("Usa fallback")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = onRecheck) {
                Text("Ho avviato, verifica")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Chiudi")
            }
        },
    )
}
