package com.genoma.shiftrecorder.service.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Chiamata in entrata con il motore gia' occupato.
 *
 * Difetto misurato il 2026-12-10 18:00: una chiamata in entrata di 140 secondi non e' stata
 * registrata mentre una registrazione ambientale teneva il microfono. Il ramo che metteva in
 * pausa l'ambient era protetto da `pinGate.isActive()`, cioe' girava solo con il PIN acceso;
 * con il PIN spento (default di prodotto) la chiamata veniva scartata senza una riga di log.
 *
 * Questi test falliscono se qualcuno rimette il PIN davanti alla pausa dell'ambient, o se la
 * chiamata persa torna a essere silenziosa.
 */
class IncomingCallDecisionTest {

    @Test
    fun motoreLiberoRegistra() {
        assertEquals(
            IncomingCallDecision.Capture,
            IncomingCallPolicy.decide(
                canStart = true,
                ambientPausable = false,
                pinBlocked = false,
                liveRunning = false,
            ),
        )
    }

    @Test
    fun ambientInCorsoMetteInPausaAncheConPinSpento() {
        // Il caso del 2026-12-10: PIN spento, ambient acceso. Prima non succedeva nulla.
        assertEquals(
            IncomingCallDecision.PauseAmbientThenCapture,
            IncomingCallPolicy.decide(
                canStart = false,
                ambientPausable = true,
                pinBlocked = false,
                liveRunning = false,
            ),
        )
    }

    @Test
    fun ambientInCorsoMetteInPausaAncheConPinBloccato() {
        assertEquals(
            IncomingCallDecision.PauseAmbientThenCapture,
            IncomingCallPolicy.decide(
                canStart = false,
                ambientPausable = true,
                pinBlocked = true,
                liveRunning = false,
            ),
        )
    }

    @Test
    fun sessioneLiberaInCorsoNonSiInterrompeMaSiDichiara() {
        val decision = IncomingCallPolicy.decide(
            canStart = false,
            ambientPausable = false,
            pinBlocked = false,
            liveRunning = true,
        )
        assertTrue("atteso Skip, trovato $decision", decision is IncomingCallDecision.Skip)
        assertEquals("sessione libera in corso", (decision as IncomingCallDecision.Skip).reason)
    }

    @Test
    fun pinRichiestoSiDichiara() {
        val decision = IncomingCallPolicy.decide(
            canStart = false,
            ambientPausable = false,
            pinBlocked = true,
            liveRunning = false,
        )
        assertEquals("PIN richiesto", (decision as IncomingCallDecision.Skip).reason)
    }

    @Test
    fun motoreOccupatoSenzaAltraSpiegazioneSiDichiara() {
        val decision = IncomingCallPolicy.decide(
            canStart = false,
            ambientPausable = false,
            pinBlocked = false,
            liveRunning = false,
        )
        assertEquals("motore occupato", (decision as IncomingCallDecision.Skip).reason)
    }

    @Test
    fun ogniChiamataPersaHaUnMotivoScritto() {
        // Nessun ramo "Skip" puo' esistere senza motivo: una chiamata persa non e' mai muta.
        val reasons = listOf(
            IncomingCallPolicy.decide(canStart = false, ambientPausable = false, pinBlocked = true, liveRunning = false),
            IncomingCallPolicy.decide(canStart = false, ambientPausable = false, pinBlocked = false, liveRunning = true),
            IncomingCallPolicy.decide(canStart = false, ambientPausable = false, pinBlocked = false, liveRunning = false),
        ).map { (it as IncomingCallDecision.Skip).reason }
        reasons.forEach { assertTrue("motivo vuoto", it.isNotBlank()) }
    }

    @Test
    fun ilCoordinatorePassaDallaPolicyPerLaChiamataOccupata() {
        val text = coordinatorSource().readText()
        val start = text.indexOf("private fun onSimPhase")
        assertTrue("onSimPhase non trovato", start >= 0)
        val next = text.indexOf("private fun handleBusyIncoming", start)
        val body = if (next > start) text.substring(start, next) else text.substring(start)

        assertTrue(
            "il ramo della chiamata in entrata deve passare dalla policy pura:\n$body",
            body.contains("handleBusyIncoming("),
        )
        assertFalse(
            "la pausa dell'ambient non deve piu' dipendere dal PIN acceso:\n$body",
            body.contains("pinGate.isActive()"),
        )
        assertTrue(
            "una chiamata non registrata deve dichiarare il motivo in interfaccia:\n$body",
            text.contains("private fun noteSkip") && text.contains("lastEvent = \"Chiamata non registrata"),
        )
    }

    @Test
    fun fermareLaRegistrazioneSpegneLaMemoriaDellAmbient() {
        // Altrimenti il ripristino (aggiornamento, riavvio) riaccende l'ambient da solo e il
        // motore resta occupato: e' la catena che ha fatto perdere la chiamata del 2026-12-10.
        val text = serviceSource().readText()
        val start = text.indexOf("ACTION_STOP_RECORDING ->")
        assertTrue("ramo ACTION_STOP_RECORDING non trovato", start >= 0)
        val next = text.indexOf("ACTION_LIVE_START", start)
        val body = if (next > start) text.substring(start, next) else text.substring(start)
        assertTrue(
            "ACTION_STOP_RECORDING deve azzerare la memoria dell'ambient:\n$body",
            body.contains("forgetAmbient(this)"),
        )
        // Anche la pausa di "sempre attivo" spegne la cattura: la memoria deve seguire.
        val pause = text.indexOf("ACTION_ALWAYS_PAUSE ->")
        assertTrue("ramo ACTION_ALWAYS_PAUSE non trovato", pause >= 0)
        val pauseEnd = text.indexOf("ACTION_STOP ->", pause)
        val pauseBody = if (pauseEnd > pause) text.substring(pause, pauseEnd) else text.substring(pause)
        assertTrue(
            "la pausa di 'sempre attivo' deve azzerare la memoria dell'ambient:\n$pauseBody",
            pauseBody.contains("forgetAmbient(this)"),
        )
    }

    private fun fileAmong(vararg candidates: String): File {
        val files = candidates.map { File(it) }
        return files.firstOrNull { it.exists() } ?: files.first()
    }

    /** Il modulo `service` viene testato con working dir = radice del modulo. */
    private fun coordinatorSource(): File = fileAmong(
        "src/main/java/com/genoma/shiftrecorder/service/shift/RecordingCoordinator.kt",
        "service/shift/src/main/java/com/genoma/shiftrecorder/service/shift/RecordingCoordinator.kt",
        "../service/shift/src/main/java/com/genoma/shiftrecorder/service/shift/RecordingCoordinator.kt",
    )

    private fun serviceSource(): File = fileAmong(
        "src/main/java/com/genoma/shiftrecorder/service/shift/ShiftForegroundService.kt",
        "service/shift/src/main/java/com/genoma/shiftrecorder/service/shift/ShiftForegroundService.kt",
        "../service/shift/src/main/java/com/genoma/shiftrecorder/service/shift/ShiftForegroundService.kt",
    )
}