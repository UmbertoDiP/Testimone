package com.genoma.shiftrecorder.engine.transcription

import android.util.Log
import com.genoma.shiftrecorder.data.vault.TranscriptEngineName
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Riserva Apache-2.0. Il modello italiano (88 MB scompattato) vive in `filesDir` e non
 * nell'APK; l'audio si dà in streaming a blocchi da 8 KB, quindi una chiamata da un'ora
 * non finisce in RAM. Il WER misurato sul dialogo italiano e' 4,92% (rapporto ASR, 2026-12-14).
 */
class VoskTranscriber(
    private val filesDir: File,
) : TranscriptionEngine {

    override val kind: String = TranscriptEngineName.VOSK

    override val modelVersion: String = VoskModelStore.MODEL_VERSION

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        VoskModelStore.isInstalled(filesDir)
    }

    override suspend fun transcribe(audioFile: File, onProgress: suspend (Float) -> Unit): EngineResult =
        withContext(Dispatchers.IO) {
            if (!VoskModelStore.isInstalled(filesDir)) {
                return@withContext EngineResult.Failure(
                    TranscriptionEngineFailure.MODEL_MISSING,
                    "modello Vosk non installato",
                )
            }
            val modelPath = VoskModelStore.modelDir(filesDir).absolutePath
            var model: Model? = null
            var recognizer: Recognizer? = null
            try {
                runCatching { LibVosk.setLogLevel(LogLevel.WARNINGS) }
                model = Model(modelPath)
                recognizer = Recognizer(model, PcmMath.TARGET_RATE.toFloat()).apply { setWords(true) }

                val segments = mutableListOf<String>()
                val confidences = mutableListOf<Double>()
                val totalBytes = audioFile.length().coerceAtLeast(1L)
                var fedBytes = 0L
                var summary: PcmStreamDecoder.Summary? = null

                // Il decoder consegna i blocchi in modo sincrono: il progresso passa da un canale
                // conflatato, cosi' la UI non resta ferma su una chiamata lunga.
                coroutineScope {
                    val progress = Channel<Float>(Channel.CONFLATED)
                    val reporter = launch {
                        for (value in progress) onProgress(value)
                    }
                    try {
                        summary = PcmStreamDecoder.decode(audioFile) { buffer, length ->
                            fedBytes += length
                            // Blocchi digitalmente muti: niente da riconoscere, si saltano.
                            if (PcmMath.peakOf(buffer, length) > 0) {
                                if (recognizer.acceptWaveForm(buffer, length)) {
                                    val parsed = VoskResultParser.parse(recognizer.result)
                                    if (parsed.text.isNotBlank()) segments += parsed.text
                                    confidences += parsed.confidences
                                }
                            }
                            progress.trySend((fedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    } finally {
                        progress.close()
                        reporter.join()
                    }
                }

                val finalParsed = VoskResultParser.parse(recognizer.finalResult)
                if (finalParsed.text.isNotBlank()) segments += finalParsed.text
                confidences += finalParsed.confidences

                val text = VoskResultParser.join(segments)
                val meanConfidence = if (confidences.isEmpty()) CONFIDENCE_UNKNOWN else confidences.average()
                EngineResult.Success(text = text, meanConfidence = meanConfidence, peak = summary?.peak)
            } catch (c: CancellationException) {
                throw c
            } catch (t: IOException) {
                Log.w(TAG, "Vosk non ha letto l'audio: ${t.message}")
                EngineResult.Failure(TranscriptionEngineFailure.UNSUPPORTED, t.message.orEmpty())
            } catch (t: Throwable) {
                Log.w(TAG, "trascrizione Vosk fallita: ${t.message}")
                EngineResult.Failure(TranscriptionEngineFailure.ERROR, t.message.orEmpty())
            } finally {
                runCatching { recognizer?.close() }
                runCatching { model?.close() }
            }
        }

    companion object {
        private const val TAG = "VoskTranscriber"
    }
}
