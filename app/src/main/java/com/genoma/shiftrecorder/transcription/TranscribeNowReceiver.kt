package com.genoma.shiftrecorder.transcription

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.genoma.shiftrecorder.data.vault.TranscriptionTrigger

/** Ponte fra il vault e WorkManager: il salvataggio chiede, qui si accoda. */
class TranscribeNowReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TranscriptionTrigger.ACTION_TRANSCRIBE) return
        val recordingId = intent.getLongExtra(TranscriptionTrigger.EXTRA_RECORDING_ID, -1L)
        val durationMs = intent.getLongExtra(TranscriptionTrigger.EXTRA_DURATION_MS, 0L)
        if (recordingId <= 0L) return
        TranscriptionScheduler.enqueueAuto(context, recordingId, durationMs)
    }
}
