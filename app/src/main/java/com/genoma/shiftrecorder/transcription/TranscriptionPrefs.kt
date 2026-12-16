package com.genoma.shiftrecorder.transcription

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Impostazioni e stato della trascrizione. Il contenuto audio non entra mai qui: solo il
 * consenso, la percentuale del download e gli id delle registrazioni in attesa di modello.
 */
class TranscriptionPrefs(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** Default acceso: se un motore on-device e' pronto, la trascrizione parte da sola. */
    var autoTranscribe: Boolean
        get() = prefs.getBoolean(KEY_AUTO, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO, value).apply()
            _state.value = _state.value.copy(autoTranscribe = value)
        }

    /** Qualita' massima: usa whisper medium (piu' lento, piu' preciso) invece del piccolo. */
    var maxQuality: Boolean
        get() = prefs.getBoolean(KEY_MAX_QUALITY, false)
        set(value) {
            prefs.edit().putBoolean(KEY_MAX_QUALITY, value).apply()
            _state.value = _state.value.copy(maxQuality = value)
        }

    /** Ultimo stato misurato del modello di riserva. */
    var modelState: String
        get() = prefs.getString(KEY_MODEL_STATE, MODEL_IDLE) ?: MODEL_IDLE
        set(value) {
            prefs.edit().putString(KEY_MODEL_STATE, value).apply()
            _state.value = _state.value.copy(modelState = value)
        }

    var modelProgress: Int
        get() = prefs.getInt(KEY_MODEL_PROGRESS, 0)
        set(value) {
            val clamped = value.coerceIn(0, 100)
            prefs.edit().putInt(KEY_MODEL_PROGRESS, clamped).apply()
            _state.value = _state.value.copy(modelProgress = clamped)
        }

    /** Registrazioni rimaste senza motore: si riaccodano appena il modello e' pronto. */
    fun pendingRecordingIds(): Set<Long> =
        prefs.getStringSet(KEY_PENDING, emptySet())?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()

    fun addPending(recordingId: Long) {
        if (recordingId <= 0L) return
        val next = (pendingRecordingIds() + recordingId).toList().takeLast(MAX_PENDING).toSet()
        prefs.edit().putStringSet(KEY_PENDING, next.map { it.toString() }.toSet()).apply()
    }

    fun removePending(recordingId: Long) {
        val next = pendingRecordingIds() - recordingId
        prefs.edit().putStringSet(KEY_PENDING, next.map { it.toString() }.toSet()).apply()
    }

    fun clearPending() {
        prefs.edit().remove(KEY_PENDING).apply()
    }

    /** Snapshot osservabile per la UI: SharedPreferences non notifica, questo si'. */
    val observed: StateFlow<State> get() = _state.asStateFlow()

    private fun readState(): State = State(
        autoTranscribe = prefs.getBoolean(KEY_AUTO, true),
        modelState = prefs.getString(KEY_MODEL_STATE, MODEL_IDLE) ?: MODEL_IDLE,
        modelProgress = prefs.getInt(KEY_MODEL_PROGRESS, 0),
        maxQuality = prefs.getBoolean(KEY_MAX_QUALITY, false),
    )

    private val _state = MutableStateFlow(readState())

    init {
        _state.value = readState()
    }

    data class State(
        val autoTranscribe: Boolean = true,
        val modelState: String = MODEL_IDLE,
        val modelProgress: Int = 0,
        val maxQuality: Boolean = false,
    )

    companion object {
        const val MODEL_IDLE = "IDLE"
        const val MODEL_DOWNLOADING = "DOWNLOADING"
        const val MODEL_READY = "READY"
        const val MODEL_FAILED = "FAILED"

        private const val NAME = "testimone_transcription"
        private const val KEY_AUTO = "auto_transcribe"
        private const val KEY_MODEL_STATE = "whisper_model_state"
        private const val KEY_MODEL_PROGRESS = "whisper_model_progress"
        private const val KEY_PENDING = "pending_recordings"
        private const val KEY_MAX_QUALITY = "max_quality"

        /** Tetto alla coda degli id: una coda senza fine non serve a nessuno. */
        private const val MAX_PENDING = 50

        /** La UI legge lo stato da qui: un oggetto solo, sempre aggiornato. */
        private var singleton: TranscriptionPrefs? = null

        fun get(context: Context): TranscriptionPrefs {
            val app = context.applicationContext
            return singleton ?: synchronized(this) {
                singleton ?: TranscriptionPrefs(app).also { singleton = it }
            }
        }
    }
}
