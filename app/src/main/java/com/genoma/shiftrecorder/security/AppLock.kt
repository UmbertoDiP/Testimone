package com.genoma.shiftrecorder.security

import android.content.Context
import android.content.SharedPreferences

/**
 * Motore puro a stati finiti per il blocco dell'app e la policy FLAG_SECURE.
 * Non crea un secondo PIN e non modifica il codice di recupero ne' i backup:
 * riutilizza esclusivamente la configurazione PIN esistente del turno.
 */
object AppLock {

    const val DEFAULT_TIMEOUT_MS: Long = 5L * 60L * 1000L

    private const val PREFS_NAME = "shift_app_lock_prefs"
    private const val KEY_FLAG_SECURE_ADMIN_DISABLED = "flag_secure_admin_disabled"

    enum class AuthMethod {
        NONE,
        BIOMETRIC_OR_CREDENTIAL,
        PIN_ONLY,
    }

    data class Decision(
        val lockRequired: Boolean,
        val authMethod: AuthMethod,
        val fallbackPinAvailable: Boolean,
    )

    data class State(
        val isLocked: Boolean,
        val biometricAvailable: Boolean,
        val pinConfigured: Boolean,
        val lastBackgroundAtMs: Long?,
        val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        val flagSecureEnabled: Boolean = true,
    ) {
        val activeAuthMethod: AuthMethod
            get() = when {
                !isLocked -> AuthMethod.NONE
                biometricAvailable -> AuthMethod.BIOMETRIC_OR_CREDENTIAL
                else -> AuthMethod.PIN_ONLY
            }
    }

    /**
     * Valuta se il blocco e' necessario dato il tempo trascorso in background (`elapsedMs`),
     * la soglia configurata (`timeoutMs`, default 5 minuti) e la disponibilita' biometrica.
     *
     * Regola:
     * - Se `elapsedMs` e' nullo (es. prima apertura) o `< 0`, o `>= timeoutMs`, il lock e' richiesto.
     * - Se l'app e' rimasta in foreground o e' tornata entro `timeoutMs` (`0 <= elapsedMs < timeoutMs`),
     *   nessun nuovo lock viene imposto.
     */
    fun required(
        elapsedMs: Long?,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        biometricAvailable: Boolean,
    ): Decision {
        val effectiveTimeout = timeoutMs.coerceAtLeast(0L)
        val shouldLock = elapsedMs == null || elapsedMs < 0L || elapsedMs >= effectiveTimeout
        val method = when {
            !shouldLock -> AuthMethod.NONE
            biometricAvailable -> AuthMethod.BIOMETRIC_OR_CREDENTIAL
            else -> AuthMethod.PIN_ONLY
        }
        return Decision(
            lockRequired = shouldLock,
            authMethod = method,
            fallbackPinAvailable = true,
        )
    }

    /**
     * Transizione pura all'ingresso in background (`ON_STOP` / `ON_PAUSE`).
     */
    fun onBackground(state: State, nowMs: Long): State {
        val stamp = state.lastBackgroundAtMs ?: nowMs
        return state.copy(lastBackgroundAtMs = stamp)
    }

    /**
     * Transizione pura al ritorno in foreground (`ON_START` / `ON_RESUME`).
     * Se era gia' bloccato resta bloccato; altrimenti applica `required(...)`.
     */
    fun onForeground(state: State, nowMs: Long): State {
        if (!state.pinConfigured) {
            return state.copy(isLocked = false, lastBackgroundAtMs = null)
        }
        if (state.isLocked) {
            return state.copy(lastBackgroundAtMs = null)
        }
        val bgAt = state.lastBackgroundAtMs ?: return state
        val elapsed = (nowMs - bgAt).coerceAtLeast(0L)
        val decision = required(
            elapsedMs = elapsed,
            timeoutMs = state.timeoutMs,
            biometricAvailable = state.biometricAvailable,
        )
        return state.copy(
            isLocked = decision.lockRequired,
            lastBackgroundAtMs = null,
        )
    }

    /**
     * Sblocca lo stato dopo autenticazione biometrica o verifica del PIN esistente.
     */
    fun onAuthenticated(state: State): State =
        state.copy(isLocked = false, lastBackgroundAtMs = null)

    /**
     * Blocca manualmente lo stato.
     */
    fun onManualLock(state: State): State =
        if (state.pinConfigured) state.copy(isLocked = true, lastBackgroundAtMs = null) else state

    /**
     * Calcola il valore effettivo di `FLAG_SECURE`.
     * Di default e' SEMPRE attivo (`true`). Puo' essere disattivato (`false`) SOLO se `isAdmin == true`
     * e l'amministratore ha esplicitamente abilitato l'override dev.
     */
    fun resolveFlagSecure(isAdmin: Boolean, adminOverrideDisable: Boolean): Boolean {
        if (!isAdmin) return true
        return !adminOverrideDisable
    }

    fun isFlagSecureEnabled(context: Context, isAdmin: Boolean): Boolean {
        if (!isAdmin) return true
        val disabled = prefs(context).getBoolean(KEY_FLAG_SECURE_ADMIN_DISABLED, false)
        return resolveFlagSecure(isAdmin = true, adminOverrideDisable = disabled)
    }

    fun setAdminFlagSecureDisabled(context: Context, isAdmin: Boolean, disabled: Boolean): Boolean {
        if (!isAdmin) return true
        prefs(context).edit().putBoolean(KEY_FLAG_SECURE_ADMIN_DISABLED, disabled).apply()
        return resolveFlagSecure(isAdmin = true, adminOverrideDisable = disabled)
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
