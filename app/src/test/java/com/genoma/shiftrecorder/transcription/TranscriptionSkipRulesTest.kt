package com.genoma.shiftrecorder.transcription

import com.genoma.shiftrecorder.data.vault.TranscriptEngineName
import com.genoma.shiftrecorder.data.vault.TranscriptEntity
import com.genoma.shiftrecorder.data.vault.TranscriptReason
import com.genoma.shiftrecorder.data.vault.TranscriptStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** La macchina a stati del worker, provata senza WorkManager e senza telefono. */
class TranscriptionSkipRulesTest {

    private fun row(
        status: String = TranscriptStatus.OK,
        text: String = "buongiorno questa e una prova",
    ) = TranscriptEntity(
        id = 1,
        recordingId = 10,
        text = text,
        engine = TranscriptEngineName.VOSK,
        modelVersion = "vosk-model-small-it-0.22",
        meanConfidence = 0.8,
        durationMs = 20_000,
        createdAtEpochMs = 1L,
        status = status,
        reason = TranscriptReason.OK,
    )

    @Test
    fun unaRegistrazioneNuovaSiTrascrive() {
        assertEquals(
            TranscriptionSkipRules.Decision.Proceed,
            TranscriptionSkipRules.decide(null, 20_000, autoEnabled = true, forced = false),
        )
    }

    @Test
    fun sottoITreSecondiNonSiTrascrive() {
        val decision = TranscriptionSkipRules.decide(null, 2_999, autoEnabled = true, forced = false)
        assertEquals(TranscriptionSkipRules.Decision.Skip(TranscriptReason.TOO_SHORT_AUDIO), decision)
    }

    @Test
    fun treSecondiEsattiSiTrascrivono() {
        assertEquals(
            TranscriptionSkipRules.Decision.Proceed,
            TranscriptionSkipRules.decide(null, 3_000, autoEnabled = true, forced = false),
        )
    }

    @Test
    fun conIlConsensoSpentoNonParteNulla() {
        assertEquals(
            TranscriptionSkipRules.Decision.Skip(TranscriptionSkipRules.AUTO_OFF),
            TranscriptionSkipRules.decide(null, 20_000, autoEnabled = false, forced = false),
        )
    }

    @Test
    fun ilTapEsplicitoSuperaIlConsensoSpento() {
        assertEquals(
            TranscriptionSkipRules.Decision.Proceed,
            TranscriptionSkipRules.decide(null, 20_000, autoEnabled = false, forced = true),
        )
    }

    @Test
    fun unaTrascrizioneGiaProntaNonSiRifàDaSola() {
        assertEquals(
            TranscriptionSkipRules.Decision.Skip(TranscriptionSkipRules.ALREADY_DONE),
            TranscriptionSkipRules.decide(row(), 20_000, autoEnabled = true, forced = false),
        )
    }

    @Test
    fun ilTapEsplicitoRifàAncheUnaTrascrizionePronta() {
        assertEquals(
            TranscriptionSkipRules.Decision.Proceed,
            TranscriptionSkipRules.decide(row(), 20_000, autoEnabled = true, forced = true),
        )
    }

    @Test
    fun unErroreNonSiRitentaAllInfinito() {
        assertEquals(
            TranscriptionSkipRules.Decision.Skip(TranscriptionSkipRules.ALREADY_ATTEMPTED),
            TranscriptionSkipRules.decide(row(status = TranscriptStatus.ERRORE), 20_000, true, false),
        )
    }

    @Test
    fun unaTrascrizioneScartataNonSiRitentaDaSola() {
        assertEquals(
            TranscriptionSkipRules.Decision.Skip(TranscriptionSkipRules.ALREADY_ATTEMPTED),
            TranscriptionSkipRules.decide(row(status = TranscriptStatus.SCARTATA), 20_000, true, false),
        )
    }

    @Test
    fun unaRegistrazioneSenzaDurataMisurataNonSiTrascrive() {
        val decision = TranscriptionSkipRules.decide(null, 0L, autoEnabled = true, forced = false)
        assertTrue(decision is TranscriptionSkipRules.Decision.Skip)
    }

    @Test
    fun laSogliaEQuellaDelGate() {
        assertEquals(3_000L, TranscriptionSkipRules.MIN_DURATION_MS)
    }
}
