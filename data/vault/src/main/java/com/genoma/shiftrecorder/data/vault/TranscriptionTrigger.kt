package com.genoma.shiftrecorder.data.vault

import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Dopo la scrittura di una registrazione il lavoro di trascrizione vive nel modulo app
 * (WorkManager, impostazioni, notifiche). Questo broadcast esplicito e' il ponte, come
 * [SyncTrigger]: il vault non conosce il worker e nessun percorso di salvataggio lo dimentica.
 */
object TranscriptionTrigger {

    const val ACTION_TRANSCRIBE = "com.genoma.shiftrecorder.action.TRANSCRIBE"
    const val EXTRA_RECORDING_ID = "recordingId"
    const val EXTRA_DURATION_MS = "durationMs"
    const val RECEIVER_CLASS = "com.genoma.shiftrecorder.transcription.TranscribeNowReceiver"

    fun requestTranscribe(context: Context, recordingId: Long, durationMs: Long) {
        if (recordingId <= 0L) return
        val intent = Intent(ACTION_TRANSCRIBE).setComponent(
            ComponentName(context.packageName, RECEIVER_CLASS),
        )
            .putExtra(EXTRA_RECORDING_ID, recordingId)
            .putExtra(EXTRA_DURATION_MS, durationMs)
        runCatching { context.sendBroadcast(intent) }
    }
}
