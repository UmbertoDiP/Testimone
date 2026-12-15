package com.genoma.shiftrecorder.transcription

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.genoma.shiftrecorder.engine.transcription.WhisperModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scarica il modello whisper del motore primario (190 MB il piccolo, 539 MB il medio) con
 * SHA-256 verificato. Solo Wi-Fi e batteria non bassa: nessun dato mobile speso per questo.
 *
 * Il piccolo e' il default. Il medio si scarica solo quando l'utente ha acceso "qualita'
 * massima": il file grande non deve consumare spazio a chi non lo ha chiesto.
 */
class WhisperModelWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val filesDir = context.filesDir
        val prefs = TranscriptionPrefs.get(context)
        val variant = inputData.getString(KEY_VARIANT)
            ?.let { WhisperModelStore.Variant.fromId(it) }
            ?: (if (prefs.maxQuality) WhisperModelStore.Variant.MEDIUM else WhisperModelStore.Variant.SMALL)

        if (WhisperModelStore.isInstalled(filesDir, variant)) {
            markReady(prefs, context)
            return Result.success()
        }

        prefs.modelState = TranscriptionPrefs.MODEL_DOWNLOADING
        prefs.modelProgress = 0
        return withContext(Dispatchers.IO) {
            try {
                WhisperModelStore.cleanup(filesDir)
                WhisperModelStore.download(filesDir, variant) { progress ->
                    val percent = (progress * 100f).toInt().coerceIn(0, 100)
                    if (percent != prefs.modelProgress) {
                        prefs.modelProgress = percent
                        TranscriptionNotifications.progress(context, percent)
                    }
                }
                runCatching {
                    setProgress(
                        workDataOf(
                            TranscriptionScheduler.KEY_PHASE to TranscriptionScheduler.PHASE_DOWNLOADING,
                            TranscriptionScheduler.KEY_PROGRESS to 100,
                        ),
                    )
                }
                markReady(prefs, context)
                Result.success()
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                WhisperModelStore.cleanup(filesDir)
                android.util.Log.w(TAG, "download del modello whisper fallito: ${t.message}")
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

    companion object {
        const val KEY_VARIANT = "variant"
        private const val TAG = "WhisperModelWorker"
        private const val MAX_ATTEMPTS = 3
    }
}
