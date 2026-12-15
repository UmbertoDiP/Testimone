package com.genoma.shiftrecorder.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Il prompt e' l'unica cosa che decide la qualita' del riassunto: qui si verificano le regole
 * che impediscono i difetti visti davvero (prosa, premesse, invenzioni) e il tetto di input.
 */
class SummaryPromptTest {

    private val transcript = "Devo chiamare il cantiere entro lunedi alle 9 e confermare il preventivo."
    private val prompt = SummaryPrompt.build(transcript)

    @Test
    fun ilTestoDaRiassumereEntraNelPrompt() {
        assertTrue(prompt.contains(transcript))
    }

    @Test
    fun leIstruzioniVincolanoIlFormatoEIlTetto() {
        assertTrue(prompt.contains("Massimo ${SummaryPrompt.MAX_POINTS} punti"))
        assertTrue(prompt.contains("NON inventarla"))
        assertTrue(prompt.contains("niente premesse"))
        assertTrue(prompt.contains("uno per riga"))
        assertTrue(prompt.contains("- primo punto"))
    }

    @Test
    fun ilTettoDellInputTagliaSulConfineDiParola() {
        val long = (1..5_000).joinToString(" ") { "parola$it" }
        val clipped = SummaryPrompt.build(long)
        assertTrue(clipped.length < long.length)
        val lastToken = clipped.substringAfterLast(' ')
        assertFalse("nessuna parola mozzata", lastToken.isEmpty())
        assertTrue(clipped.contains("TESTO DA RIASSUMERE:"))
    }

    @Test
    fun unTestoVuotoRestaIstruzioniSenzaTesto() {
        val empty = SummaryPrompt.build("   ")
        assertTrue(empty.contains("Istruzioni:"))
        assertFalse(empty.contains("   \n"))
    }

    @Test
    fun ilTettoDichiaratoCoincideConIlNumeroDiPunti() {
        assertEquals(9, SummaryPrompt.MAX_POINTS)
    }
}
