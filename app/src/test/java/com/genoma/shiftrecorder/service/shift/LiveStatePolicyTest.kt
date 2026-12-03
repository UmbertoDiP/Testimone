package com.genoma.shiftrecorder.service.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Presidio R15: lo stato live non deve mai essere pubblicato prima che il motore risponda Started.
 * Il test vive nel modulo app perche' la verifica reale esegue `:app:testDebugUnitTest`.
 */
class LiveStatePolicyTest {

    @Test
    fun avvioInCorsoConGruppoAssegnatoNonPubblicaLoStatoLive() {
        // Nel vecchio difetto il gruppo veniva assegnato prima di Started: la UI mostrava
        // "Registrazione in corso" senza cattura. Ora la fase STARTING non e' mai attiva.
        val view = LiveStatePolicy.view(
            phase = LivePhase.STARTING,
            groupId = "group-1",
            startedAtMs = 1_000L,
            title = "Colloquio",
            parts = 3,
        )
        assertFalse("Lo stato live non puo' essere attivo prima di Started", view.active)
        assertNull(view.startedAtEpochMs)
        assertNull(view.title)
        assertEquals(0, view.parts)
    }

    @Test
    fun soloDopoStartedLoStatoLiveEDavveroAttivo() {
        val view = LiveStatePolicy.view(
            phase = LivePhase.RUNNING,
            groupId = "group-1",
            startedAtMs = 1_000L,
            title = "Colloquio",
            parts = 2,
        )
        assertTrue(view.active)
        assertEquals(1_000L, view.startedAtEpochMs)
        assertEquals("Colloquio", view.title)
        assertEquals(2, view.parts)
    }

    @Test
    fun avvioFallitoNonLasciaResidui() {
        // Dopo un avvio fallito la fase torna IDLE: nessun gruppo o timer resta appeso.
        val view = LiveStatePolicy.view(
            phase = LivePhase.IDLE,
            groupId = "group-1",
            startedAtMs = 1_000L,
            title = "Colloquio",
            parts = 3,
        )
        assertFalse(view.active)
        assertNull(view.startedAtEpochMs)
        assertNull(view.title)
        assertEquals(0, view.parts)
    }

    @Test
    fun faseRunningSenzaGruppoNonEAttiva() {
        // Fail-closed: senza una sessione reale agganciata non si mostra nulla.
        val view = LiveStatePolicy.view(
            phase = LivePhase.RUNNING,
            groupId = null,
            startedAtMs = 1_000L,
            title = "Colloquio",
            parts = 2,
        )
        assertFalse(view.active)
        assertNull(view.startedAtEpochMs)
        assertNull(view.title)
        assertEquals(0, view.parts)
    }
}
