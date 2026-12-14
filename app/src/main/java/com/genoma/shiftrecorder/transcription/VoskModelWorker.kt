package com.genoma.shiftrecorder.transcription

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.genoma.shiftrecorder.engine.transcription.VoskModelStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scarica il modello italiano di Vosk (49,7 MB), verifica lo SHA-256 e lo installa in
 * `filesDir`. Solo Wi-Fi e solo con batteria non bassa: e' la riserva, non deve mai costare
 * dati mobili a chi non l'ha chiesto.
 */
class VoskModelWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val filesDir = context.filesDir
        val prefs = TranscriptionPrefs.get(context)

        if (VoskModelStore.isInstalled(filesDir)) {
            markReady(prefs, context)
            return Result.success()
        }

        prefs.modelState = TranscriptionPrefs.MODEL_DOWNLOADING
        prefs.modelProgress = 0
        return withContext(Dispatchers.IO) {
            try {
                VoskModelStore.cleanup(filesDir)
                val part = VoskModelStore.downloadPart(filesDir)
                part.parentFile?.mkdirs()
                download(part) { percent ->
                    prefs.modelProgress = percent
                    TranscriptionNotifications.progress(context, percent)
                }
                if (!VoskModelStore.verifySha256(part)) {
                    part.delete()
                    prefs.modelState = TranscriptionPrefs.MODEL_FAILED
                    TranscriptionNotifications.failed(context)
                    android.util.Log.w(TAG, "SHA-256 del modello Vosk non corrispondente: pacchetto scartato")
                    return@withContext Result.failure()
                }
                VoskModelStore.install(part, filesDir)
                markReady(prefs, context)
                Result.success()
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                VoskModelStore.cleanup(filesDir)
                android.util.Log.w(TAG, "download del modello fallito: ${t.message}")
                if (runAttemptCount < MAX_ATTEMPTS) {
                    Result.retry()
                } else {
                    prefs.modelState = TranscriptionPrefs.MODEL_FAILED
                    TranscriptionNotifications.failed(context)
                    Result.failure()
                }
            }
        }
    }

    private fun markReady(prefs: TranscriptionPrefs, context: Context) {
        prefs.modelState = TranscriptionPrefs.MODEL_READY
        prefs.modelProgress = 100
        TranscriptionNotifications.ready(context)
        TranscriptionScheduler.enqueuePending(context)
    }

    private suspend fun download(target: File, onProgress: suspend (Int) -> Unit) {
        val connection = (URL(VoskModelStore.MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            requestMethod = "GET"
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code dal server del modello")
            val total = connection.contentLengthLong.takeIf { it > 0L } ?: VoskModelStore.MODEL_ZIP_BYTES
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    var lastPercent = -1
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            output.write(buffer, 0, read)
                            written += read
                            val percent = ((written * 100L) / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                                runCatching {
                                    setProgress(
                                        workDataOf(
                                            TranscriptionScheduler.KEY_PHASE to TranscriptionScheduler.PHASE_DOWNLOADING,
                                            TranscriptionScheduler.KEY_PROGRESS to percent,
                                        ),
                                    )
                                }                            }
                        }
                    }
                    output.flush()
                }
            }
        } finally {
            runCatching { connection.disconnect() }
        }
    }

    companion object {
        private const val TAG = "VoskModelWorker"
        private const val MAX_ATTEMPTS = 3
    }
}
