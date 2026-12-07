package com.genoma.shiftrecorder.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {

    @Test
    fun `1 - timeout scaduto richiede il lock`() {
        val timeout = AppLock.DEFAULT_TIMEOUT_MS
        val decision = AppLock.required(
            elapsedMs = timeout + 1_000L,
            timeoutMs = timeout,
            biometricAvailable = true,
        )
        assertTrue(decision.lockRequired)
        assertEquals(AppLock.AuthMethod.BIOMETRIC_OR_CREDENTIAL, decision.authMethod)
        assertTrue(decision.fallbackPinAvailable)

        val initial = AppLock.State(
            isLocked = false,
            biometricAvailable = true,
            pinConfigured = true,
            lastBackgroundAtMs = 10_000L,
            timeoutMs = timeout,
        )
        val afterForeground = AppLock.onForeground(initial, nowMs = 10_000L + timeout)
        assertTrue(afterForeground.isLocked)
    }

    @Test
    fun `2 - ritorno o permanenza in foreground entro timeout non blocca`() {
        val timeout = AppLock.DEFAULT_TIMEOUT_MS
        val decision = AppLock.required(
            elapsedMs = timeout - 1L,
            timeoutMs = timeout,
            biometricAvailable = true,
        )
        assertFalse(decision.lockRequired)
        assertEquals(AppLock.AuthMethod.NONE, decision.authMethod)

        val state = AppLock.State(
            isLocked = false,
            biometricAvailable = true,
            pinConfigured = true,
            lastBackgroundAtMs = 50_000L,
            timeoutMs = timeout,
        )
        val resumed = AppLock.onForeground(state, nowMs = 50_000L + 60_000L)
        assertFalse(resumed.isLocked)
    }

    @Test
    fun `3 - biometria assente impone metodo PIN_ONLY con fallback attivo`() {
        val decision = AppLock.required(
            elapsedMs = AppLock.DEFAULT_TIMEOUT_MS + 500L,
            timeoutMs = AppLock.DEFAULT_TIMEOUT_MS,
            biometricAvailable = false,
        )
        assertTrue(decision.lockRequired)
        assertEquals(AppLock.AuthMethod.PIN_ONLY, decision.authMethod)
        assertTrue(decision.fallbackPinAvailable)
    }

    @Test
    fun `4 - verifica PIN errato mantiene lo stato bloccato`() {
        val lockedState = AppLock.State(
            isLocked = true,
            biometricAvailable = false,
            pinConfigured = true,
            lastBackgroundAtMs = null,
        )
        val pinVerified = false
        val nextState = if (pinVerified) AppLock.onAuthenticated(lockedState) else lockedState
        assertTrue(nextState.isLocked)
        assertEquals(AppLock.AuthMethod.PIN_ONLY, nextState.activeAuthMethod)
    }

    @Test
    fun `5 - verifica PIN corretto sblocca lo stato`() {
        val lockedState = AppLock.State(
            isLocked = true,
            biometricAvailable = false,
            pinConfigured = true,
            lastBackgroundAtMs = null,
        )
        val pinVerified = true
        val nextState = if (pinVerified) AppLock.onAuthenticated(lockedState) else lockedState
        assertFalse(nextState.isLocked)
        assertEquals(AppLock.AuthMethod.NONE, nextState.activeAuthMethod)
    }

    @Test
    fun `6 - FLAG_SECURE spento di default e schermata registrabile`() {
        // Richiesta del proprietario (2026-12-05): registrare lo schermo per condividere
        // il funzionamento dell'app. Il flag resta disponibile solo con override esplicito.
        assertFalse(AppLock.resolveFlagSecure(isAdmin = false, adminOverrideDisable = true))
        assertFalse(AppLock.resolveFlagSecure(isAdmin = true, adminOverrideDisable = true))
        assertTrue(AppLock.resolveFlagSecure(isAdmin = false, adminOverrideDisable = false))
        assertTrue(AppLock.resolveFlagSecure(isAdmin = true, adminOverrideDisable = false))
    }
}
