package com.genoma.shiftrecorder.service.shift

/**
 * Verdetto su un file appena registrato: byte e durata non bastano, serve un pavimento di segnale.
 *
 * Perche' esiste: `durationMs > 0` e `file.exists()` passano anche su una traccia di silenzio
 * digitale (e' successo con VOICE_CALL sul processo shell, 2026-12-06). Qui la stessa domanda si
 * pone in modo misurabile, con soglie dichiarate e test che falliscono se cambiano.
 */
object RecordingQuality {

    const val MIN_BYTES = 1024
    const val MIN_DURATION_MS = 300L

    /** Bitrate minimo atteso: sotto questo il file non contiene una conversazione udibile. */
    const val MIN_BYTES_PER_SECOND = 1500

    enum class Verdict { OK, TOO_SMALL, TOO_SHORT, LOW_SIGNAL, UNKNOWN }

    data class Result(
        val verdict: Verdict,
        val bytes: Long,
        val durationMs: Long,
        val bytesPerSecond: Int,
    ) {
        val isUsable: Boolean get() = verdict == Verdict.OK
        val needsAttention: Boolean get() = verdict != Verdict.OK && verdict != Verdict.UNKNOWN
    }

    /**
     * Classifica una registrazione. Durata non misurata (0) -> `UNKNOWN`, mai `OK` dedotto:
     * senza misura non si dichiara nulla.
     */
    fun classify(bytes: Long, durationMs: Long): Result {
        val size = if (bytes > 0) bytes else 0L
        val dur = if (durationMs > 0) durationMs else 0L
        val perSecond = if (dur > 0) ((size * 1000) / dur).toInt() else 0
        val verdict = when {
            size <= 0 -> Verdict.TOO_SMALL
            size < MIN_BYTES -> Verdict.TOO_SMALL
            dur == 0L -> Verdict.UNKNOWN
            dur < MIN_DURATION_MS -> Verdict.TOO_SHORT
            perSecond < MIN_BYTES_PER_SECOND -> Verdict.LOW_SIGNAL
            else -> Verdict.OK
        }
        return Result(verdict, size, dur, perSecond)
    }

    /** Riga da scrivere nel log di cattura: sempre con i numeri, mai solo un aggettivo. */
    fun describe(result: Result): String =
        "qualita=${result.verdict.name} bytes=${result.bytes} durata=${result.durationMs}ms " +
            "bps=${result.bytesPerSecond}"
}
