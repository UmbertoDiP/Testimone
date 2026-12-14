package com.genoma.shiftrecorder.engine.transcription

import java.io.File

/** Confidenza non misurata: il motore non la espone e nessuno la inventa. */
const val CONFIDENCE_UNKNOWN = -1.0

/**
 * Un motore di trascrizione che gira interamente sul telefono. L'audio gli arriva gia'
 * decifrato in un file temporaneo privato; il chiamante lo cancella appena finisce.
 */
interface TranscriptionEngine {

    /** [com.genoma.shiftrecorder.data.vault.TranscriptEngineName]: MLKIT oppure VOSK. */
    val kind: String

    /** Versione dell'SDK o nome del modello: dice chi ha scritto il testo. */
    val modelVersion: String

    /** Disponibile ADESSO su questo telefono (modello di sistema o modello scaricato). */
    suspend fun isAvailable(): Boolean

    /**
     * Trascrive [audioFile] (in chiaro, gia' decodificabile dal sistema) e riporta
     * l'avanzamento 0..1. Non lancia: un errore del motore torna come [EngineResult.Failure].
     */
    suspend fun transcribe(audioFile: File, onProgress: suspend (Float) -> Unit = {}): EngineResult
}

sealed interface EngineResult {

    /**
     * [peak] e' il picco PCM misurato sull'intero file durante la decodifica del motore
     * (null se quel motore non decodifica i campioni). Serve alla soglia di pubblicazione.
     */
    data class Success(
        val text: String,
        val meanConfidence: Double = CONFIDENCE_UNKNOWN,
        val peak: Int? = null,
    ) : EngineResult

    /** [code] e' uno dei [TranscriptionEngineFailure]; [detail] e' il messaggio vero del motore. */
    data class Failure(
        val code: String,
        val detail: String = "",
    ) : EngineResult
}

object TranscriptionEngineFailure {
    const val ERROR = "ERROR"

    /** Errore esplicito della risposta del motore (lingua non supportata, audio non leggibile). */
    const val UNSUPPORTED = "UNSUPPORTED"

    /** Nessuna risposta entro [TranscriptionPolicy.DEFAULT_TIMEOUT_MS]. */
    const val TIMEOUT = "TIMEOUT"

    /** Il modello di riserva non e' scaricato. */
    const val MODEL_MISSING = "MODEL_MISSING"
}

/**
 * Il seam per un motore a pagamento: esiste solo l'interfaccia, nessuna implementazione e
 * nessuna chiave nel progetto. Si accende con [CloudFeature.ENABLED], oggi false.
 */
interface CloudTranscriber {
    suspend fun transcribe(audioFile: File, onProgress: suspend (Float) -> Unit = {}): EngineResult
}

object CloudFeature {
    /**
     * Finche' il percorso gratuito on-device produce testo, il cloud non serve: nessun
     * pulsante visibile e nessuna chiamata di rete. Il giorno che serve, si cambia qui.
     */
    const val ENABLED = false
}
