package com.genoma.shiftrecorder.cloud

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Un solo lavoro periodico per installazione (KEEP: non si accumulano giri).
 * Ogni 30 minuti, solo con rete: l'app resta muta finche' non c'e' consenso e lavoro da fare.
 * Le novita' (SMS, notifiche WhatsApp) chiedono un giro immediato con debounce.
 */
object CloudBackupScheduler {

    private const val PERIODIC = "testimone-cloud-backup"
    private const val ONCE = "testimone-cloud-backup-now"
    private const val TRACK_PERIODIC = "testimone-cloud-track"
    private const val TRACK_ONCE = "testimone-cloud-track-now"

    fun schedule(context: Context) {
        val wifiOnly = CloudPrefs(context).wifiOnly
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(CloudNetworkPolicy.networkType(wifiOnly))
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<CloudBackupWorker>(30, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
        scheduleTrack(context, constraints)
    }

    /** Tracciamento aggregato: una volta al giorno, stessa rete e stesso consenso del backup. */
    private fun scheduleTrack(context: Context, constraints: Constraints) {
        val request = PeriodicWorkRequestBuilder<CloudTrackWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(TRACK_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
        // Un giro SUBITO all'avvio (idempotente lato Worker): i totali di oggi non aspettano 24h.
        val now = OneTimeWorkRequestBuilder<CloudTrackWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(TRACK_ONCE, ExistingWorkPolicy.REPLACE, now)
    }

    fun runNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<CloudBackupWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(
                        CloudNetworkPolicy.networkType(CloudPrefs(context).wifiOnly),
                    )
                    .build(),
            )
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        WorkManager.getInstance(context).cancelUniqueWork(ONCE)
        WorkManager.getInstance(context).cancelUniqueWork(TRACK_PERIODIC)
        WorkManager.getInstance(context).cancelUniqueWork(TRACK_ONCE)
    }
}
