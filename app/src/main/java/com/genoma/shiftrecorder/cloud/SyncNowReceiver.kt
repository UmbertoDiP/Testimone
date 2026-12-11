package com.genoma.shiftrecorder.cloud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Ponte tra il vault (che scrive) e il push (che vive qui, dove ci sono sessione e chiave).
 * Il broadcast arriva esplicito dal repository, quindi non serve nessun permesso in piu'.
 */
class SyncNowReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != com.genoma.shiftrecorder.data.vault.SyncTrigger.ACTION_PUSH_NOW) return
        val app = context.applicationContext
        // Riga sempre presente: serve a vedere dal log che il ponte vault -> push esiste davvero.
        android.util.Log.i("ShiftCloud", "metadato nuovo: push immediato richiesto")
        if (!CloudPrefs(app).enabled) return
        CloudSyncScheduler.pushNow(app)
    }
}