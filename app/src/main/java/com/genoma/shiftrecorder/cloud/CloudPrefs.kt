package com.genoma.shiftrecorder.cloud

import android.content.Context
import android.util.Base64
import java.io.File
import java.util.UUID

/**
 * Preferenze del cloud: consenso, sessione e materiale della chiave.
 *
 * La VMK e il codice di recupero sono sigillati dal Keystore: nel file non c'e' mai
 * nulla di leggibile. Il codice si conserva per poterlo rimostrare all'utente, con lo
 * stesso livello di protezione della chiave che gia' custodiamo.
 */
class CloudPrefs(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    private fun scopePrefix(): String {
        val sub = activeAccountSub?.trim().orEmpty()
        if (sub.isEmpty()) return ""
        val safe = sub.replace(Regex("[^A-Za-z0-9_-]"), "_").take(64)
        return "acct_${safe}_"
    }

    private fun scopedKey(base: String): String = scopePrefix() + base

    var activeAccountSub: String?
        get() = prefs.getString(KEY_ACTIVE_SUB, null)
        set(value) {
            val clean = value?.trim()?.takeIf { it.isNotEmpty() }
            if (clean == null) {
                prefs.edit().remove(KEY_ACTIVE_SUB).apply()
            } else {
                migrateLegacyToAccountIfNeeded(clean)
                val known = knownAccounts.toMutableSet().apply { add(clean) }
                prefs.edit()
                    .putString(KEY_ACTIVE_SUB, clean)
                    .putStringSet(KEY_KNOWN_ACCOUNTS, known)
                    .apply()
            }
        }

    val knownAccounts: Set<String>
        get() = prefs.getStringSet(KEY_KNOWN_ACCOUNTS, emptySet())?.toSet() ?: emptySet()

    fun switchAccount(targetSub: String): Boolean {
        val clean = targetSub.trim()
        if (clean.isEmpty()) return false
        activeAccountSub = clean
        return true
    }

    private fun migrateLegacyToAccountIfNeeded(sub: String) {
        val safe = sub.replace(Regex("[^A-Za-z0-9_-]"), "_").take(64)
        val prefix = "acct_${safe}_"
        val marker = "${prefix}migrated"
        if (prefs.getBoolean(marker, false)) return
        val editor = prefs.edit().putBoolean(marker, true)
        val keysToCopy = listOf(
            KEY_CONSENT, KEY_ENABLED, KEY_SESSION, KEY_ROLE, KEY_EXPIRES, KEY_EMAIL,
            KEY_KEYFILE, KEY_VMK, KEY_CODE, KEY_EPOCH, KEY_LAST_AT, KEY_LAST_FILES, KEY_LAST_BYTES
        )
        for (k in keysToCopy) {
            if (prefs.contains(k) && !prefs.contains(prefix + k)) {
                when (val raw = prefs.all[k]) {
                    is Boolean -> editor.putBoolean(prefix + k, raw)
                    is Int -> editor.putInt(prefix + k, raw)
                    is Long -> editor.putLong(prefix + k, raw)
                    is String -> editor.putString(prefix + k, raw)
                }
            }
        }
        val legacyIdx = File(appContext.filesDir, "cloud-index.json")
        val scopedIdx = File(appContext.filesDir, "cloud-index-$safe.json")
        if (legacyIdx.exists() && !scopedIdx.exists()) {
            runCatching { legacyIdx.copyTo(scopedIdx, overwrite = false) }
        }
        editor.apply()
    }

    var consentAcknowledged: Boolean
        get() = prefs.getBoolean(scopedKey(KEY_CONSENT), false)
        set(value) = prefs.edit().putBoolean(scopedKey(KEY_CONSENT), value).apply()

    var enabled: Boolean
        get() = prefs.getBoolean(scopedKey(KEY_ENABLED), false)
        set(value) = prefs.edit().putBoolean(scopedKey(KEY_ENABLED), value).apply()

    var sessionToken: String?
        get() = prefs.getString(scopedKey(KEY_SESSION), null)
        set(value) = prefs.edit().putString(scopedKey(KEY_SESSION), value).apply()

    var role: String
        get() = prefs.getString(scopedKey(KEY_ROLE), "user") ?: "user"
        set(value) = prefs.edit().putString(scopedKey(KEY_ROLE), value).apply()

    var expiresAt: String?
        get() = prefs.getString(scopedKey(KEY_EXPIRES), null)
        set(value) = prefs.edit().putString(scopedKey(KEY_EXPIRES), value).apply()

    var emailMasked: String?
        get() = prefs.getString(scopedKey(KEY_EMAIL), null)
        set(value) = prefs.edit().putString(scopedKey(KEY_EMAIL), value).apply()

    var keyFile: ByteArray?
        get() = decode(prefs.getString(scopedKey(KEY_KEYFILE), null))
        set(value) = prefs.edit().putString(scopedKey(KEY_KEYFILE), value?.let(::encode)).apply()

    var sealedVmk: ByteArray?
        get() = decode(prefs.getString(scopedKey(KEY_VMK), null))
        set(value) = prefs.edit().putString(scopedKey(KEY_VMK), value?.let(::encode)).apply()

    var sealedRecoveryCode: ByteArray?
        get() = decode(prefs.getString(scopedKey(KEY_CODE), null))
        set(value) = prefs.edit().putString(scopedKey(KEY_CODE), value?.let(::encode)).apply()

    var epoch: Int
        get() = prefs.getInt(scopedKey(KEY_EPOCH), 1)
        set(value) = prefs.edit().putInt(scopedKey(KEY_EPOCH), value).apply()

    var lastBackupAtMs: Long
        get() = prefs.getLong(scopedKey(KEY_LAST_AT), 0L)
        set(value) = prefs.edit().putLong(scopedKey(KEY_LAST_AT), value).apply()

    var lastFiles: Int
        get() = prefs.getInt(scopedKey(KEY_LAST_FILES), 0)
        set(value) = prefs.edit().putInt(scopedKey(KEY_LAST_FILES), value).apply()

    var lastBytes: Long
        get() = prefs.getLong(scopedKey(KEY_LAST_BYTES), 0L)
        set(value) = prefs.edit().putLong(scopedKey(KEY_LAST_BYTES), value).apply()

    /** Ultimo avvio automatico del backup (debounce delle catture live). */
    var lastAutoSyncAtMs: Long
        get() = prefs.getLong(scopedKey(KEY_AUTO_SYNC), 0L)
        set(value) = prefs.edit().putLong(scopedKey(KEY_AUTO_SYNC), value).apply()

    /**
     * Limite di rete scelto dall'utente: false (default) = backup anche con dati mobili,
     * true = solo Wi-Fi. E' un'impostazione del dispositivo, non dell'account.
     */
    var wifiOnly: Boolean
        get() = prefs.getBoolean(KEY_WIFI_ONLY, false)
        set(value) = prefs.edit().putBoolean(KEY_WIFI_ONLY, value).apply()

    /** Identificativo dell'installazione: non contiene dati personali. */
    val deviceId: String
        get() {
            val existing = prefs.getString(KEY_DEVICE, null)
            if (existing != null) return existing
            val created = UUID.randomUUID().toString().replace("-", "").take(24)
            prefs.edit().putString(KEY_DEVICE, created).apply()
            return created
        }

    val indexFile: File
        get() {
            val sub = activeAccountSub?.trim().orEmpty()
            if (sub.isEmpty()) return File(appContext.filesDir, "cloud-index.json")
            val safe = sub.replace(Regex("[^A-Za-z0-9_-]"), "_").take(64)
            return File(appContext.filesDir, "cloud-index-$safe.json")
        }

    fun clearSession() {
        prefs.edit()
            .remove(scopedKey(KEY_SESSION))
            .remove(scopedKey(KEY_ROLE))
            .remove(scopedKey(KEY_EXPIRES))
            .remove(scopedKey(KEY_EMAIL))
            .apply()
    }

    fun clearKeyMaterial() {
        prefs.edit()
            .remove(scopedKey(KEY_KEYFILE))
            .remove(scopedKey(KEY_VMK))
            .remove(scopedKey(KEY_CODE))
            .apply()
    }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(text: String?): ByteArray? =
        if (text.isNullOrBlank()) null else runCatching { Base64.decode(text, Base64.NO_WRAP) }.getOrNull()

    private companion object {
        const val NAME = "testimone_cloud"
        const val KEY_ACTIVE_SUB = "active_account_sub"
        const val KEY_KNOWN_ACCOUNTS = "known_accounts"
        const val KEY_CONSENT = "consent"
        const val KEY_ENABLED = "enabled"
        const val KEY_SESSION = "session"
        const val KEY_ROLE = "role"
        const val KEY_EXPIRES = "expires"
        const val KEY_EMAIL = "email"
        const val KEY_KEYFILE = "keyfile"
        const val KEY_VMK = "vmk"
        const val KEY_CODE = "code"
        const val KEY_EPOCH = "epoch"
        const val KEY_LAST_AT = "last_at"
        const val KEY_LAST_FILES = "last_files"
        const val KEY_LAST_BYTES = "last_bytes"
        const val KEY_AUTO_SYNC = "last_auto_sync"
        const val KEY_DEVICE = "device"
        const val KEY_WIFI_ONLY = "wifi_only"
    }
}
