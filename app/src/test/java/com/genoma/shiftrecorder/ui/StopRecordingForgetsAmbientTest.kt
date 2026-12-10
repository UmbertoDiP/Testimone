package com.genoma.shiftrecorder.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Il pulsante "Ferma registrazione" dell'app chiama il coordinatore direttamente, senza passare
 * dal servizio. Il 2026-12-10 lo stop lasciava accesa la memoria dell'ambient: al primo ripristino
 * (aggiornamento o riavvio) la registrazione ambientale ripartiva da sola, teneva occupato il
 * microfono e due chiamate in entrata non sono state registrate.
 *
 * Questo test fallisce se qualcuno rimette lo stop diretto senza spegnere quella memoria.
 */
class StopRecordingForgetsAmbientTest {

    @Test
    fun loStopDalPulsanteSpegneLaMemoriaDellAmbient() {
        val source = viewModelSource()
        assertTrue("ShiftViewModel non trovato: ${source.absolutePath}", source.exists())
        val text = source.readText()
        val start = text.indexOf("fun stopRecording()")
        assertTrue("stopRecording non trovato", start >= 0)
        val next = text.indexOf("\n    fun ", start + 10)
        val body = if (next > start) text.substring(start, next) else text.substring(start, start + 400)

        assertTrue(
            "lo stop dal pulsante deve spegnere la memoria dell'ambient:\n$body",
            body.contains("ShiftForegroundService.forgetAmbient("),
        )
    }

    private fun viewModelSource(): File {
        val candidates = listOf(
            File("src/main/java/com/genoma/shiftrecorder/ui/ShiftViewModel.kt"),
            File("app/src/main/java/com/genoma/shiftrecorder/ui/ShiftViewModel.kt"),
            File("../app/src/main/java/com/genoma/shiftrecorder/ui/ShiftViewModel.kt"),
        )
        return candidates.firstOrNull { it.exists() } ?: candidates.first()
    }
}