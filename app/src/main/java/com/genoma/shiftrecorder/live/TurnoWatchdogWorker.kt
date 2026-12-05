package com.genoma.shiftrecorder.live

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.genoma.shiftrecorder.service.shift.ShiftForegroundService
import java.util.concurrent.TimeUnit

/**
 * Se il turno o la registrazione ambientale erano attivi e il servizio e' caduto,
 * li riavvia senza aprire l'app. Nessuna richiesta di rete, nessun PIN.
 */
class TurnoWatchdogWorker(appContext: Context, params: WorkerParameters) : Worker(appContext, params) {

    override fun doWork(): Result {
        ShiftForegroundService.restoreIfNeeded(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "testimone-turno-watchdog"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<TurnoWatchdogWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
