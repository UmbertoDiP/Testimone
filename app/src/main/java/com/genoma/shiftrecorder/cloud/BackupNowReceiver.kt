package com.genoma.shiftrecorder.cloud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Trigger diagnostico del backup: serve a verificare dalla shell (ADB) che un giro
 * parta davvero, senza aspettare il periodico di 30 minuti.
 *
 * Il permesso richiesto e' DUMP: lo possiede la shell di sistema, non le app normali,
 * quindi nessuna applicazione terza puo' forzare backup a ripetizione.
 */
class BackupNowReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION = "com.genoma.shiftrecorder.action.BACKUP_NOW"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION) return
        val app = context.applicationContext
        if (!CloudPrefs(app).enabled) {
            android.util.Log.i("ShiftCloud", "backup su richiesta ignorato: cloud non attivo")
            return
        }
        android.util.Log.i("ShiftCloud", "backup su richiesta (broadcast)")
        CloudBackupScheduler.runNow(app)
    }
}
