package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.genoma.shiftrecorder.cloud.CatalogItem
import com.genoma.shiftrecorder.cloud.EntitlementState

/**
 * Invito al cloud mostrato DOPO il primo evento registrato.
 * Non bloccante: l'utente puo' sempre scegliere "Resta locale" (cattura ed export locale restano gratis).
 */
@Composable
fun CloudTrialInviteDialog(
    onStartTrial: () -> Unit,
    onStayLocal: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onStayLocal,
        title = { Text("Prova il Cloud 7 giorni gratis") },
        text = {
            Text(
                "Hai registrato il tuo primo evento. Attiva la prova cloud di 7 giorni senza carta: " +
                    "50 GB di spazio cifrato, fino a 3 dispositivi collegati e 50 monete di benvenuto. " +
                    "I file restano cifrati: si riaprono nell'app con il tuo codice di recupero. " +
                    "Puoi restare in locale gratis in qualsiasi momento."
            )
        },
        confirmButton = {
            Button(
                onClick = onStartTrial,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text("Attiva prova 7 giorni")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onStayLocal,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text("Resta locale")
            }
        },
    )
}

/**
 * Modale esplicita per 402 OUT_OF_CREDITS ("servono N monete") o 403 muro accesso.
 * Dopo l'acquisto nel browser e il ritorno in app, il chiamante rilegge il saldo e riprende l'import.
 */
@Composable
fun InsufficientCoinsDialog(
    requiredCoins: Int,
    currentBalance: Int,
    onBuyCoins: () -> Unit,
    onDismiss: () -> Unit,
) {
    val missing = (requiredCoins - currentBalance).coerceAtLeast(1)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Servono $requiredCoins monete") },
        text = {
            Text(
                "Per completare questa operazione servono $requiredCoins monete " +
                    "(saldo attuale: $currentBalance, mancano $missing). " +
                    "Al ritorno dal checkout l'import riprendera' automaticamente."
            )
        },
        confirmButton = {
            Button(
                onClick = onBuyCoins,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text("Acquista monete")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text("Annulla")
            }
        },
    )
}

/**
 * Scheda Premium e Monete: stato piano, scadenza, saldo e CTA di acquisto (apre Stripe test mode nel browser).
 * Richiede login Google prima del checkout.
 */
@Composable
fun PremiumSheetContent(
    state: EntitlementState?,
    onSelectPlan: (CatalogItem) -> Unit,
    onRefresh: () -> Unit,
    onSignInGoogle: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        var pending by remember { mutableStateOf<CatalogItem?>(null) }
        Text("Premium e Monete", style = MaterialTheme.typography.titleLarge)

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("premium_referral_banner"),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    ReferralContract.CARD_TITLE,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    ReferralContract.PREMIUM_BANNER,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (state == null) {
            Text("Accedi con Google prima del checkout per attivare la prova 7 giorni (50 monete incluse) e vedere i piani.")
            if (onSignInGoogle != null) {
                Button(
                    onClick = onSignInGoogle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("premium_google_login"),
                ) {
                    Text("Accedi con Google")
                }
            }
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text("Aggiorna stato")
            }
            return
        }

        val balanceLabel = if (state.unlimited) "Illimitate (Admin)" else "${state.credits} monete"
        Text("Piano: ${state.plan} (${state.status}) • Saldo: $balanceLabel")
        if (state.status == "trial" && state.expiresAt != null) {
            Text(
                "Prova gratuita 7 giorni attiva fino al ${state.expiresAt.take(10)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (state.readOnly && state.readOnlyUntil != null) {
            Text(
                "Account in sola lettura (30 gg) fino al ${state.readOnlyUntil.take(10)}",
                color = MaterialTheme.colorScheme.error,
            )
        }

        state.catalog.forEach { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(item.label, style = MaterialTheme.typography.titleMedium)
                        Text(String.format("%.2f EUR", item.priceEur))
                    }
                    if (!item.badge.isNullOrBlank()) {
                        Text(item.badge, style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { pending = item },
                        enabled = state.checkoutEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("premium_buy_${item.id}"),
                    ) {
                        Text("Acquista")
                    }
                }
            }
        }

        if (!state.checkoutEnabled) {
            Text(
                "Acquisti in apertura: il pagamento non e' ancora attivo, quindi nessun bottone puo' prendere soldi. "
                    + "La prova gratuita di 7 giorni non richiede pagamento.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("premium_checkout_closed"),
            )
        }

        val chosen = pending
        if (chosen != null) {
            AlertDialog(
                onDismissRequest = { pending = null },
                title = { Text(chosen.label) },
                text = {
                    Text(
                        "Stai per aprire il pagamento reale di "
                            + String.format("%.2f EUR", chosen.priceEur)
                            + ". Paghi su Stripe e il diritto si attiva da solo quando il pagamento risulta incassato.",
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            pending = null
                            onSelectPlan(chosen)
                        },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Text("Continua")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pending = null }) { Text("Annulla") }
                },
            )
        }
    }
}
