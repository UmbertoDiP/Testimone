package com.genoma.shiftrecorder.summary

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.genoma.shiftrecorder.BuildConfig
import java.util.concurrent.TimeUnit

/**
 * Unico punto che accoda il riassunto. Un nome unico per registrazione e
 * [ExistingWorkPolicy.KEEP] evitano che due trascrizioni ravvicinate generino due riassunti
 * (e due chiamate) sullo stesso testo; il tap su "Rigenera" e' l'unica cosa che li rifa'.
 */
object SummaryScheduler {

    const val TAG = "summary"
    const val WORK_PREFIX = "summary-"

    const val KEY_RECORDING_ID = "recordingId"

    /** Tetto di vita del lavoro: oltre due minuti il riassunto locale e' comunque pronto. */
    const val TIMEOUT_MS = 120_000L

    fun workName(recordingId: Long): String = "$WORK_PREFIX$recordingId"

    /** La chiave la conosce solo la build: senza chiave il lavoro non aspetta la rete. */
    fun hasRemoteModel(): Boolean = BuildConfig.DEEPSEEK_API_KEY.isNotBlank()

    fun enqueue(context: Context, recordingId: Long, force: Boolean = false): Boolean {
        if (recordingId <= 0L) return false
        val builder = OneTimeWorkRequestBuilder<SummaryWorker>()
            .setInputData(workDataOf(KEY_RECORDING_ID to recordingId))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(workName(recordingId))
        if (hasRemoteModel()) {
            // Con la chiave il riassunto remoto ha bisogno della rete; senza, non serve nulla.
            builder.setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        }
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                workName(recordingId),
                if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                builder.build(),
            )
        }.onFailure { return false }
        return true
    }
}
