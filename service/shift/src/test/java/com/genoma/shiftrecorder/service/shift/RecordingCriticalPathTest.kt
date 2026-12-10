package com.genoma.shiftrecorder.service.shift

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Percorso critico della chiamata in arrivo.
 *
 * Misurato il 2026-12-10 23:02: con una registrazione ambientale in corso, la chiusura del segmento
 * (stop + cifratura 19,5 MB + hash + insert) teneva il lock di sessione per ~40 secondi. La cattura
 * della chiamata partiva a chiamata finita e la Regola 191 la rifiutava ("begin(SIM) bloccato").
 *
 * Questi test bloccano la regressione: la pausa dell'ambient deve solo fermare il motore, e la
 * scrittura lenta deve stare fuori. Sono guardie sul sorgente perche' il difetto e' di ordine delle
 * operazioni, non di calcolo.
 */
class RecordingCriticalPathTest {

    @Test
    fun laPausaDellAmbientNonPersisteDentroIlLock() {
        val text = coordinatorSource().readText()
        val body = functionBody(text, "private suspend fun pauseAmbientForCapture")
        assertTrue(
            "la pausa dell'ambient deve chiudere la sessione:\n$body",
            body.contains("finishChunk("),
        )
        assertFalse(
            "la pausa dell'ambient non deve scrivere il vault nel percorso critico:\n$body",
            body.contains("vault.insert"),
        )
        val chunk = functionBody(text, "private suspend fun finishChunk")
        assertTrue(
            "finishChunk deve fermare il motore senza cifrare (finalize rimandato):\n$chunk",
            chunk.contains("stopSession(finalize = false)"),
        )
        assertTrue(
            "finishChunk deve scrivere in background, mai dentro il lock:\n$chunk",
            chunk.contains("scope.launch { persist("),
        )
        assertFalse("finishChunk non deve fare insert diretto:\n$chunk", chunk.contains("vault.insert"))
    }

    @Test
    fun loStopDellaSessioneNonScriveIlVault() {
        val text = coordinatorSource().readText()
        val body = functionBody(text, "private suspend fun stopSession")
        assertFalse(
            "stopSession deve solo fermare il motore e fotografare la sessione:\n$body",
            body.contains("vault.insert"),
        )
        assertTrue(
            "stopSession deve poter rimandare la cifratura:\n$body",
            body.contains("engines.stop(finalize = finalize)"),
        )
        val persist = functionBody(text, "private suspend fun persist")
        assertTrue("la scrittura vive in persist", persist.contains("vault.insert"))
        assertTrue(
            "persist deve chiudere i segmenti rimandati prima di scriverli",
            persist.contains("engines.finalizeOutcome("),
        )
    }

    @Test
    fun laChiamataInArrivoCongelaLaDecisioneDiEntrata() {
        val text = coordinatorSource().readText()
        assertTrue(
            "begin deve accettare la decisione gia' presa all'OFFHOOK",
            text.contains("inboundConfirmed: Boolean = false"),
        )
        val body = functionBody(text, "private fun handleBusyIncoming")
        assertTrue(
            "la chiamata in ingresso confermata non deve essere ri-derivata:\n$body",
            body.contains("inboundConfirmed = kind == ActiveKind.SIM"),
        )
    }

    @Test
    fun ilMotoreSaFermarsiSenzaCifrare() {
        val candidates = listOf(
            File("engine/audio/src/main/java/com/genoma/shiftrecorder/engine/audio/StandaloneAccessibilityEngine.kt"),
            File("../engine/audio/src/main/java/com/genoma/shiftrecorder/engine/audio/StandaloneAccessibilityEngine.kt"),
            File("../../engine/audio/src/main/java/com/genoma/shiftrecorder/engine/audio/StandaloneAccessibilityEngine.kt"),
        )
        val engine = candidates.firstOrNull { it.exists() }
        assertTrue("StandaloneAccessibilityEngine non trovato", engine != null)
        val text = engine!!.readText()
        val stop = functionBody(text, "override suspend fun stopUnfinalized")
        assertFalse(
            "stopUnfinalized non deve cifrare: e' il pezzo lento che va rimandato",
            stop.contains("encryptInPlace"),
        )
        val finalize = functionBody(text, "override suspend fun finalize")
        assertTrue(
            "finalize deve chiudere il file con la cifratura at-rest",
            finalize.contains("encryptInPlace"),
        )
    }

    private fun functionBody(text: String, signature: String): String {
        val start = text.indexOf(signature)
        if (start < 0) return ""
        val next = text.indexOf("\n    private ", start + signature.length)
            .let { if (it < 0) text.indexOf("\n    override ", start + signature.length) else it }
            .let { if (it < 0) text.indexOf("\n}", start + signature.length) else it }
        return if (next > start) text.substring(start, next) else text.substring(start)
    }

    private fun coordinatorSource(): File {
        val candidates = listOf(
            File("src/main/java/com/genoma/shiftrecorder/service/shift/RecordingCoordinator.kt"),
            File("service/shift/src/main/java/com/genoma/shiftrecorder/service/shift/RecordingCoordinator.kt"),
            File("../service/shift/src/main/java/com/genoma/shiftrecorder/service/shift/RecordingCoordinator.kt"),
        )
        return candidates.firstOrNull { it.exists() } ?: candidates.first()
    }
}