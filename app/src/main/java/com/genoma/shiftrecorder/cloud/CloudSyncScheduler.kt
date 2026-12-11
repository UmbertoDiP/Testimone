package com.genoma.shiftrecorder.cloud

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Push dei metadati appena una registrazione entra nel vault.
 *
 * Non si aspetta il periodico di 15 minuti: il pannello deve sapere della registrazione nuova
 * entro secondi. Il vincolo di rete e' lo stesso del backup (Wi-Fi facoltativo, altrimenti
 * qualsiasi rete, quindi anche i dati mobili). REPLACE con debounce naturale: piu' registrazioni
 * ravvicinate non creano una coda, l'ultima richiesta rappresenta tutte.
 */
object CloudSyncScheduler {

    private const val ONCE = "testimone-cloud-sync-push"

    fun pushNow(context: Context) {
        val prefs = CloudPrefs(context)
        if (!prefs.enabled) return
        val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(CloudNetworkPolicy.networkType(prefs.wifiOnly))
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, request)
    }
}