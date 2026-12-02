package com.genoma.shiftrecorder.ui

import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.genoma.shiftrecorder.R

/** Permessi senza i quali l'app non puo' registrare: la porta resta chiusa finche' mancano. */
val MANDATORY_PERMISSIONS = listOf(
    Manifest.permission.RECORD_AUDIO,
    Manifest.permission.READ_PHONE_STATE,
    Manifest.permission.READ_CALL_LOG,
)

/** Permessi che arricchiscono il registro ma non bloccano l'avvio. */
val OPTIONAL_PERMISSIONS = listOf(
    Manifest.permission.READ_CONTACTS,
    Manifest.permission.READ_SMS,
    Manifest.permission.POST_NOTIFICATIONS,
)

private fun permissionLabel(permission: String): Int = when (permission) {
    Manifest.permission.RECORD_AUDIO -> R.string.perm_audio_label
    Manifest.permission.READ_PHONE_STATE -> R.string.perm_phone_label
    Manifest.permission.READ_CALL_LOG -> R.string.perm_calllog_label
    Manifest.permission.READ_CONTACTS -> R.string.perm_contacts_label
    Manifest.permission.READ_SMS -> R.string.perm_sms_label
    Manifest.permission.POST_NOTIFICATIONS -> R.string.perm_notifications_label
    else -> R.string.perm_other_label
}

private fun permissionWhy(permission: String): Int = when (permission) {
    Manifest.permission.RECORD_AUDIO -> R.string.perm_audio_why
    Manifest.permission.READ_PHONE_STATE -> R.string.perm_phone_why
    Manifest.permission.READ_CALL_LOG -> R.string.perm_calllog_why
    Manifest.permission.READ_CONTACTS -> R.string.perm_contacts_why
    Manifest.permission.READ_SMS -> R.string.perm_sms_why
    Manifest.permission.POST_NOTIFICATIONS -> R.string.perm_notifications_why
    else -> R.string.perm_other_why
}

@Composable
private fun PermissionRow(permission: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(
            Icons.Rounded.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Column(Modifier.fillMaxWidth()) {
            Text(
                stringResource(permissionLabel(permission)),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(permissionWhy(permission)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Schermata bloccante: finche' mancano i permessi obbligatori l'app non si apre. */
@Composable
fun MandatoryPermissionsGate(missing: List<String>, onRequest: () -> Unit) {
    androidx.activity.compose.BackHandler { /* il tasto indietro non aggira il gate */ }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Rounded.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.size(14.dp))
        Text(
            stringResource(R.string.perm_gate_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            stringResource(R.string.perm_gate_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            missing.forEach { PermissionRow(it) }
        }
        Spacer(Modifier.size(22.dp))
        Button(onClick = onRequest, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.perm_gate_button))
        }
    }
}

/** Banner compatto nella home per i permessi opzionali mancanti. */
@Composable
fun OptionalPermissionsBanner(count: Int, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                stringResource(R.string.perm_optional_banner, count),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.perm_details),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Dettaglio dei permessi opzionali, con la stessa spiegazione del gate. */
@Composable
fun OptionalPermissionsDialog(missing: List<String>, onDismiss: () -> Unit, onRequest: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perm_optional_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.perm_optional_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                missing.forEach { PermissionRow(it) }
            }
        },
        confirmButton = {
            Button(onClick = onRequest) { Text(stringResource(R.string.perm_optional_button)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.perm_close)) }
        },
    )
}
