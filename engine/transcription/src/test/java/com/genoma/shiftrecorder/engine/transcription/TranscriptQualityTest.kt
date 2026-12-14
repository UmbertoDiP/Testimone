package com.genoma.shiftrecorder.engine.transcription

import com.genoma.shiftrecorder.data.vault.TranscriptReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Gli stessi casi del gate misurato nel rapporto ASR (2026-12-14, `gate.py`): 13 trascritti
 * reali accettati, 6 casi limite scartati con il motivo giusto. Le soglie sono vincolanti:
 * se cambiano, questo test cade e nessuno le cambia per sbaglio.
 */
class TranscriptQualityTest {

    private val normalText = "buongiorno questa e una prova di trascrizione"

    @Test
    fun unTrascrittoRealePassa() {
        val verdict = TranscriptQuality.evaluate(normalText, 20_860, peak = 1_000, meanConfidence = 0.82)
        assertTrue(verdict.accepted)
        assertEquals(TranscriptReason.OK, verdict.reason)
        assertEquals(7, verdict.words)
    }

    @Test
    fun ilDialogoOltreTrentaSecondiPassa() {
        val text = "pronto buonasera parlo con il signor bianchi la chiamo per la pratica " +
            "numero ottocentoventitre e confermo la consegna entro venerdi"
        val verdict = TranscriptQuality.evaluate(text, 33_790, peak = 2_500, meanConfidence = 0.79)
        assertTrue(verdict.accepted)
    }

    @Test
    fun testoVuotoNonPassa() {
        val verdict = TranscriptQuality.evaluate("", 10_000, peak = 1_000)
        assertFalse(verdict.accepted)
        assertEquals(TranscriptReason.TEXT_TOO_THIN, verdict.reason)
        assertEquals(0, verdict.words)
    }

    @Test
    fun unaParolaSolaNonPassa() {
        val verdict = TranscriptQuality.evaluate("pronto", 10_000, peak = 1_000)
        assertFalse(verdict.accepted)
        assertEquals(TranscriptReason.TEXT_TOO_THIN, verdict.reason)
    }

    @Test
    fun lAudioTroppoCortoNonPassa() {
        val verdict = TranscriptQuality.evaluate("ok", 1_500, peak = 1_000)
        assertFalse(verdict.accepted)
        assertEquals(TranscriptReason.TOO_SHORT_AUDIO, verdict.reason)
    }

    @Test
    fun treSecondiEsattiBastano() {
        val verdict = TranscriptQuality.evaluate(normalText, 3_000, peak = 1_000)
        assertTrue(verdict.accepted)
    }

    @Test
    fun ilPiccoAZeroEUnFileMuto() {
        val verdict = TranscriptQuality.evaluate(normalText, 10_000, peak = 0)
        assertFalse(verdict.accepted)
        assertEquals(TranscriptReason.SILENT, verdict.reason)
    }

    @Test
    fun ilPiccoSullaSogliaESilenzio() {
        assertFalse(TranscriptQuality.evaluate(normalText, 10_000, peak = 8).accepted)
        assertTrue(TranscriptQuality.evaluate(normalText, 10_000, peak = 9).accepted)
    }

    @Test
    fun unPiccoNonMisuratoNonScartaMaNonPrometteNulla() {
        val verdict = TranscriptQuality.evaluate(normalText, 10_000, peak = null)
        assertTrue(verdict.accepted)
    }

    @Test
    fun laConfidenzaBassaScarta() {
        val verdict = TranscriptQuality.evaluate(normalText, 10_000, peak = 1_000, meanConfidence = 0.30)
        assertFalse(verdict.accepted)
        assertEquals(TranscriptReason.LOW_CONFIDENCE, verdict.reason)
    }

    @Test
    fun laConfidenzaNonMisurataNonScarta() {
        assertTrue(TranscriptQuality.evaluate(normalText, 10_000, peak = 1_000, meanConfidence = -1.0).accepted)
        assertTrue(TranscriptQuality.evaluate(normalText, 10_000, peak = 1_000, meanConfidence = null).accepted)
    }

    @Test
    fun laConfidenzaSullaSogliaPassa() {
        assertTrue(TranscriptQuality.evaluate(normalText, 10_000, peak = 1_000, meanConfidence = 0.55).accepted)
        assertFalse(TranscriptQuality.evaluate(normalText, 10_000, peak = 1_000, meanConfidence = 0.549).accepted)
    }

    @Test
    fun undiciCaratteriNonBastanoDodiciSi() {
        // "ciao a tutti" = 12 caratteri con gli spazi: il confine e' dichiarato qui.
        assertFalse(TranscriptQuality.evaluate("ciao a tut", 10_000, peak = 1_000).accepted)
        assertTrue(TranscriptQuality.evaluate("ciao a tutti", 10_000, peak = 1_000).accepted)
    }

    @Test
    fun laPunteggiaturaNonAllungaIlTesto() {
        val conPunteggiatura = TranscriptQuality.evaluate("Pronto, buonasera!", 10_000, peak = 1_000)
        val senza = TranscriptQuality.evaluate("pronto buonasera", 10_000, peak = 1_000)
        assertEquals(senza.characters, conPunteggiatura.characters)
        assertEquals(senza.words, conPunteggiatura.words)
        assertEquals(2, senza.words)
    }

    @Test
    fun gliAccentiNonCambianoIlConteggio() {
        assertEquals("perche e cosi", TranscriptQuality.normalize("Perché è così"))
    }

    @Test
    fun gliSpaziDoppiNonContanoComeParole() {
        val verdict = TranscriptQuality.evaluate("buongiorno     questa   e   una prova", 10_000, peak = 1_000)
        assertEquals(5, verdict.words)
        assertTrue(verdict.accepted)
    }

    @Test
    fun leCifreRestanoParole() {
        val verdict = TranscriptQuality.evaluate("pratica numero 823 del 15 dicembre", 10_000, peak = 1_000)
        assertEquals(6, verdict.words)
        assertTrue(verdict.accepted)
    }
}
