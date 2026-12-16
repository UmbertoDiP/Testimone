package com.genoma.shiftrecorder.engine.transcription

/**
 * Il ponte verso whisper.cpp. Le librerie native (`libwhisper.so` e le tre `libggml*.so`)
 * arrivano da jniLibs/arm64-v8a; il wrapper JNI e' `src/main/cpp/whisper_jni.c`.
 *
 * Se il telefono non e' arm64 la libreria non si carica: [available] diventa false e la
 * trascrizione resta in coda invece di produrre testo sbagliato.
 */
internal object WhisperNative {

    private val loaded: Boolean = try {
        System.loadLibrary("whisper_jni")
        true
    } catch (_: Throwable) {
        false
    }

    val available: Boolean get() = loaded

    external fun initContext(modelPath: String): Long

    external fun transcribe(context: Long, threads: Int, language: String, audio: FloatArray): Int

    external fun segmentCount(context: Long): Int

    external fun segment(context: Long, index: Int): String

    external fun meanTokenProb(context: Long): Double

    external fun freeContext(context: Long)
}
