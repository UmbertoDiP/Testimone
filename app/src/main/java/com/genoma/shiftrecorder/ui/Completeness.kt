package com.genoma.shiftrecorder.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.service.shift.ShiftState

/** Cosa manca perche' il Testimone salvi tutto: un solo modello, una sola verita'. */
enum class CompletenessAction {
    OPTIONAL_PERMISSIONS,
    ACCESSIBILITY,
    NOTIFICATIONS,
    BATTERY,
    SHIZUKU,
    PIN,
}

enum class CompletenessWeight { ESSENTIAL, IMPORTANT, BETTER }

data class CompletenessItem(
    val id: String,
    @StringRes val title: Int,
    @StringRes val why: Int,
    val done: Boolean,
    val weight: CompletenessWeight,
    val action: CompletenessAction,
)

private val ICONS = mapOf(
    "permissions" to Icons.Rounded.Security,
    "optional" to Icons.Rounded.Contacts,
    "accessibility" to Icons.Rounded.VerifiedUser,
    "notifications" to Icons.Rounded.NotificationsActive,
    "battery" to Icons.Rounded.BatterySaver,
    "shizuku" to Icons.Rounded.GraphicEq,
    "pin" to Icons.Rounded.Lock,
)

fun iconFor(item: CompletenessItem) = ICONS[item.id] ?: Icons.Rounded.Security

private fun granted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/**
 * Fotografia di quanto il Testimone e' completo.
 * I permessi obbligatori sono gia' bloccanti all'avvio, ma restano nel modello
 * perche' una revoca a meta' sessione deve comparire anche qui.
 */
fun completenessItems(
    context: Context,
    state: ShiftState,
    optionalMissing: List<String>,
): List<CompletenessItem> {
    val batteryFree = context.getSystemService(PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(context.packageName) == true
    return listOf(
        CompletenessItem(
            id = "permissions",
            title = R.string.complete_perm_title,
            why = R.string.complete_perm_why,
            done = MANDATORY_PERMISSIONS.all { granted(context, it) },
            weight = CompletenessWeight.ESSENTIAL,
            action = CompletenessAction.OPTIONAL_PERMISSIONS,
        ),
        CompletenessItem(
            id = "optional",
            title = R.string.complete_optional_title,
            why = R.string.complete_optional_why,
            done = optionalMissing.isEmpty(),
            weight = CompletenessWeight.IMPORTANT,
            action = CompletenessAction.OPTIONAL_PERMISSIONS,
        ),
        CompletenessItem(
            id = "accessibility",
            title = R.string.complete_accessibility_title,
            why = R.string.complete_accessibility_why,
            done = state.accessibilityConnected,
            weight = CompletenessWeight.IMPORTANT,
            action = CompletenessAction.ACCESSIBILITY,
        ),
        CompletenessItem(
            id = "notifications",
            title = R.string.complete_notifications_title,
            why = R.string.complete_notifications_why,
            done = state.notificationAccess,
            weight = CompletenessWeight.ESSENTIAL,
            action = CompletenessAction.NOTIFICATIONS,
        ),
        CompletenessItem(
            id = "battery",
            title = R.string.complete_battery_title,
            why = R.string.complete_battery_why,
            done = batteryFree,
            weight = CompletenessWeight.ESSENTIAL,
            action = CompletenessAction.BATTERY,
        ),
        CompletenessItem(
            id = "shizuku",
            title = R.string.complete_shizuku_title,
            why = R.string.complete_shizuku_why,
            done = state.shellAvailable,
            weight = CompletenessWeight.BETTER,
            action = CompletenessAction.SHIZUKU,
        ),
        CompletenessItem(
            id = "pin",
            title = R.string.complete_pin_title,
            why = R.string.complete_pin_why,
            done = !state.pinRequired || state.pinConfigured,
            weight = CompletenessWeight.ESSENTIAL,
            action = CompletenessAction.PIN,
        ),
    )
}

fun missingCount(items: List<CompletenessItem>): Int = items.count { !it.done }

/** Il banner permanente: c'e' finche' il fascicolo e' parziale. */
@Composable
fun CompletenessBanner(items: List<CompletenessItem>, onOpen: () -> Unit) {
    val missing = missingCount(items)
    if (missing == 0) return
    val essential = items.count { !it.done && it.weight == CompletenessWeight.ESSENTIAL }
    val container =
        if (essential > 0) MaterialTheme.colorScheme.errorContainer
        else MaterialTheme.colorScheme.secondaryContainer
    val content =
        if (essential > 0) MaterialTheme.colorScheme.onErrorContainer
        else MaterialTheme.colorScheme.onSecondaryContainer
    // Una riga sola: il dettaglio dei passaggi vive nel wizard, cosi' il calendario
    // resta in alto (il banner pieno occupava 264 px).
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.complete_banner_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpen) {
                Text(stringResource(R.string.complete_banner_cta))
            }
        }
    }
}

/**
 * Wizard dei flussi: ogni passo dice cosa manca, cosa non viene salvato e
 * porta al punto esatto in cui si sistema.
 */
@Composable
fun CompletenessWizard(
    items: List<CompletenessItem>,
    onBack: () -> Unit,
    onAction: (CompletenessAction) -> Unit,
    onRecheck: () -> Unit,
) {
    val done = items.count { it.done }
    val total = items.size
    val missing = total - done

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = stringResource(R.string.day_back))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.complete_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.complete_lead),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.complete_progress, done, total),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    LinearProgressIndicator(
                        progress = { if (total == 0) 1f else done.toFloat() / total },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = if (missing == 0) stringResource(R.string.complete_all_body)
                        else stringResource(R.string.complete_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(items, key = { it.id }) { item ->
            val container = when {
                item.done -> MaterialTheme.colorScheme.surface
                item.weight == CompletenessWeight.ESSENTIAL -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.surface
            }
            Card(colors = CardDefaults.cardColors(containerColor = container)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (item.done) Icons.Rounded.CheckCircle else iconFor(item),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = if (item.done) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(item.title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(
                                if (item.done) R.string.complete_step_done else R.string.complete_step_missing,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.done) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        text = stringResource(item.why),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!item.done) {
                        Button(onClick = { onAction(item.action) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(actionLabel(item.action)))
                        }
                    }
                }
            }
        }
        item {
            TextButton(onClick = onRecheck, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.complete_recheck))
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@StringRes
private fun actionLabel(action: CompletenessAction): Int = when (action) {
    CompletenessAction.OPTIONAL_PERMISSIONS -> R.string.complete_action_grant
    CompletenessAction.SHIZUKU -> R.string.complete_action_shizuku
    CompletenessAction.PIN -> R.string.complete_action_pin
    else -> R.string.complete_action_open
}

/** Apre il punto esatto di Android per il passo scelto. */
fun performCompletenessAction(context: Context, action: CompletenessAction) {
    val intent = when (action) {
        CompletenessAction.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        CompletenessAction.NOTIFICATIONS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        CompletenessAction.BATTERY -> Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        ).takeIf { it.resolveActivity(context.packageManager) != null }
            ?: Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        else -> return
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
