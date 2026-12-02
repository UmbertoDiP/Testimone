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

    var consentAcknowledged: Boolean
        get() = prefs.getBoolean(KEY_CONSENT, false)
        set(value) = prefs.edit().putBoolean(KEY_CONSENT, value).apply()

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var sessionToken: String?
        get() = prefs.getString(KEY_SESSION, null)
        set(value) = prefs.edit().putString(KEY_SESSION, value).apply()

    var role: String
        get() = prefs.getString(KEY_ROLE, "user") ?: "user"
        set(value) = prefs.edit().putString(KEY_ROLE, value).apply()

    var expiresAt: String?
        get() = prefs.getString(KEY_EXPIRES, null)
        set(value) = prefs.edit().putString(KEY_EXPIRES, value).apply()

    var emailMasked: String?
        get() = prefs.getString(KEY_EMAIL, null)
        set(value) = prefs.edit().putString(KEY_EMAIL, value).apply()

    var keyFile: ByteArray?
        get() = decode(prefs.getString(KEY_KEYFILE, null))
        set(value) = prefs.edit().putString(KEY_KEYFILE, value?.let(::encode)).apply()

    var sealedVmk: ByteArray?
        get() = decode(prefs.getString(KEY_VMK, null))
        set(value) = prefs.edit().putString(KEY_VMK, value?.let(::encode)).apply()

    var sealedRecoveryCode: ByteArray?
        get() = decode(prefs.getString(KEY_CODE, null))
        set(value) = prefs.edit().putString(KEY_CODE, value?.let(::encode)).apply()

    var epoch: Int
        get() = prefs.getInt(KEY_EPOCH, 1)
        set(value) = prefs.edit().putInt(KEY_EPOCH, value).apply()

    var lastBackupAtMs: Long
        get() = prefs.getLong(KEY_LAST_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_AT, value).apply()

    var lastFiles: Int
        get() = prefs.getInt(KEY_LAST_FILES, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_FILES, value).apply()

    var lastBytes: Long
        get() = prefs.getLong(KEY_LAST_BYTES, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_BYTES, value).apply()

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
        get() = File(appContext.filesDir, "cloud-index.json")

    fun clearSession() {
        prefs.edit()
            .remove(KEY_SESSION)
            .remove(KEY_ROLE)
            .remove(KEY_EXPIRES)
            .remove(KEY_EMAIL)
            .apply()
    }

    fun clearKeyMaterial() {
        prefs.edit()
            .remove(KEY_KEYFILE)
            .remove(KEY_VMK)
            .remove(KEY_CODE)
            .apply()
    }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(text: String?): ByteArray? =
        if (text.isNullOrBlank()) null else runCatching { Base64.decode(text, Base64.NO_WRAP) }.getOrNull()

    private companion object {
        const val NAME = "testimone_cloud"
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
        const val KEY_DEVICE = "device"
    }
}
