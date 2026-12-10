package com.genoma.shiftrecorder.engine.audio

import java.io.File

/**
 * Motore audio selezionabile.
 *
 * - [STANDALONE] non richiede dipendenze esterne: cattura dal microfono con una sorgente
 *   non processata. Su Android 14-16 la cattura concorrente durante una chiamata e'
 *   limitata dal sistema, quindi la resa e' "best effort".
 * - [SHIZUKU_SHELL] delega la cattura a un processo con UID 2000 (shell) via Shizuku:
 *   e' l'unico percorso che puo' leggere lo stream della chiamata (VOICE_CALL).
 */
enum class EngineKind(val label: String) {
    STANDALONE("Standalone"),
    SHIZUKU_SHELL("Enhanced (Shizuku)"),
}

/**
 * Sorgenti di cattura. I valori coincidono con [android.media.MediaRecorder.AudioSource]
 * e [android.media.AudioRecord] per poter essere passati senza traduzioni.
 */
enum class CaptureSource(val nativeValue: Int, val label: String) {
    VOICE_RECOGNITION(6, "VOICE_RECOGNITION"),
    UNPROCESSED(9, "UNPROCESSED"),
    MIC(1, "MIC"),
    VOICE_COMMUNICATION(7, "VOICE_COMMUNICATION"),
    VOICE_CALL(4, "VOICE_CALL"),

    /** Downlink applicativo (VoIP) via AudioPolicy: solo nel processo shell, Android 13+. */
    PLAYBACK(1_000, "PLAYBACK_CAPTURE");

    /**
     * Sorgente realmente utilizzabile senza privilegi shell: VOICE_CALL e
     * VOICE_COMMUNICATION sono riservate, il playback non e' disponibile,
     * quindi si ripiega su VOICE_RECOGNITION.
     */
    fun standaloneSafe(): CaptureSource = when (this) {
        VOICE_CALL, VOICE_COMMUNICATION, PLAYBACK -> VOICE_RECOGNITION
        else -> this
    }

    companion object {
        fun fromKey(key: String?): CaptureSource =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: VOICE_RECOGNITION
    }
}

data class EngineAvailability(
    val available: Boolean,
    val reason: String,
)

data class CaptureRequest(
    val sessionId: String,
    val outputFile: File,
    val source: CaptureSource = CaptureSource.VOICE_RECOGNITION,
    val sampleRate: Int = 16_000,
    val channels: Int = 1,
    val segment: Int = 0,
)

sealed interface EngineStart {
    data class Started(
        val sessionId: String,
        val segment: Int,
        val engine: EngineKind,
        val file: File,
        val startedAtMs: Long,
    ) : EngineStart

    data class Unavailable(val engine: EngineKind, val reason: String) : EngineStart

    data class Failed(val engine: EngineKind, val error: String) : EngineStart
}

data class CaptureOutcome(
    val sessionId: String,
    val segment: Int,
    val engine: EngineKind,
    val file: File,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val bytes: Long,
    val interrupted: Boolean,
) {
    val durationMs: Long get() = (endedAtMs - startedAtMs).coerceAtLeast(0L)
}

sealed interface EngineEvent {
    data class Interrupted(val engine: EngineKind, val reason: String) : EngineEvent
    data class Failed(val engine: EngineKind, val error: String) : EngineEvent
}

/**
 * Contratto unico dei due motori. Il selettore ([HybridAudioEngine]) e' l'unico
 * punto che decide quale implementazione usare.
 */
interface CallAudioEngine {

    val kind: EngineKind

    suspend fun availability(): EngineAvailability

    suspend fun start(request: CaptureRequest): EngineStart

    /** Ferma la cattura e restituisce l'esito (null se non c'era nulla in corso). */
    suspend fun stop(interrupted: Boolean = false): CaptureOutcome?

    /**
     * Ferma la cattura lasciando il file in chiaro.
     *
     * Serve quando il microfono deve tornare libero SUBITO (chiamata in arrivo durante una
     * registrazione ambientale): la chiusura crittografica e l'hash si fanno dopo con [finalize].
     * Misurato il 2026-12-10: chiudere un segmento da 19,5 MB occupava il lock per 40 secondi e
     * la chiamata in arrivo veniva rifiutata. Il default coincide con [stop] per i motori che
     * non hanno lavoro lento da rimandare.
     */
    suspend fun stopUnfinalized(interrupted: Boolean = false): CaptureOutcome? = stop(interrupted)

    /** Chiude il file (cifratura at-rest). Idempotente: un file gia' cifrato resta com'e'. */
    suspend fun finalize(outcome: CaptureOutcome): CaptureOutcome = outcome

    /** Notifica la perdita del motore durante un turno (binder morto, permesso revocato, ...). */
    fun setInterruptionListener(listener: ((String) -> Unit)?)
}
