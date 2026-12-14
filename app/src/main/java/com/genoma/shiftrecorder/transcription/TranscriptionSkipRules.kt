package com.genoma.shiftrecorder.transcription

import com.genoma.shiftrecorder.data.vault.TranscriptEntity
import com.genoma.shiftrecorder.data.vault.TranscriptReason
import com.genoma.shiftrecorder.engine.transcription.TranscriptQuality

/**
 * Le regole che decidono se un lavoro di trascrizione ha senso, in un punto solo e senza
 * Android: cosi' si provano in JVM e il worker resta un esecutore.
 */
object TranscriptionSkipRules {

    const val MIN_DURATION_MS = TranscriptQuality.MIN_AUDIO_MS

    sealed interface Decision {
        data object Proceed : Decision
        data class Skip(val reason: String) : Decision
    }

    /** Motivi interni: non finiscono nel database, servono solo a fermare il lavoro. */
    const val ALREADY_DONE = "ALREADY_DONE"
    const val ALREADY_ATTEMPTED = "ALREADY_ATTEMPTED"
    const val AUTO_OFF = "AUTO_OFF"

    /**
     * [forced] e' il tap esplicito dell'utente: supera il consenso automatico e rifa' una
     * trascrizione gia' presente. Senza tap, un errore non si ritenta all'infinito.
     */
    fun decide(
        existing: TranscriptEntity?,
        durationMs: Long,
        autoEnabled: Boolean,
        forced: Boolean,
    ): Decision {
        if (durationMs > 0 && durationMs < MIN_DURATION_MS) return Decision.Skip(TranscriptReason.TOO_SHORT_AUDIO)
        if (durationMs <= 0) return Decision.Skip(TranscriptReason.TOO_SHORT_AUDIO)
        if (forced) return Decision.Proceed
        if (!autoEnabled) return Decision.Skip(AUTO_OFF)
        when {
            existing == null -> return Decision.Proceed
            existing.isReady -> return Decision.Skip(ALREADY_DONE)
            else -> return Decision.Skip(ALREADY_ATTEMPTED)
        }
    }
}
