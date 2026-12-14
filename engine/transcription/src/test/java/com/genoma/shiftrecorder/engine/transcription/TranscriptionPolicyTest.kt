package com.genoma.shiftrecorder.engine.transcription

import com.genoma.shiftrecorder.data.vault.TranscriptEngineName
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La macchina a stati della scelta del motore, senza ML Kit ne' Vosk: i motori sono finti
 * e rispondono quello che serve. E' il seam che rende testabile cio' che sul telefono
 * dipende da SDK proprietari.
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

    private fun mlkit(
        available: Boolean = true,
        result: EngineResult = EngineResult.Success("testo ml kit abbastanza lungo", peak = 900),
        delayMs: Long = 0L,
        throwOnAvailable: Boolean = false,
    ) = FakeEngine(TranscriptEngineName.MLKIT, "mlkit-basic", available, result, delayMs, throwOnAvailable)

    private fun vosk(
        available: Boolean = true,
        result: EngineResult = EngineResult.Success("testo vosk abbastanza lungo", peak = 900),
        delayMs: Long = 0L,
    ) = FakeEngine(TranscriptEngineName.VOSK, VoskModelStore.MODEL_VERSION, available, result, delayMs)

    @Test
    fun mlKitDisponibileVince() = runBlocking {
        val primary = mlkit()
        val fallback = vosk()
        val outcome = TranscriptionPolicy.standard(primary, fallback).transcribe(file)
        assertTrue(outcome is TranscriptionPolicy.Outcome.Completed)
        val completed = outcome as TranscriptionPolicy.Outcome.Completed
        assertEquals(TranscriptEngineName.MLKIT, completed.engine)
        assertEquals(0, fallback.calls)
    }

    @Test
    fun seMlKitFallisceSiPassaAVosk() = runBlocking {
        val primary = mlkit(result = EngineResult.Failure(TranscriptionEngineFailure.UNSUPPORTED, "lingua non supportata"))
        val fallback = vosk()
        val outcome = TranscriptionPolicy.standard(primary, fallback).transcribe(file)
        val completed = outcome as TranscriptionPolicy.Outcome.Completed
        assertEquals(TranscriptEngineName.VOSK, completed.engine)
        assertEquals(1, fallback.calls)
    }

    @Test
    fun seMlKitLanciaUnEccezioneSiPassaAVosk() = runBlocking {
        val primary = FakeEngine(
            TranscriptEngineName.MLKIT,
            "mlkit-basic",
            available = true,
            result = EngineResult.Failure(TranscriptionEngineFailure.ERROR, "crash"),
        )
        val outcome = TranscriptionPolicy.standard(primary, vosk()).transcribe(file)
        assertTrue(outcome is TranscriptionPolicy.Outcome.Completed)
    }

    @Test
    fun seMlKitVaInTimeoutScattaLaRiserva() = runBlocking {
        val primary = mlkit(delayMs = 500L)
        val fallback = vosk()
        val started = System.currentTimeMillis()
        val outcome = TranscriptionPolicy.standard(primary, fallback, timeoutMs = 50L).transcribe(file)
        val elapsed = System.currentTimeMillis() - started
        val completed = outcome as TranscriptionPolicy.Outcome.Completed
        assertEquals(TranscriptEngineName.VOSK, completed.engine)
        assertTrue("il timeout deve tagliare corto, non aspettare i 500ms (atteso ~50-200)", elapsed < 450L)
    }

    @Test
    fun senzaMlKitSiUsaVosk() = runBlocking {
        val outcome = TranscriptionPolicy.standard(mlkit(available = false), vosk()).transcribe(file)
        val completed = outcome as TranscriptionPolicy.Outcome.Completed
        assertEquals(TranscriptEngineName.VOSK, completed.engine)
    }

    @Test
    fun senzaModelloSiDichiaraNeedModel() = runBlocking {
        val outcome = TranscriptionPolicy.standard(
            mlkit(available = false),
            vosk(available = false),
        ).transcribe(file)
        assertTrue(outcome is TranscriptionPolicy.Outcome.NeedModel)
    }

    @Test
    fun mlKitFallitoEModelloAssenteETraNecessarioIlDownload() = runBlocking {
        val outcome = TranscriptionPolicy.standard(
            mlkit(result = EngineResult.Failure(TranscriptionEngineFailure.UNSUPPORTED, "no lingua")),
            vosk(available = false),
        ).transcribe(file)
        val need = outcome as TranscriptionPolicy.Outcome.NeedModel
        assertTrue(need.triedPrimary)
    }

    @Test
    fun seAncheLaRiservaFallisceSiRiportaLaCausa() = runBlocking {
        val outcome = TranscriptionPolicy.standard(
            mlkit(result = EngineResult.Failure(TranscriptionEngineFailure.UNSUPPORTED, "lingua")),
            vosk(result = EngineResult.Failure(TranscriptionEngineFailure.ERROR, "modello corrotto")),
        ).transcribe(file)
        val failed = outcome as TranscriptionPolicy.Outcome.Failed
        assertTrue(failed.reasons.any { it.contains("lingua") })
        assertTrue(failed.reasons.any { it.contains("corrotto") })
    }

    @Test
    fun unMotoreCheNonSaDireSeDisponibileNonBlocca() = runBlocking {
        val primary = mlkit(throwOnAvailable = true)
        val outcome = TranscriptionPolicy.standard(primary, vosk()).transcribe(file)
        val completed = outcome as TranscriptionPolicy.Outcome.Completed
        assertEquals(TranscriptEngineName.VOSK, completed.engine)
    }

    @Test
    fun lEtichettaDelMotoreEsceDaUnSoloPosto() {
        assertEquals("ML Kit", TranscriptionPolicy.label(TranscriptEngineName.MLKIT))
        assertEquals("Vosk", TranscriptionPolicy.label(TranscriptEngineName.VOSK))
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

    @Test
    fun unaSuccessRiportaLeConfidenzeReali() = runBlocking {
        val primary = mlkit(result = EngineResult.Success("testo", meanConfidence = 0.73, peak = 512))
        val outcome = TranscriptionPolicy.standard(primary, vosk()).transcribe(file)
        val completed = outcome as TranscriptionPolicy.Outcome.Completed
        assertEquals(0.73, completed.meanConfidence, 0.0001)
        assertEquals(512, completed.peak)
    }

    @Test
    fun unMotoreCheLanciaNonFaCadereLaPolicy() = runBlocking {
        val engine = object : TranscriptionEngine {
            override val kind = TranscriptEngineName.MLKIT
            override val modelVersion = "x"
            override suspend fun isAvailable() = true
            override suspend fun transcribe(audioFile: File, onProgress: suspend (Float) -> Unit): EngineResult {
                throw IllegalStateException("file assente")
            }
        }
        val outcome = TranscriptionPolicy.standard(engine, vosk()).transcribe(file)
        val completed = outcome as TranscriptionPolicy.Outcome.Completed
        assertEquals(TranscriptEngineName.VOSK, completed.engine)
    }
}
