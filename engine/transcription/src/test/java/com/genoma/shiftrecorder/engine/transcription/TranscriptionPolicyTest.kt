package com.genoma.shiftrecorder.engine.transcription

import com.genoma.shiftrecorder.data.vault.TranscriptEngineName
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La macchina a stati della scelta del motore, senza SDK proprietari: il motore e' finto
 * e risponde quello che serve. Dal 2026-12-16 il prodotto usa whisper da solo (Vosk rimosso),
 * quindi i casi che contano sono "whisper risponde", "whisper non c'e'", "whisper fallisce".
 */
class TranscriptionPolicyTest {

    private class FakeEngine(
        override val kind: String,
        override val modelVersion: String,
        private val available: Boolean,
        private val result: EngineResult,
        private val delayMs: Long = 0L,
        private val throwOnAvailable: Boolean = false,
    ) : TranscriptionEngine {
        var calls: Int = 0
            private set

        override suspend fun isAvailable(): Boolean {
            if (throwOnAvailable) throw IllegalStateException("status non leggibile")
            return available
        }

        override suspend fun transcribe(audioFile: File, onProgress: suspend (Float) -> Unit): EngineResult {
            calls++
            if (delayMs > 0L) delay(delayMs)
            return result
        }
    }

    private val file = File("audio.m4a")

    private fun whisper(
        available: Boolean = true,
        result: EngineResult = EngineResult.Success("testo whisper abbastanza lungo", meanConfidence = 0.8, peak = 900),
        delayMs: Long = 0L,
        throwOnAvailable: Boolean = false,
    ) = FakeEngine(TranscriptEngineName.WHISPER, "whisper-small-q5_1", available, result, delayMs, throwOnAvailable)

    @Test
    fun whisperDisponibileVince() = runBlocking {
        val engine = whisper()
        val outcome = TranscriptionPolicy.whisperOnly(engine).transcribe(file)
        val completed = outcome as TranscriptionPolicy.Outcome.Completed
        assertEquals(TranscriptEngineName.WHISPER, completed.engine)
        assertEquals(1, engine.calls)
    }

    @Test
    fun senzaModelloSiDichiaraNeedModel() = runBlocking {
        val outcome = TranscriptionPolicy.whisperOnly(whisper(available = false)).transcribe(file)
        assertTrue(outcome is TranscriptionPolicy.Outcome.NeedModel)
    }

    @Test
    fun unMotoreCheNonSaDireSeDisponibileNonBlocca() = runBlocking {
        val outcome = TranscriptionPolicy.whisperOnly(whisper(throwOnAvailable = true)).transcribe(file)
        val need = outcome as TranscriptionPolicy.Outcome.NeedModel
        assertEquals(false, need.triedPrimary)
    }

    @Test
    fun seWhisperFallisceNonCEunAltroMotore() = runBlocking {
        val engine = whisper(result = EngineResult.Failure(TranscriptionEngineFailure.ERROR, "modello corrotto"))
        val outcome = TranscriptionPolicy.whisperOnly(engine).transcribe(file)
        val failed = outcome as TranscriptionPolicy.Outcome.Failed
        assertTrue(failed.reasons.any { it.contains("corrotto") })
    }

    @Test
    fun seWhisperLanciaNonFaCadereLaPolicy() = runBlocking {
        val engine = object : TranscriptionEngine {
            override val kind = TranscriptEngineName.WHISPER
            override val modelVersion = "x"
            override suspend fun isAvailable() = true
            override suspend fun transcribe(audioFile: File, onProgress: suspend (Float) -> Unit): EngineResult {
                throw IllegalStateException("file assente")
            }
        }
        val outcome = TranscriptionPolicy.whisperOnly(engine).transcribe(file)
        val failed = outcome as TranscriptionPolicy.Outcome.Failed
        assertTrue(failed.reasons.any { it.contains("file assente") })
    }

    @Test
    fun ilTimeoutTagliaUnaChiamataCheNonRisponde() = runBlocking {
        val started = System.currentTimeMillis()
        val outcome = TranscriptionPolicy.whisperOnly(whisper(delayMs = 500L), timeoutMs = 50L).transcribe(file)
        val elapsed = System.currentTimeMillis() - started
        val failed = outcome as TranscriptionPolicy.Outcome.Failed
        assertTrue(failed.reasons.any { it.contains("nessuna risposta") })
        assertTrue("il timeout deve tagliare corto (atteso ~50-200, misurato $elapsed)", elapsed < 450L)
    }

    @Test
    fun laRiservaOpzionaleEsisteAncoraPerIlSeam() = runBlocking {
        val reserve = FakeEngine(
            "ALTRO",
            "altro-1",
            available = true,
            result = EngineResult.Success("testo di riserva", peak = 700),
        )
        val outcome = TranscriptionPolicy(
            primary = whisper(result = EngineResult.Failure(TranscriptionEngineFailure.ERROR, "guasto")),
            fallback = reserve,
        ).transcribe(file)
        val completed = outcome as TranscriptionPolicy.Outcome.Completed
        assertEquals("ALTRO", completed.engine)
    }

    @Test
    fun unaSuccessRiportaLeConfidenzeReali() = runBlocking {
        val engine = whisper(result = EngineResult.Success("testo", meanConfidence = 0.73, peak = 512))
        val outcome = TranscriptionPolicy.whisperOnly(engine).transcribe(file)
        val completed = outcome as TranscriptionPolicy.Outcome.Completed
        assertEquals(0.73, completed.meanConfidence, 0.0001)
        assertEquals(512, completed.peak)
    }

    @Test
    fun lEtichettaDelMotoreEsceDaUnSoloPosto() {
        assertEquals("Whisper", TranscriptionPolicy.label(TranscriptEngineName.WHISPER))
        // I motori storici restano leggibili: le righe vecchie nel vault hanno ancora quel nome.
        assertEquals("Vosk", TranscriptionPolicy.label(TranscriptEngineName.VOSK))
        assertEquals("ML Kit", TranscriptionPolicy.label(TranscriptEngineName.MLKIT))
        assertEquals("ALTRO", TranscriptionPolicy.label("ALTRO"))
    }

    @Test
    fun ilTimeoutDiDefaultECentoventiSecondi() {
        assertEquals(120_000L, TranscriptionPolicy.DEFAULT_TIMEOUT_MS)
    }

    @Test
    fun unaChiamataLungaHaPiuTempoDiUnaCorta() {
        assertEquals(120_000L, TranscriptionPolicy.timeoutFor(0L))
        assertEquals(120_000L, TranscriptionPolicy.timeoutFor(10_000L))
        assertEquals(900_000L, TranscriptionPolicy.timeoutFor(5 * 60_000L))
    }

    @Test
    fun ilTettoNonCresceAllInfinito() {
        assertEquals(
            TranscriptionPolicy.MAX_DURATION_TIMEOUT_MS,
            TranscriptionPolicy.timeoutFor(4 * 60 * 60_000L),
        )
    }
}
