package com.genoma.shiftrecorder.transcription

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Rigenera la trascrizione delle registrazioni di un intervallo (default: 3 giorni).
 *
 * Perche' esiste: quando cambia il motore — il 2026-12-15 da Vosk a whisper.cpp — il testo
 * vecchio resta nel vault e nessuno lo rifa', perche' il worker salta cio' che ha gia' una
 * trascrizione. Questo cancello, protetto dal permesso DUMP come il backup, permette di
 * rifare un intervallo in una riga:
 *
 *   adb shell am broadcast -a com.genoma.shiftrecorder.action.RETRANSCRIBE \
 *     --ei days 3 [--ez callsOnly false]
 *
 * Nessun testo viene toccato qui: si accoda soltanto. Il verdetto lo scrive il worker.
 */
class RetranscribeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_RETRANSCRIBE) return
        val days = intent.getIntExtra(EXTRA_DAYS, 3).coerceIn(1, 30)
        val callsOnly = intent.getBooleanExtra(EXTRA_CALLS_ONLY, true)
        val appContext = context.applicationContext
        val pending = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val database = VaultDatabase.get(appContext)
                val to = System.currentTimeMillis()
                val from = to - days * DAY_MS
                val rows = database.recordingDao().between(from, to)
                    .filter { row ->
                        !callsOnly || row.callType != "UNKNOWN" || !row.phoneNumber.isNullOrBlank()
                    }
                var queued = 0
                for (row in rows) {
                    if (TranscriptionScheduler.enqueue(appContext, row.id, force = true)) queued++
                }
                Log.i(TAG, "rigenerazione accodata: $queued di ${rows.size} registrazioni (ultimi $days giorni)")
            } catch (t: Throwable) {
                Log.w(TAG, "rigenerazione non riuscita: ${t.message}")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_RETRANSCRIBE = "com.genoma.shiftrecorder.action.RETRANSCRIBE"
        const val EXTRA_DAYS = "days"
        const val EXTRA_CALLS_ONLY = "callsOnly"
        private const val TAG = "RetranscribeReceiver"
        private const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}
