package com.genoma.shiftrecorder.service.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La modalita' e' una decisione pura: si presidia in JVM, senza telefono.
 * Il test vive nel modulo app perche' la verifica reale esegue `:app:testDebugUnitTest`.
 */
class ShiftModePolicyTest {

    // ------------------------------------------------------------- PERSISTENZA

    @Test
    fun chiaveAssenteOVuotaValeATurno() {
        // Un telefono nuovo non deve registrare da solo: il default e' "a turno".
        assertEquals(ShiftMode.SHIFT, ShiftMode.fromKey(null))
        assertEquals(ShiftMode.SHIFT, ShiftMode.fromKey(""))
        assertEquals(ShiftMode.SHIFT, ShiftMode.fromKey("   "))
    }

    @Test
    fun unaChiaveSconosciutaNonAccendeIlSempreAttivo() {
        // Fail-closed: un valore scritto da una versione futura non deve avviare nulla.
        assertEquals(ShiftMode.SHIFT, ShiftMode.fromKey("ALWAYS_OFF"))
        assertEquals(ShiftMode.SHIFT, ShiftMode.fromKey("1"))
    }

    @Test
    fun laChiaveDelSempreAttivoSiLeggeAncheInMinuscolo() {
        assertEquals(ShiftMode.ALWAYS_ON, ShiftMode.fromKey("ALWAYS_ON"))
        assertEquals(ShiftMode.ALWAYS_ON, ShiftMode.fromKey("always_on"))
        assertEquals(ShiftMode.ALWAYS_ON, ShiftMode.ALWAYS_ON.key.let(ShiftMode::fromKey))
        assertEquals(ShiftMode.SHIFT, ShiftMode.SHIFT.key.let(ShiftMode::fromKey))
    }

    // --------------------------------------------------------------- TURNO

    @Test
    fun sempreAttivoNonRichiedeUnTurnoAvviatoAMano() {
        assertFalse(ShiftModePolicy.requiresManualTurn(ShiftMode.ALWAYS_ON))
    }

    @Test
    fun aTurnoIlTurnoSiAvviaSoloAMano() {
        assertTrue(ShiftModePolicy.requiresManualTurn(ShiftMode.SHIFT))
    }

    // ------------------------------------------------------------------ BOOT

    @Test
    fun alBootIlSempreAttivoRiparteDaSolo() {
        assertTrue(ShiftModePolicy.bootStartsService(ShiftMode.ALWAYS_ON, paused = false, turnWasRunning = false))
    }

    @Test
    fun laPausaVinceSullaModalitaAncheAlBoot() {
        assertFalse(ShiftModePolicy.bootStartsService(ShiftMode.ALWAYS_ON, paused = true, turnWasRunning = true))
        assertFalse(ShiftModePolicy.bootStartsService(ShiftMode.SHIFT, paused = true, turnWasRunning = true))
    }

    @Test
    fun aTurnoAlBootRiparteSoloSeEraInCorso() {
        assertTrue(ShiftModePolicy.bootStartsService(ShiftMode.SHIFT, paused = false, turnWasRunning = true))
        assertFalse(ShiftModePolicy.bootStartsService(ShiftMode.SHIFT, paused = false, turnWasRunning = false))
    }

    // ------------------------------------------------------------------- PIN

    @Test
    fun conIlPinSpentoNullaBloccaIlTurno() {
        // Il PIN e' opzionale: spento non e' un cancello, in entrambe le modalita'.
        assertTrue(ShiftModePolicy.pinAllowsStart(pinActive = false, unlocked = false))
        assertTrue(ShiftModePolicy.pinAllowsStart(pinActive = false, unlocked = true))
    }

    @Test
    fun conIlPinAccesoServeLoSblocco() {
        assertFalse(ShiftModePolicy.pinAllowsStart(pinActive = true, unlocked = false))
        assertTrue(ShiftModePolicy.pinAllowsStart(pinActive = true, unlocked = true))
    }

    // -------------------------------------------------------------- SERVIZIO

    @Test
    fun ilServizioRestaAccesoSoloInSempreAttivoFuoriPausa() {
        assertTrue(ShiftModePolicy.serviceShouldRun(ShiftMode.ALWAYS_ON, paused = false))
        assertFalse(ShiftModePolicy.serviceShouldRun(ShiftMode.ALWAYS_ON, paused = true))
        assertFalse(ShiftModePolicy.serviceShouldRun(ShiftMode.SHIFT, paused = false))
    }
}
