package com.genoma.shiftrecorder.summary

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.genoma.shiftrecorder.BuildConfig
import com.genoma.shiftrecorder.data.vault.SummaryBullets
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Scrive il riassunto di una trascrizione gia' pronta. Senza chiave il lavoro non tocca la
 * rete e chiude subito col riassunto locale; con la chiave, se il servizio non risponde,
 * ritenta con il backoff di WorkManager e all'ultimo tentativo ripiega sul locale, cosi'
 * la card non resta mai senza niente da leggere.
 */
class SummaryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val recordingId = inputData.getLong(SummaryScheduler.KEY_RECORDING_ID, -1L)
        if (recordingId <= 0L) return Result.failure()

        val dao = VaultDatabase.get(applicationContext).transcriptDao()
        val transcript = dao.byRecording(recordingId) ?: return Result.success()
        // Una trascrizione scartata non si riassume: non c'e' testo di cui fidarsi.
        if (!transcript.isReady || transcript.text.isBlank()) return Result.success()

        val apiKey = BuildConfig.DEEPSEEK_API_KEY.trim()
        val outcome = try {
            withTimeout(SummaryScheduler.TIMEOUT_MS) {
                withContext(Dispatchers.IO) { SummaryEngine.attempt(transcript.text, apiKey) }
            }
        } catch (t: TimeoutCancellationException) {
            // Il timeout e' nostro; se invece e' stato cancellato il job vero, non lo mascheriamo.
            currentCoroutineContext().ensureActive()
            SummaryEngine.Outcome.Failed("timeout ${SummaryScheduler.TIMEOUT_MS} ms")
        }

        val resolved = when (outcome) {
            is SummaryEngine.Outcome.EmptyText -> return Result.success()
            is SummaryEngine.Outcome.Ready -> outcome
            is SummaryEngine.Outcome.Failed -> {
                if (runAttemptCount < MAX_ATTEMPTS) {
                    Log.w(TAG, "riassunto $recordingId non riuscito (${outcome.reason}), ritento")
                    return Result.retry()
                }
                Log.w(TAG, "riassunto $recordingId: ripiego locale dopo ${outcome.reason}")
                SummaryEngine.localOutcome(transcript.text)
            }
        }

        if (resolved is SummaryEngine.Outcome.Ready) {
            dao.updateSummary(
                recordingId = recordingId,
                summary = SummaryBullets.render(resolved.bullets),
                source = resolved.source,
                updatedAt = System.currentTimeMillis(),
            )
        }
        return Result.success()
    }

    companion object {
        const val MAX_ATTEMPTS = 3
        private const val TAG = "SummaryWorker"
    }
}
