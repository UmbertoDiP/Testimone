package com.genoma.shiftrecorder.engine.transcription

import android.util.Log
import com.genoma.shiftrecorder.data.vault.TranscriptEngineName
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Trascrizione on-device con whisper.cpp (MIT). Sostituisce Vosk come motore primario:
 * sullo stesso dialogo italiano Vosk sbagliava il 34% delle parole dichiarando confidenza 0,905,
 * whisper small q5_1 il 16% e whisper medium q5_0 l'8,7% (misure 2026-12-15).
 *
 * L'audio viene prima decodificato in un PCM temporaneo, poi letto a finestre da 5 minuti con
 * 2 secondi di sovrapposizione: cosi' una chiamata da un'ora non finisce tutta in RAM (whisper
 * vorrebbe un FloatArray dell'intera durata: 115 MB per ora, solo di campioni).
 */
class WhisperTranscriber(
    private val filesDir: File,
    private val variantProvider: () -> WhisperModelStore.Variant = { WhisperModelStore.Variant.SMALL },
    private val languageProvider: () -> String = { defaultLanguage() },
    private val cacheDir: File = filesDir,
) : TranscriptionEngine {

    override val kind: String = TranscriptEngineName.WHISPER

    override val modelVersion: String get() = variantProvider().id

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        WhisperNative.available && WhisperModelStore.isInstalled(filesDir, variantProvider())
    }

    override suspend fun transcribe(audioFile: File, onProgress: suspend (Float) -> Unit): EngineResult =
        withContext(Dispatchers.IO) {
            val variant = variantProvider()
            if (!WhisperNative.available) {
                return@withContext EngineResult.Failure(
                    TranscriptionEngineFailure.UNSUPPORTED,
                    "libreria whisper non caricata su questa ABI",
                )
            }
            if (!WhisperModelStore.isInstalled(filesDir, variant)) {
                return@withContext EngineResult.Failure(
                    TranscriptionEngineFailure.MODEL_MISSING,
                    "modello ${variant.id} non installato",
                )
            }

            val pcmFile = File(cacheDir, "whisper-${System.nanoTime()}.pcm")
            var context = 0L
            try {
                onProgress(0.02f)
                val decodeStart = System.currentTimeMillis()
                val peak = decodeToPcm(audioFile, pcmFile)
                val totalFrames = (pcmFile.length() / 2L).toInt()
                if (totalFrames <= 0) {
                    return@withContext EngineResult.Failure(
                        TranscriptionEngineFailure.UNSUPPORTED,
                        "audio decodificato senza campioni",
                    )
                }

                onProgress(0.05f)
                Log.i(TAG, "pcm: $totalFrames campioni in ${System.currentTimeMillis() - decodeStart} ms (picco $peak)")
                val initStart = System.currentTimeMillis()
                context = WhisperNative.initContext(WhisperModelStore.modelFile(filesDir, variant).absolutePath)
                Log.i(TAG, "contesto whisper: $context in ${System.currentTimeMillis() - initStart} ms")
                if (context == 0L) {
                    return@withContext EngineResult.Failure(
                        TranscriptionEngineFailure.ERROR,
                        "modello whisper non caricabile",
                    )
                }

                val language = languageProvider()
                val text = StringBuilder()
                var probSum = 0.0
                var probCount = 0
                RandomAccessFile(pcmFile, "r").use { pcm ->
                    var offset = 0
                    while (offset < totalFrames) {
                        val frames = minOf(WINDOW_FRAMES, totalFrames - offset)
                        if (frames <= 0) break
                        val samples = readWindow(pcm, offset, frames)
                        val windowStart = System.currentTimeMillis()
                        Log.i(TAG, "finestra ${offset / PcmMath.TARGET_RATE}s: ${samples.size} campioni, avvio whisper_full")
                        val rc = WhisperNative.transcribe(context, THREADS, language, samples)
                        Log.i(
                            TAG,
                            "finestra ${offset / PcmMath.TARGET_RATE}s: rc=$rc in " +
                                "${System.currentTimeMillis() - windowStart} ms",
                        )
                        if (rc < 0) {
                            return@withContext EngineResult.Failure(
                                TranscriptionEngineFailure.ERROR,
                                "whisper_full ha restituito $rc",
                            )
                        }
                        val segments = WhisperNative.segmentCount(context)
                        Log.i(TAG, "finestra ${offset / PcmMath.TARGET_RATE}s: $segments segmenti")
                        for (index in 0 until segments) {
                            val piece = WhisperNative.segment(context, index).trim()
                            if (piece.isNotEmpty()) {
                                if (text.isNotEmpty()) text.append(' ')
                                text.append(piece)
                            }
                        }
                        val prob = WhisperNative.meanTokenProb(context)
                        if (prob in 0.0..1.0) {
                            probSum += prob
                            probCount++
                        }
                        // Con meno della sovrapposizione rimasta si consuma tutto: avanzare di
                        // "frames - overlap" qui darebbe 0 e il ciclo ripartirebbe dallo stesso
                        // punto per sempre.
                        offset += if (frames <= OVERLAP_FRAMES) frames else frames - OVERLAP_FRAMES
                        val done = offset.toDouble() / totalFrames.toDouble()
                        onProgress((0.05 + 0.95 * done).toFloat().coerceIn(0f, 1f))
                    }
                }

                // Loop degenerati: senza parlato valido whisper ripete lo stesso frammento.
                val guard = TranscriptLoopGuard.collapse(text.toString().trim())
                if (guard.removedRuns > 0) {
                    Log.i(TAG, "loop rimossi: ${guard.removedRuns} frammenti, ${guard.removedWords} parole")
                }
                val result = guard.text
                if (result.isEmpty()) {
                    return@withContext EngineResult.Failure(
                        TranscriptionEngineFailure.UNSUPPORTED,
                        "nessuna parola riconosciuta",
                    )
                }
                EngineResult.Success(
                    text = result,
                    meanConfidence = if (probCount > 0) probSum / probCount else CONFIDENCE_UNKNOWN,
                    peak = peak,
                )
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.w(TAG, "trascrizione whisper fallita: ${t.message}")
                EngineResult.Failure(TranscriptionEngineFailure.ERROR, t.message.orEmpty())
            } finally {
                if (context != 0L) runCatching { WhisperNative.freeContext(context) }
                runCatching { pcmFile.delete() }
            }
        }

    /** Decodifica in PCM 16 kHz mono su disco e restituisce il picco assoluto. */
    private fun decodeToPcm(audioFile: File, target: File): Int {
        var peak = 0
        target.outputStream().buffered(BUFFER_BYTES).use { output ->
            PcmStreamDecoder.decode(audioFile) { buffer, length ->
                val chunkPeak = PcmMath.peakOf(buffer, length)
                if (chunkPeak > peak) peak = chunkPeak
                output.write(buffer, 0, length)
            }
        }
        if (target.length() <= 0L) throw IOException("PCM vuoto")
        return peak
    }

    private fun readWindow(pcm: RandomAccessFile, offsetFrames: Int, frames: Int): FloatArray {
        pcm.seek(offsetFrames.toLong() * 2L)
        val bytes = ByteArray(frames * 2)
        var read = 0
        while (read < bytes.size) {
            val n = pcm.read(bytes, read, bytes.size - read)
            if (n <= 0) break
            read += n
        }
        val samples = FloatArray(read / 2)
        var index = 0
        var sample = 0
        while (index + 1 < read) {
            val value = ((bytes[index].toInt() and 0xFF) or (bytes[index + 1].toInt() shl 8)).toShort().toInt()
            samples[sample] = value / 32768.0f
            sample++
            index += 2
        }
        return samples
    }

    companion object {
        private const val TAG = "WhisperTranscriber"
        private const val BUFFER_BYTES = 64 * 1024

        /** Misurato sul telefono: 4 thread sono il massimo utile (6 peggiorano). */
        const val THREADS = 4

        const val WINDOW_SECONDS = 300
        private const val OVERLAP_SECONDS = 2
        private const val WINDOW_FRAMES = WINDOW_SECONDS * PcmMath.TARGET_RATE
        private const val OVERLAP_FRAMES = OVERLAP_SECONDS * PcmMath.TARGET_RATE

        /** Le lingue che whisper riconosce; la prima e' il ripiego quando il sistema non aiuta. */
        private val SUPPORTED = setOf(
            "it", "en", "es", "fr", "de", "pt", "nl", "pl", "sv", "no", "da", "fi", "cs", "el",
            "ro", "hu", "bg", "hr", "sk", "sl", "uk", "tr", "ru", "ar", "he", "hi", "id", "vi",
            "th", "ja", "ko", "zh",
        )

        fun defaultLanguage(): String {
            val code = Locale.getDefault().language.lowercase(Locale.ROOT)
            return if (code in SUPPORTED) code else "it"
        }
    }
}
