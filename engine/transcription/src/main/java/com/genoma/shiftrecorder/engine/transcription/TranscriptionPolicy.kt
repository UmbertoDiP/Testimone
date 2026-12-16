package com.genoma.shiftrecorder.engine.transcription

import com.genoma.shiftrecorder.data.vault.TranscriptEngineName
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Chi trascrive, in che ordine e cosa si dice all'utente quando il motore non puo' rispondere.
 * Dal 2026-12-16 il motore e' uno solo (whisper.cpp): la riserva resta come parametro opzionale
 * per i test, ma il prodotto non ne configura nessuna.
 */
class TranscriptionPolicy(
    private val primary: TranscriptionEngine,
    private val fallback: TranscriptionEngine? = null,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) {

    sealed interface Outcome {
        data class Completed(
            val engine: String,
            val modelVersion: String,
            val text: String,
            val meanConfidence: Double,
            val peak: Int?,
        ) : Outcome

        /** Nessun motore disponibile: serve il modello. */
        data class NeedModel(val triedPrimary: Boolean, val detail: String) : Outcome

        /** Il modello c'e' ma il motore ha fallito: si puo' ritentare piu' tardi. */
        data class Failed(val reasons: List<String>) : Outcome
    }

    /**
     * Prova il primario; se non e' disponibile o fallisce, prova la riserva quando c'e'.
     * Il timeout vale per singolo motore: 120 s coprono una chiamata lunga senza lasciare
     * il worker appeso per sempre.
     */
    suspend fun transcribe(audioFile: File, onProgress: suspend (Float) -> Unit = {}): Outcome {
        var primaryFailure: EngineResult.Failure? = null
        var triedPrimary = false

        if (available(primary)) {
            triedPrimary = true
            when (val result = attempt(primary, audioFile, onProgress)) {
                is EngineResult.Success -> return complete(primary, result)
                is EngineResult.Failure -> primaryFailure = result
            }
        }

        val reserve = fallback
        if (reserve != null && available(reserve)) {
            when (val result = attempt(reserve, audioFile, onProgress)) {
                is EngineResult.Success -> return complete(reserve, result)
                is EngineResult.Failure -> {
                    val reasons = listOfNotNull(primaryFailure?.detail, result.detail)
                        .filter { it.isNotBlank() }
                    return Outcome.Failed(reasons.ifEmpty { listOf(result.code) })
                }
            }
        }

        if (primaryFailure != null) {
            return Outcome.Failed(listOfNotNull(primaryFailure.detail.ifBlank { primaryFailure.code }))
        }

        return Outcome.NeedModel(
            triedPrimary = triedPrimary,
            detail = primaryFailure?.detail.orEmpty(),
        )
    }

    private suspend fun available(engine: TranscriptionEngine): Boolean =
        try {
            engine.isAvailable()
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            false
        }

    private suspend fun attempt(
        engine: TranscriptionEngine,
        audioFile: File,
        onProgress: suspend (Float) -> Unit,
    ): EngineResult {
        val result = try {
            withTimeoutOrNull(timeoutMs) { engine.transcribe(audioFile, onProgress) }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            return EngineResult.Failure(TranscriptionEngineFailure.ERROR, t.message.orEmpty())
        }
        return result ?: EngineResult.Failure(
            TranscriptionEngineFailure.TIMEOUT,
            "nessuna risposta da ${engine.kind} entro ${timeoutMs}ms",
        )
    }

    private fun complete(engine: TranscriptionEngine, result: EngineResult.Success): Outcome.Completed =
        Outcome.Completed(
            engine = engine.kind,
            modelVersion = engine.modelVersion,
            text = result.text,
            meanConfidence = result.meanConfidence,
            peak = result.peak,
        )

    companion object {
        const val DEFAULT_TIMEOUT_MS = 120_000L
        const val MIN_DURATION_TIMEOUT_MS = 120_000L

        /** whisper small sul telefono misura RTF 0,79: un'ora di audio sono ~47 minuti di calcolo. */
        const val MAX_DURATION_TIMEOUT_MS = 90 * 60_000L

        /** L'unico motore del prodotto: whisper.cpp, nessuna riserva da tenere viva. */
        fun whisperOnly(whisper: TranscriptionEngine, timeoutMs: Long = DEFAULT_TIMEOUT_MS): TranscriptionPolicy =
            TranscriptionPolicy(primary = whisper, fallback = null, timeoutMs = timeoutMs)

        /**
         * Un tetto fisso taglia le chiamate lunghe: su un telefono lento la trascrizione
         * costa piu' del tempo reale. Tre volte la durata, con pavimento e soffitto.
         */
        fun timeoutFor(durationMs: Long, factor: Int = 3): Long =
            (durationMs.coerceAtLeast(0L) * factor.coerceAtLeast(1))
                .coerceAtLeast(MIN_DURATION_TIMEOUT_MS)
                .coerceAtMost(MAX_DURATION_TIMEOUT_MS)

        /**
         * Etichetta leggibile nei log e nei report, senza stringhe duplicate in giro.
         * Restano le etichette dei motori storici: le righe vecchie si leggono ancora.
         */
        fun label(engine: String): String = when (engine) {
            TranscriptEngineName.MLKIT -> "ML Kit"
            TranscriptEngineName.VOSK -> "Vosk"
            TranscriptEngineName.WHISPER -> "Whisper"
            else -> engine
        }
    }
}
