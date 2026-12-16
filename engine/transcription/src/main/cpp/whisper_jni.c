/*
 * Ponte JNI verso whisper.cpp (MIT) per la trascrizione on-device.
 * Perche' esiste: l'API C non e' utilizzabile da Kotlin senza un wrapper, e il wrapper
 * ufficiale dell'esempio Android forza la lingua inglese e stampa su log ogni token.
 *
 * Contratto: un contesto per modello (costoso da caricare), una trascrizione per volta
 * (whisper.cpp non e' thread-safe sullo stesso contesto).
 */
#include <jni.h>
#include <android/log.h>
#include <stdlib.h>
#include <string.h>

#include "whisper.h"

#define TAG "WhisperJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

JNIEXPORT jlong JNICALL
Java_com_genoma_shiftrecorder_engine_transcription_WhisperNative_initContext(
        JNIEnv *env, jobject thiz, jstring model_path) {
    (void) thiz;
    const char *path = (*env)->GetStringUTFChars(env, model_path, NULL);
    if (path == NULL) return 0;

    struct whisper_context_params cparams = whisper_context_default_params();
    // Il telefono non ha GPU utilizzabile da ggml: il calcolo e' su CPU, 4 thread.
    cparams.use_gpu = false;
    struct whisper_context *context = whisper_init_from_file_with_params(path, cparams);
    (*env)->ReleaseStringUTFChars(env, model_path, path);

    if (context == NULL) {
        LOGE("modello non caricabile");
        return 0;
    }
    return (jlong) context;
}

JNIEXPORT jint JNICALL
Java_com_genoma_shiftrecorder_engine_transcription_WhisperNative_transcribe(
        JNIEnv *env, jobject thiz, jlong context_ptr, jint num_threads,
        jstring language, jfloatArray audio_data) {
    (void) thiz;
    struct whisper_context *context = (struct whisper_context *) context_ptr;
    if (context == NULL) return -1;

    jfloat *samples = (*env)->GetFloatArrayElements(env, audio_data, NULL);
    if (samples == NULL) return -2;
    const jsize sample_count = (*env)->GetArrayLength(env, audio_data);

    const char *lang = (*env)->GetStringUTFChars(env, language, NULL);

    struct whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_realtime   = false;
    params.print_progress   = false;
    params.print_timestamps = false;
    params.print_special    = false;
    params.translate        = false;
    params.language         = lang != NULL ? lang : "it";
    params.n_threads        = num_threads > 0 ? num_threads : 4;
    params.offset_ms        = 0;
    // Ogni finestra e' indipendente: senza contesto il modello non trascina nella finestra
    // successiva il testo (giusto o sbagliato) di quella prima, quindi non entra nei giri
    // di ripetizione tipici dell'audio senza parlato.
    params.no_context       = true;
    params.single_segment   = false;
    // Se la decodifica greedy esce dai limiti di confidenza, si riprova a temperatura piu'
    // alta invece di pubblicare il risultato. E' il rimedio canonico ai loop di whisper.
    params.temperature_inc  = 0.2f;
    // Sopprime i token non parlati ([Musica], (applausi)) che su audio reale diventano
    // allucinazioni ripetute.
    params.suppress_nst     = true;
    params.no_speech_thold  = 0.6f;
    // Punteggiatura e maiuscole servono al lettore; i timestamp no: non li mostriamo.
    params.no_timestamps    = true;

    int rc = whisper_full(context, params, samples, sample_count);

    if (lang != NULL) (*env)->ReleaseStringUTFChars(env, language, lang);
    (*env)->ReleaseFloatArrayElements(env, audio_data, samples, JNI_ABORT);

    if (rc != 0) {
        LOGE("whisper_full ha fallito: %d", rc);
        return rc;
    }
    return whisper_full_n_segments(context);
}

JNIEXPORT jint JNICALL
Java_com_genoma_shiftrecorder_engine_transcription_WhisperNative_segmentCount(
        JNIEnv *env, jobject thiz, jlong context_ptr) {
    (void) env;
    (void) thiz;
    struct whisper_context *context = (struct whisper_context *) context_ptr;
    if (context == NULL) return 0;
    return whisper_full_n_segments(context);
}

JNIEXPORT jstring JNICALL
Java_com_genoma_shiftrecorder_engine_transcription_WhisperNative_segment(
        JNIEnv *env, jobject thiz, jlong context_ptr, jint index) {
    (void) thiz;
    struct whisper_context *context = (struct whisper_context *) context_ptr;
    if (context == NULL) return (*env)->NewStringUTF(env, "");
    const char *text = whisper_full_get_segment_text(context, index);
    return (*env)->NewStringUTF(env, text != NULL ? text : "");
}

/*
 * Media della probabilita' dei token: il gate di qualita' non puo' usare la confidenza di Vosk,
 * che dichiarava 0,905 su un testo con il 34% di errore (misurato 2026-12-15).
 * I token speciali (id >= 50257 e i timestamp) restano fuori dalla media.
 */
JNIEXPORT jdouble JNICALL
Java_com_genoma_shiftrecorder_engine_transcription_WhisperNative_meanTokenProb(
        JNIEnv *env, jobject thiz, jlong context_ptr) {
    (void) env;
    (void) thiz;
    struct whisper_context *context = (struct whisper_context *) context_ptr;
    if (context == NULL) return -1.0;

    const int segments = whisper_full_n_segments(context);
    double sum = 0.0;
    long count = 0;
    for (int i = 0; i < segments; i++) {
        const int tokens = whisper_full_n_tokens(context, i);
        for (int j = 0; j < tokens; j++) {
            const float p = whisper_full_get_token_p(context, i, j);
            if (p <= 0.0f || p > 1.0f) continue;
            sum += (double) p;
            count++;
        }
    }
    if (count == 0) return -1.0;
    return sum / (double) count;
}

JNIEXPORT void JNICALL
Java_com_genoma_shiftrecorder_engine_transcription_WhisperNative_freeContext(
        JNIEnv *env, jobject thiz, jlong context_ptr) {
    (void) env;
    (void) thiz;
    struct whisper_context *context = (struct whisper_context *) context_ptr;
    if (context != NULL) whisper_free(context);
}
