package com.genoma.shiftrecorder.engine.transcription

import com.genoma.shiftrecorder.data.vault.TranscriptEntity
import com.genoma.shiftrecorder.data.vault.TranscriptReason
import com.genoma.shiftrecorder.data.vault.TranscriptStatus

/**
 * Traduce l'esito dei motori in una riga del vault. La regola e' una sola: quello che il
 * motore ha detto, com'e' detto, con il motivo per cui e' pubblicabile o no.
 */
object TranscriptRows {

    /** Riga da scrivere quando un motore ha risposto con del testo. */
    fun fromSuccess(
        recordingId: Long,
        engine: String,
        modelVersion: String,
        text: String,
        meanConfidence: Double,
        durationMs: Long,
        verdict: TranscriptQuality.Verdict,
        nowMs: Long = System.currentTimeMillis(),
    ): TranscriptEntity {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        val blank = clean.isEmpty()
        return TranscriptEntity(
            recordingId = recordingId,
            text = clean,
            engine = engine,
            modelVersion = modelVersion,
            meanConfidence = meanConfidence,
            durationMs = durationMs.coerceAtLeast(0L),
            createdAtEpochMs = nowMs,
            status = when {
                blank -> TranscriptStatus.VUOTA
                !verdict.accepted -> TranscriptStatus.SCARTATA
                else -> TranscriptStatus.OK
            },
            reason = when {
                blank -> TranscriptReason.EMPTY_TEXT
                else -> verdict.reason
            },
        )
    }

    /** Riga da scrivere quando nessun motore ha prodotto testo. */
    fun fromFailure(
        recordingId: Long,
        engine: String,
        modelVersion: String,
        reason: String,
        durationMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): TranscriptEntity = TranscriptEntity(
        recordingId = recordingId,
        text = "",
        engine = engine,
        modelVersion = modelVersion,
        meanConfidence = CONFIDENCE_UNKNOWN,
        durationMs = durationMs.coerceAtLeast(0L),
        createdAtEpochMs = nowMs,
        status = TranscriptStatus.ERRORE,
        reason = reason,
    )

    /** Riga per un audio scartato prima ancora di chiamare un motore (troppo corto). */
    fun fromSkip(
        recordingId: Long,
        reason: String,
        durationMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): TranscriptEntity = TranscriptEntity(
        recordingId = recordingId,
        text = "",
        engine = "",
        modelVersion = "",
        meanConfidence = CONFIDENCE_UNKNOWN,
        durationMs = durationMs.coerceAtLeast(0L),
        createdAtEpochMs = nowMs,
        status = TranscriptStatus.SCARTATA,
        reason = reason,
    )
}
