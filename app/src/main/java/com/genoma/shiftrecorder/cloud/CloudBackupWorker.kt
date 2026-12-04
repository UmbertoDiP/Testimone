package com.genoma.shiftrecorder.cloud

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Backup periodico: parte solo se il cloud e' attivo e il consenso e' stato dato.
 * Un errore non cancella il lavoro: il giro successivo riprova, e lo stato resta visibile.
 */
class CloudBackupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val cloud = runCatching { CloudRuntime.coordinator }.getOrNull() ?: return@withContext Result.success()
        if (!cloud.isEnabled) return@withContext Result.success()
        val ok = runCatching { cloud.backupNowSuspending() }.getOrDefault(false)
        if (!ok && cloud.state.value.blocked) {
            return@withContext Result.retry()
        }
        Result.success()
    }
}
