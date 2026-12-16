package com.genoma.shiftrecorder.engine.transcription

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * I casi vengono dalle trascrizioni reali del 2026-12-16: quattro registrazioni su trentasei
 * contenevano un frammento ripetuto. Le negative sono lingua vera che non va toccata.
 */
class TranscriptLoopGuardTest {

    @Test
    fun ilFrammentoRipetutoRestaUnaVoltaSola() {
        val raw = "Siete le voce. Siete le voce. Siete le voce. Siete le voce. Allora."
        val guarded = TranscriptLoopGuard.collapse(raw)
        assertEquals("Siete le voce. Allora.", guarded.text)
        assertEquals(1, guarded.removedRuns)
        assertEquals(9, guarded.removedWords)
    }

    @Test
    fun laFraseLungaRipetutaVieneUnita() {
        val raw = "Poi, la stessa scoperta è stata scoperta. Poi, la stessa scoperta è stata " +
            "scoperta. Poi, la stessa scoperta è stata scoperta. Poi, la stessa scoperta è stata scoperta. e"
        val guarded = TranscriptLoopGuard.collapse(raw)
        assertEquals("Poi, la stessa scoperta è stata scoperta. e", guarded.text)
        assertEquals(21, guarded.removedWords)
    }

    @Test
    fun leInteriezioniRipetuteSpariscono() {
        val raw = "Questa è questa. è e e e e e e e e e YouTube Music non"
        val guarded = TranscriptLoopGuard.collapse(raw)
        assertEquals("Questa è questa. è e YouTube Music non", guarded.text)
        assertEquals(1, guarded.removedRuns)
    }

    @Test
    fun unNoNoNoLegittimoResta() {
        val raw = "No no no non volevo dire questo"
        assertEquals(raw, TranscriptLoopGuard.collapse(raw).text)
    }

    @Test
    fun dueRipetizioniNonSonoUnLoop() {
        val raw = "Siete le voce. Siete le voce. Allora."
        assertEquals(raw, TranscriptLoopGuard.collapse(raw).text)
    }

    @Test
    fun ilTestoNormaleNonVieneToccato() {
        val raw = "Domani alle nove ho la call con il cliente e poi passo in ufficio"
        val guarded = TranscriptLoopGuard.collapse(raw)
        assertEquals(raw, guarded.text)
        assertEquals(0, guarded.removedRuns)
        assertEquals(0, guarded.removedWords)
    }

    @Test
    fun ilTestoVuotoNonRompeNulla() {
        assertEquals("", TranscriptLoopGuard.collapse("").text)
        assertEquals("   ", TranscriptLoopGuard.collapse("   ").text)
    }

    @Test
    fun dueLoopDiversiNelloStessoTestoVengonoToltiEntrambi() {
        val raw = "La terra è una gieve, lo fa La terra è una gieve, lo fa La terra è una gieve, " +
            "lo fa e poi Siete le voce. Siete le voce. Siete le voce."
        val guarded = TranscriptLoopGuard.collapse(raw)
        assertEquals("La terra è una gieve, lo fa e poi Siete le voce.", guarded.text)
        assertEquals(2, guarded.removedRuns)
    }

    @Test
    fun laSogliaDellaParolaSingolaESei() {
        val five = "e e e e e poi"
        assertEquals(five, TranscriptLoopGuard.collapse(five).text)
        val six = "e e e e e e poi"
        assertEquals("e poi", TranscriptLoopGuard.collapse(six).text)
    }

    @Test
    fun unFrammentoLunghissimoNonVieneScambiatoPerLoop() {
        val phrase = (1..14).joinToString(" ") { "parola$it" }
        val raw = "$phrase $phrase"
        val guarded = TranscriptLoopGuard.collapse(raw)
        assertTrue(guarded.removedRuns <= 1)
    }
}
