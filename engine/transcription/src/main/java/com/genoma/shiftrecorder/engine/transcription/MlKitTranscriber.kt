package com.genoma.shiftrecorder.engine.transcription

import android.util.Log
import com.genoma.shiftrecorder.data.vault.TranscriptEngineName
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.audio.AudioSource
import com.google.mlkit.genai.speechrecognition.SpeechRecognition
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerOptions
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerResponse
import com.google.mlkit.genai.speechrecognition.speechRecognizerOptions
import com.google.mlkit.genai.speechrecognition.speechRecognizerRequest
import java.io.File
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Motore primario: ML Kit GenAI Speech Recognition in modalita' Basic. Il modello e' quello
 * del sistema (niente da scaricare dentro l'APK), la decodifica del file la fa l'SDK e il
 * riconoscimento non e' generativo: su un silenzio risponde "non ho capito", non inventa.
 *
 * Onesta' sui numeri: l'SDK non espone una confidenza per parola, quindi si dichiara
 * [CONFIDENCE_UNKNOWN] e la UI non mostra nessuna percentuale.
 */
class MlKitTranscriber(
    private val locale: Locale = Locale.ITALIAN,
) : TranscriptionEngine {

    override val kind: String = TranscriptEngineName.MLKIT

    override val modelVersion: String = "$SDK_COORDINATE (basic)"

    private fun options(): SpeechRecognizerOptions = speechRecognizerOptions {
        this.locale = this@MlKitTranscriber.locale
        preferredMode = SpeechRecognizerOptions.Mode.MODE_BASIC
    }

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        val client = runCatching { SpeechRecognition.getClient(options()) }.getOrNull() ?: return@withContext false
        try {
            val status = client.checkStatus()
            if (status != FeatureStatus.AVAILABLE) {
                // Serve sapere perche' si finisce su Vosk: 0 non supportato, 1 scaricabile, 2 in corso.
                Log.i(TAG, "motore Google non pronto, stato FeatureStatus=$status")
            }
            status == FeatureStatus.AVAILABLE
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Log.w(TAG, "checkStatus non riuscito: ${t.message}")
            false
        } finally {
            runCatching { client.close() }
        }
    }

    override suspend fun transcribe(audioFile: File, onProgress: suspend (Float) -> Unit): EngineResult =
        withContext(Dispatchers.IO) {
            if (!audioFile.exists() || audioFile.length() <= 0L) {
                return@withContext EngineResult.Failure(TranscriptionEngineFailure.UNSUPPORTED, "file audio assente")
            }
            // Il picco serve alla soglia: si misura sull'intero file prima di dare l'audio all'SDK.
            val peak = PcmStreamDecoder.measurePeak(audioFile)

            val audioSource = try {
                AudioSource.fromFile(audioFile)
            } catch (t: Throwable) {
                return@withContext EngineResult.Failure(
                    TranscriptionEngineFailure.UNSUPPORTED,
                    t.message.orEmpty().ifBlank { "audio non leggibile" },
                )
            }
            val client = try {
                SpeechRecognition.getClient(options())
            } catch (t: Throwable) {
                runCatching { audioSource.close() }
                return@withContext EngineResult.Failure(TranscriptionEngineFailure.ERROR, t.message.orEmpty())
            }

            try {
                var text = ""
                var error: Throwable? = null
                val request = speechRecognizerRequest { this.audioSource = audioSource }
                client.startRecognition(request).collect { response ->
                    when (response) {
                        is SpeechRecognizerResponse.FinalTextResponse -> {
                            text = response.text
                            onProgress(1f)
                        }
                        is SpeechRecognizerResponse.PartialTextResponse -> onProgress(PARTIAL_PROGRESS)
                        is SpeechRecognizerResponse.ErrorResponse -> error = response.e
                        is SpeechRecognizerResponse.AudioLevelResponse -> Unit
                        else -> Unit
                    }
                }
                val failure = error
                if (failure != null) {
                    EngineResult.Failure(
                        TranscriptionEngineFailure.UNSUPPORTED,
                        failure.message.orEmpty().ifBlank { "errore del motore ML Kit" },
                    )
                } else {
                    EngineResult.Success(text = text, meanConfidence = CONFIDENCE_UNKNOWN, peak = peak)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.w(TAG, "trascrizione ML Kit fallita: ${t.message}")
                EngineResult.Failure(TranscriptionEngineFailure.ERROR, t.message.orEmpty())
            } finally {
                runCatching { audioSource.close() }
                runCatching { client.close() }
            }
        }

    companion object {
        private const val TAG = "MlKitTranscriber"
        private const val PARTIAL_PROGRESS = 0.5f

        /** Stessa coordinata dichiarata in build.gradle.kts: qui serve solo per il verbale. */
        const val SDK_COORDINATE = "genai-speech-recognition 1.0.0-beta1"
    }
}
