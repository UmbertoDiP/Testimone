package com.genoma.shiftrecorder.transcription

import android.app.Activity
import android.os.Bundle
import android.util.Log
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.ui.TranscriptExport
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Strumento di misura e rigenerazione, solo per ADB/root (gettone esplicito).
 *
 * Perche' un'Activity e non un BroadcastReceiver: i receiver protetti dal permesso DUMP non
 * ricevono i broadcast lanciati da `adb shell` su questa ROM (verificato il 2026-12-15 anche
 * sul backup). Un'Activity avviata da `am start` viene consegnata sempre.
 *
 * Rigenera: accoda con forza le registrazioni degli ultimi N giorni.
 *   adb shell am start -n com.genoma.shiftrecorder/.transcription.RetranscribeActivity \
 *     --ei days 3 --es token genoma-rigenera
 *
 * Dump (per misurare prima/dopo, senza aprire l'app):
 *   adb shell am start -n com.genoma.shiftrecorder/.transcription.RetranscribeActivity \
 *     --ez dump true --es token genoma-rigenera
 *
 * Il dump scrive `transcripts-<timestamp>.json` in /sdcard/Android/data/com.genoma.shiftrecorder/files/.
 * Nessun contenuto esce dal telefono se non lo si tira fuori con adb.
 */
class RetranscribeActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val caller = callingActivity?.packageName ?: callingPackage
        val tokenOk = intent.getStringExtra(EXTRA_TOKEN) == TOKEN
        if (!tokenOk && caller != packageName) {
            trace("rifiutata: chiamante $caller")
            finish()
            return
        }

        val dump = intent.getBooleanExtra(EXTRA_DUMP, false)
        val days = intent.getIntExtra(EXTRA_DAYS, 3).coerceIn(1, 30)
        val callsOnly = intent.getBooleanExtra(EXTRA_CALLS_ONLY, false)
        // Tetto di durata: permette di provare prima le registrazioni corte senza accodare 7 ore.
        val maxSeconds = intent.getIntExtra(EXTRA_MAX_SECONDS, 0)
        val appContext = applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (dump) {
                    val file = dumpTranscripts(days)
                    trace("dump scritto: ${file?.name ?: "nessuna trascrizione"}")
                } else {
                    val database = VaultDatabase.get(appContext)
                    val to = System.currentTimeMillis()
                    val from = to - days * DAY_MS
                    val rows = database.recordingDao().between(from, to)
                        .filter { row ->
                            // La durata della riga non e' sempre valorizzata: si ricava dagli estremi.
                            val seconds = (
                                row.durationMs.takeIf { it > 0L }
                                    ?: (row.endedAtEpochMs - row.startedAtEpochMs)
                                ) / 1000L
                            (!callsOnly || row.callType != "UNKNOWN" || !row.phoneNumber.isNullOrBlank()) &&
                                (maxSeconds <= 0 || seconds <= maxSeconds)
                        }
                    var queued = 0
                    for (row in rows) {
                        if (TranscriptionScheduler.enqueue(appContext, row.id, force = true)) queued++
                    }
                    trace("accodate $queued di ${rows.size} registrazioni (ultimi $days giorni)")
                }
            } catch (t: Throwable) {
                trace("errore: ${t.message}")
            } finally {
                finishAndRemoveTask()
            }
        }
    }

    /** Tutte le righe di trascrizione in JSON, quelle degli ultimi [days] giorni. */
    private suspend fun dumpTranscripts(days: Int): File? {
        val database = VaultDatabase.get(applicationContext)
        val to = System.currentTimeMillis()
        val from = to - days * DAY_MS
        val recordings = database.recordingDao().between(from, to).associateBy { it.id }
        val rows = database.transcriptDao().let { dao ->
            // La DAO non espone "tutte": si leggono le registrazioni dell'intervallo una per una.
            recordings.keys.mapNotNull { id -> dao.byRecording(id) }
        }
        if (rows.isEmpty()) return null

        val array = org.json.JSONArray()
        for (row in rows.sortedByDescending { it.createdAtEpochMs }) {
            val record = recordings[row.recordingId]
            array.put(
                org.json.JSONObject().apply {
                    put("recordingId", row.recordingId)
                    put("startedAtEpochMs", record?.startedAtEpochMs ?: 0L)
                    put("callType", record?.callType ?: "")
                    put("phoneNumber", record?.phoneNumber ?: "")
                    put("contactName", record?.contactName ?: "")
                    put("durationMs", row.durationMs)
                    put("engine", row.engine)
                    put("modelVersion", row.modelVersion)
                    put("status", row.status)
                    put("reason", row.reason)
                    put("meanConfidence", row.meanConfidence)
                    put("words", row.text.trim().split(Regex("\\s+")).count { it.isNotBlank() })
                    put("text", row.text)
                    put("summary", row.summary)
                },
            )
        }
        val name = "transcripts-${System.currentTimeMillis()}.json"
        val saved = TranscriptExport.save(applicationContext, name, array.toString(2), MIME_JSON)
        return if (saved) File(TranscriptExport.RELATIVE_PATH, name) else null
    }

    /**
     * Traccia su storage esterno dell'app: logcat su alcune ROM non mostra i log delle app in
     * background, e senza traccia non si distingue "non e' partito" da "e' partito e ha fallito".
     */
    private fun trace(message: String) {
        val line = "${System.currentTimeMillis()} $message\n"
        Log.i(TAG, message)
        runCatching {
            val previous = transcriptLogTail()
            TranscriptExport.save(applicationContext, LOG_NAME, previous + line, MIME_LOG)
        }
    }

    /** Il log e' cumulativo: si rilegge il file pubblico e si riscrive con la riga nuova. */
    private fun transcriptLogTail(): String = runCatching {
        val uri = android.provider.MediaStore.Downloads.getContentUri(
            android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY,
        )
        val cursor = contentResolver.query(
            uri,
            arrayOf(android.provider.MediaStore.Downloads._ID),
            "${android.provider.MediaStore.Downloads.DISPLAY_NAME} = ?",
            arrayOf(LOG_NAME),
            null,
        )
        val text = cursor?.use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(0)
                val base = android.content.ContentUris.withAppendedId(uri, id)
                contentResolver.openInputStream(base)?.bufferedReader()?.use { it.readText() }
            } else {
                null
            }
        } ?: ""
        text.takeLast(MAX_LOG_CHARS)
    }.getOrDefault("")

    companion object {
        private const val LOG_NAME = "retranscribe.log"
        private const val MIME_JSON = "application/json"
        private const val MIME_LOG = "text/plain"
        private const val MAX_LOG_CHARS = 8000
        const val EXTRA_DAYS = "days"
        const val EXTRA_TOKEN = "token"
        const val EXTRA_DUMP = "dump"
        const val EXTRA_CALLS_ONLY = "callsOnly"
        const val EXTRA_MAX_SECONDS = "maxSeconds"
        private const val TOKEN = "genoma-rigenera"
        private const val TAG = "Retranscribe"
        private const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}
