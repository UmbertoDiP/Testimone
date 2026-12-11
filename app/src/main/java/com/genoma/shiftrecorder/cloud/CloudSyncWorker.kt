package com.genoma.shiftrecorder.cloud

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Manda al pannello i metadati accodati dal vault. Se la rete o la sessione non rispondono,
 * il lavoro riprova: l'outbox e' idempotente su `opId`, quindi nessun doppione arriva al server.
 */
class CloudSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val cloud = runCatching { CloudRuntime.coordinator }.getOrNull()
            ?: return@withContext Result.success()
        if (!cloud.isEnabled) return@withContext Result.success()
        val outcome = runCatching { cloud.syncNowSuspending() }
        when {
            outcome.getOrDefault(false) -> Result.success()
            // Senza sessione (l'utente deve rifare il login) non ha senso ritentare all'infinito.
            cloud.needsLogin -> Result.success()
            else -> Result.retry()
        }
    }
}