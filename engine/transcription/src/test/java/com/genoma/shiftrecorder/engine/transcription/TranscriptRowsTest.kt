package com.genoma.shiftrecorder.engine.transcription

import com.genoma.shiftrecorder.data.vault.TranscriptEngineName
import com.genoma.shiftrecorder.data.vault.TranscriptReason
import com.genoma.shiftrecorder.data.vault.TranscriptStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Il passaggio da esito del motore a riga del vault: qui non si inventa niente. */
class TranscriptRowsTest {

    private val goodVerdict = TranscriptQuality.evaluate(
        text = "buongiorno questa e una prova di trascrizione",
        durationMs = 20_000,
        peak = 1_000,
        meanConfidence = 0.8,
    )

    @Test
    fun unTestoAccettatoDiventaUnaRigaOk() {
        val row = TranscriptRows.fromSuccess(
            recordingId = 42,
            engine = TranscriptEngineName.VOSK,
            modelVersion = "vosk-model-small-it-0.22",
            text = "  buongiorno questa e una prova di trascrizione  ",
            meanConfidence = 0.81,
            durationMs = 20_000,
            verdict = goodVerdict,
            nowMs = 1_700_000_000_000,
        )
        assertEquals(42L, row.recordingId)
        assertEquals(TranscriptStatus.OK, row.status)
        assertEquals(TranscriptReason.OK, row.reason)
        assertEquals("buongiorno questa e una prova di trascrizione", row.text)
        assertEquals(0.81, row.meanConfidence, 0.0001)
        assertTrue(row.isReady)
    }

    @Test
    fun unTestoVuotoNonDiventaUnaTrascrizionePronta() {
        val row = TranscriptRows.fromSuccess(
            recordingId = 43,
            engine = TranscriptEngineName.MLKIT,
            modelVersion = "mlkit",
            text = "   ",
            meanConfidence = CONFIDENCE_UNKNOWN,
            durationMs = 20_000,
            verdict = goodVerdict,
        )
        assertEquals(TranscriptStatus.VUOTA, row.status)
        assertEquals(TranscriptReason.EMPTY_TEXT, row.reason)
        assertEquals("", row.text)
    }

    @Test
    fun unTestoScartatoDallaSogliaRestaConIlMotivo() {
        val verdict = TranscriptQuality.evaluate("pronto", 20_000, peak = 1_000)
        val row = TranscriptRows.fromSuccess(
            recordingId = 44,
            engine = TranscriptEngineName.MLKIT,
            modelVersion = "mlkit",
            text = "pronto",
            meanConfidence = CONFIDENCE_UNKNOWN,
            durationMs = 20_000,
            verdict = verdict,
        )
        assertEquals(TranscriptStatus.SCARTATA, row.status)
        assertEquals(TranscriptReason.TEXT_TOO_THIN, row.reason)
        assertTrue(row.text.isNotEmpty())
    }

    @Test
    fun unMotoreFallitoScriveUnaRigaDiErroreSenzaTesto() {
        val row = TranscriptRows.fromFailure(
            recordingId = 45,
            engine = TranscriptEngineName.VOSK,
            modelVersion = "vosk-model-small-it-0.22",
            reason = TranscriptReason.ENGINE_FAILED,
            durationMs = 5_000,
        )
        assertEquals(TranscriptStatus.ERRORE, row.status)
        assertEquals(TranscriptReason.ENGINE_FAILED, row.reason)
        assertEquals("", row.text)
        assertEquals(CONFIDENCE_UNKNOWN, row.meanConfidence, 0.0001)
    }

    @Test
    fun unAudioTroppoCortoSiScartaSenzaChiamareIlMotore() {
        val row = TranscriptRows.fromSkip(
            recordingId = 46,
            reason = TranscriptReason.TOO_SHORT_AUDIO,
            durationMs = 1_200,
        )
        assertEquals(TranscriptStatus.SCARTATA, row.status)
        assertEquals(TranscriptReason.TOO_SHORT_AUDIO, row.reason)
        assertEquals(1_200L, row.durationMs)
    }

    @Test
    fun gliSpaziDoppiVengonoCompattati() {
        val row = TranscriptRows.fromSuccess(
            recordingId = 47,
            engine = TranscriptEngineName.MLKIT,
            modelVersion = "mlkit",
            text = "buongiorno   questa\ne   una prova",
            meanConfidence = CONFIDENCE_UNKNOWN,
            durationMs = 20_000,
            verdict = goodVerdict,
        )
        assertEquals("buongiorno questa e una prova", row.text)
    }

    @Test
    fun unaDurataNegativaNonFinisceNelDatabase() {
        val row = TranscriptRows.fromFailure(
            recordingId = 48,
            engine = "X",
            modelVersion = "x",
            reason = TranscriptReason.ENGINE_FAILED,
            durationMs = -5L,
        )
        assertEquals(0L, row.durationMs)
    }
}
