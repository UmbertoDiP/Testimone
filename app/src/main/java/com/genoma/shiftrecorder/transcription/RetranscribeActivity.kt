package com.genoma.shiftrecorder.transcription

import android.app.Activity
import android.os.Bundle
import android.util.Log
import java.io.File
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Rigenera la trascrizione delle registrazioni di un intervallo (default: 3 giorni).
 *
 * Perche' un'Activity e non un BroadcastReceiver: i receiver protetti dal permesso DUMP non
 * ricevono i broadcast lanciati da `adb shell` su questa ROM (verificato il 2026-12-15 anche
 * sul backup). Un'Activity avviata da `am start` viene consegnata sempre.
 *
 *   adb shell am start -n com.genoma.shiftrecorder/.transcription.RetranscribeActivity \
 *     --ei days 3 [--ez callsOnly false]
 *
 * Il cancello resta chiuso agli altri: l'Activity accetta solo chiamanti `com.android.shell`
 * o l'app stessa, e non mostra nulla. Non tocca testi: accoda soltanto, col flag di forza.
 */
class RetranscribeActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // `am start` non valorizza il chiamante: il cancello e' un gettone esplicito, cosi' una
        // app qualsiasi non puo' far partire un giro di trascrizioni.
        val caller = callingActivity?.packageName ?: callingPackage
        val tokenOk = intent.getStringExtra(EXTRA_TOKEN) == TOKEN
        if (!tokenOk && caller != packageName) {
            trace("rifiutata: chiamante $caller")
            finish()
            return
        }

        val days = intent.getIntExtra(EXTRA_DAYS, 3).coerceIn(1, 30)
        val callsOnly = intent.getBooleanExtra(EXTRA_CALLS_ONLY, true)
        val appContext = applicationContext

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
                trace("accodate $queued di ${rows.size} registrazioni (ultimi $days giorni)")
            } catch (t: Throwable) {
                trace("errore: ${t.message}")
            } finally {
                finishAndRemoveTask()
            }
        }
    }

    /**
     * Traccia su storage esterno dell'app: logcat su alcune ROM non mostra i log delle app in
     * background, e senza traccia non si distingue "non e' partito" da "e' partito e ha fallito".
     */
    private fun trace(message: String) {
        val line = "${System.currentTimeMillis()} $message\n"
        Log.i(TAG, message)
        runCatching {
            val dir = getExternalFilesDir(null) ?: filesDir
            File(dir, "retranscribe.log").appendText(line)
        }
    }

    companion object {
        const val EXTRA_DAYS = "days"
        const val EXTRA_TOKEN = "token"
        private const val TOKEN = "genoma-rigenera"
        const val EXTRA_CALLS_ONLY = "callsOnly"
        private const val TAG = "Retranscribe"
        private const val SHELL = "com.android.shell"
        private const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}
