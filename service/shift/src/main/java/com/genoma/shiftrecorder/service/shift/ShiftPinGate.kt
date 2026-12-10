package com.genoma.shiftrecorder.service.shift

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/**
 * PIN del turno protetto da Android Keystore.
 *
 * Il PIN non viene mai salvato: si conserva solo HMAC-SHA256(salt || pin) con la chiave
 * generata nel Keystore (non esportabile, legata al dispositivo). Il confronto e'
 * constant-time e lo sblocco dura una finestra limitata.
 */
class ShiftPinGate(context: Context) {

    companion object {
        private const val PREFS = "shift-pin"
        private const val KEY_SALT = "salt"
        private const val KEY_VERIFIER = "verifier"
        private const val KEY_UNLOCKED_AT = "unlocked_at"
        private const val KEY_REQUIRED = "required"
        private const val KEY_ALIAS = "shiftrecorder.pin.hmac"
        private const val SESSION_MS = 30 * 60 * 1000L
        private val PIN_PATTERN = Regex("^\\d{4,8}$")
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isConfigured(): Boolean = prefs.getString(KEY_VERIFIER, null) != null

    /**
     * Il PIN si CHIEDE solo se l'utente lo ha acceso (default: spento, 2026-12-10).
     * Scelta di prodotto: prima si fa funzionare l'app senza attriti, poi si decide se imporlo.
     */
    fun isRequired(): Boolean = prefs.getBoolean(KEY_REQUIRED, false)

    fun setRequired(required: Boolean) {
        prefs.edit().putBoolean(KEY_REQUIRED, required).apply()
        if (!required) lock()
    }

    /** Il cancello e' attivo solo con la richiesta accesa e un PIN impostato. */
    fun isActive(): Boolean = isRequired() && isConfigured()

    /** Sbloccato quando il PIN non serve: nessun altro controllo deve fermare il turno. */
    fun isOpen(nowMs: Long = System.currentTimeMillis()): Boolean =
        ShiftModePolicy.pinAllowsStart(isActive(), isUnlocked(nowMs))

    fun configure(pin: String): Boolean {
        if (!PIN_PATTERN.matches(pin)) return false
        return runCatching {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val verifier = hmac(salt + pin.toByteArray(Charsets.UTF_8))
            prefs.edit()
                .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString(KEY_VERIFIER, Base64.encodeToString(verifier, Base64.NO_WRAP))
                .putLong(KEY_UNLOCKED_AT, System.currentTimeMillis())
                .apply()
            true
        }.getOrDefault(false)
    }

    fun verify(pin: String): Boolean {
        if (!PIN_PATTERN.matches(pin)) return false
        val saltEncoded = prefs.getString(KEY_SALT, null) ?: return false
        val verifierEncoded = prefs.getString(KEY_VERIFIER, null) ?: return false
        return runCatching {
            val salt = Base64.decode(saltEncoded, Base64.NO_WRAP)
            val expected = Base64.decode(verifierEncoded, Base64.NO_WRAP)
            MessageDigest.isEqual(expected, hmac(salt + pin.toByteArray(Charsets.UTF_8)))
        }.getOrDefault(false)
    }

    fun unlock(pin: String): Boolean {
        if (!verify(pin)) return false
        prefs.edit().putLong(KEY_UNLOCKED_AT, System.currentTimeMillis()).apply()
        return true
    }

    fun isUnlocked(nowMs: Long = System.currentTimeMillis()): Boolean {
        val unlockedAt = prefs.getLong(KEY_UNLOCKED_AT, 0L)
        if (unlockedAt <= 0L) return false
        val elapsed = nowMs - unlockedAt
        return elapsed in 0..SESSION_MS
    }

    fun lock() {
        prefs.edit().remove(KEY_UNLOCKED_AT).apply()
    }

    /** Cambio PIN: richiede quello attuale, non tocca i file ne' l'hash gia' calcolato. */
    fun change(currentPin: String, newPin: String): Boolean {
        if (!verify(currentPin)) return false
        return configure(newPin)
    }

    /**
     * Reimpostazione senza il PIN attuale (non c'e' un server che possa verificare
     * l'identita': fingere il contrario sarebbe sicurezza teatrale). Cancella solo la
     * verifica del PIN; le registrazioni vivono nel vault e non vengono toccate.
     */
    fun reset(newPin: String): Boolean {
        prefs.edit().remove(KEY_SALT).remove(KEY_VERIFIER).remove(KEY_UNLOCKED_AT).apply()
        return configure(newPin)
    }

    private fun hmac(data: ByteArray): ByteArray {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = (keyStore.getKey(KEY_ALIAS, null) as? SecretKey) ?: createKey()
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        return mac.doFinal(data)
    }

    private fun createKey(): SecretKey {
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_HMAC_SHA256,
            "AndroidKeyStore",
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
            )
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build(),
        )
        return generator.generateKey()
    }
}
