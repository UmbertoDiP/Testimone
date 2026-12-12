package com.genoma.shiftrecorder.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class CatalogItem(
    val id: String,
    val kind: String,
    val label: String,
    val priceEur: Double,
    val interval: String?,
    val coins: Int,
    val badge: String?,
)

data class EntitlementState(
    val tier: String,
    val plan: String,
    val status: String,
    val readOnly: Boolean,
    val expiresAt: String?,
    val readOnlyUntil: String?,
    val credits: Int,
    val unlimited: Boolean,
    val catalog: List<CatalogItem>,
    // Se il server non ha la chiave Stripe, il negozio e' chiuso: niente bottoni che falliscono.
    val checkoutEnabled: Boolean = false,
    val checkoutMode: String? = null,
)

sealed class ConsumeResult {
    data class Ok(val balance: Int, val unlimited: Boolean, val charged: Int) : ConsumeResult()
    data class OutOfCredits(val required: Int, val balance: Int, val missing: Int) : ConsumeResult()
    data class Forbidden(val code: String, val reason: String) : ConsumeResult()
    data class Error(val code: String, val reason: String) : ConsumeResult()
}

sealed class CheckoutResult {
    data class Ready(val sessionId: String, val url: String, val mode: String) : CheckoutResult()
    data class Error(val code: String, val reason: String) : CheckoutResult()
}

/**
 * Client HTTP leggero per entitlements, consumo monete idempotente e checkout Stripe (test/live).
 * Nessuna PII nei log; il checkout apre il browser esterno e l'app rilegge gli entitlements al ritorno.
 */
class PremiumClient(
    private val baseUrl: String = "https://testimone-api.dipuortoumberto.workers.dev",
) {
    suspend fun fetchEntitlements(sessionToken: String): Result<EntitlementState> = withContext(Dispatchers.IO) {
        runCatching {
            if (sessionToken.isBlank()) {
                throw IllegalStateException("login_required")
            }
            val conn = (URL("$baseUrl/api/my/entitlements").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Authorization", "Bearer $sessionToken")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 12_000
                readTimeout = 15_000
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(raw)
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("reason", "HTTP $code"))
            }
            val catalogArr = json.optJSONArray("catalog")
            val catalog = buildList {
                if (catalogArr != null) {
                    for (i in 0 until catalogArr.length()) {
                        val it = catalogArr.getJSONObject(i)
                        add(
                            CatalogItem(
                                id = it.optString("id"),
                                kind = it.optString("kind"),
                                label = it.optString("label"),
                                priceEur = it.optDouble("priceEur", 0.0),
                                interval = it.optString("interval").ifBlank { null },
                                coins = it.optInt("coins", 0),
                                badge = it.optString("badge").ifBlank { null },
                            )
                        )
                    }
                }
            }
            EntitlementState(
                tier = json.optString("tier", "free"),
                plan = json.optString("plan", "free"),
                status = json.optString("status", "inactive"),
                readOnly = json.optBoolean("readOnly", false),
                expiresAt = json.optString("expiresAt").ifBlank { null },
                readOnlyUntil = json.optString("readOnlyUntil").ifBlank { null },
                credits = json.optInt("credits", 0),
                unlimited = json.optBoolean("unlimited", false),
                catalog = catalog,
                checkoutEnabled = json.optJSONObject("checkout")?.optBoolean("enabled", false) ?: false,
                checkoutMode = json.optJSONObject("checkout")?.optString("mode").orEmpty().ifBlank { null },
            )
        }
    }

    suspend fun consumeCoins(
        sessionToken: String,
        amount: Int,
        reason: String,
        idempotencyKey: String,
    ): ConsumeResult = withContext(Dispatchers.IO) {
        if (sessionToken.isBlank()) {
            return@withContext ConsumeResult.Forbidden("login_required", "Accedi con Google prima di continuare.")
        }
        try {
            val payload = JSONObject()
                .put("amount", amount)
                .put("reason", reason)
                .put("idempotencyKey", idempotencyKey)
                .toString()
            val conn = (URL("$baseUrl/api/my/coins/consume").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Authorization", "Bearer $sessionToken")
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 12_000
                readTimeout = 15_000
            }
            OutputStreamWriter(conn.outputStream).use { it.write(payload) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(raw)
            if (code == 402 || json.optString("code") == "OUT_OF_CREDITS") {
                return@withContext ConsumeResult.OutOfCredits(
                    required = json.optInt("required", amount),
                    balance = json.optInt("balance", 0),
                    missing = json.optInt("missing", amount),
                )
            }
            if (code == 401 || code == 403) {
                return@withContext ConsumeResult.Forbidden(
                    code = json.optString("code", "http_$code"),
                    reason = json.optString("reason", "Operazione non consentita (HTTP $code)"),
                )
            }
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                return@withContext ConsumeResult.Error(
                    code = json.optString("code", "http_$code"),
                    reason = json.optString("reason", "HTTP $code"),
                )
            }
            ConsumeResult.Ok(
                balance = json.optInt("balance", 0),
                unlimited = json.optBoolean("unlimited", false),
                charged = json.optInt("charged", 0),
            )
        } catch (e: Exception) {
            ConsumeResult.Error("network", e.message ?: "errore di rete")
        }
    }

    suspend fun createCheckout(sessionToken: String, planId: String): CheckoutResult = withContext(Dispatchers.IO) {
        if (sessionToken.isBlank()) {
            return@withContext CheckoutResult.Error("login_required", "Accedi con Google prima del checkout.")
        }
        try {
            val payload = JSONObject().put("planId", planId).toString()
            val conn = (URL("$baseUrl/api/coins/checkout").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Authorization", "Bearer $sessionToken")
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 12_000
                readTimeout = 15_000
            }
            OutputStreamWriter(conn.outputStream).use { it.write(payload) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(raw)
            val url = json.optString("url")
            val mode = json.optString("mode", "test")
            if (code !in 200..299 || !json.optBoolean("ok", false) || url.isBlank()) {
                return@withContext CheckoutResult.Error(
                    code = json.optString("code", "http_$code"),
                    reason = json.optString("reason", "HTTP $code"),
                )
            }
            // Il blocco del modo live vive sul server (STRIPE_LIVE_PIN): qui non si duplica,
            // altrimenti il pagamento vero resterebbe impossibile anche con tutto configurato.
            CheckoutResult.Ready(
                sessionId = json.optString("id"),
                url = url,
                mode = mode,
            )
        } catch (e: Exception) {
            CheckoutResult.Error("network", e.message ?: "errore di rete")
        }
    }
}

