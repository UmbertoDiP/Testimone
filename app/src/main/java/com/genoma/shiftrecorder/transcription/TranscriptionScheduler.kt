package com.genoma.shiftrecorder.transcription

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/**
 * Unico punto che accoda la trascrizione e il download del modello. I nomi unici e
 * [ExistingWorkPolicy.KEEP] sono la regola single-flight: due chiamate ravvicinate sullo
 * stesso file non creano due lavori, e due tap sul download non scaricano due volte 50 MB.
 */
object TranscriptionScheduler {

    const val TAG = "transcription"
    const val WORK_PREFIX = "transcribe-"
    const val MODEL_WORK_NAME = "download-whisper-model"

    /**
     * Corsia unica: whisper carica 190 MB di modello e usa quattro thread, quindi due trascrizioni
     * insieme non vanno piu' veloci, si rubano la CPU e rischiano l'OOM. In coda concatenata un
     * lavoro alla volta e' RUNNING, gli altri restano BLOCKED senza consumare tempo di job.
     */
    const val LANE = "transcription-lane"

    const val KEY_RECORDING_ID = "recordingId"
    const val KEY_FORCE = "force"
    const val KEY_PROGRESS = "progress"
    const val KEY_PHASE = "phase"

    const val PHASE_PREPARING = "PREPARING"
    const val PHASE_TRANSCRIBING = "TRANSCRIBING"
    const val PHASE_DOWNLOADING = "DOWNLOADING"

    fun workName(recordingId: Long): String = "$WORK_PREFIX$recordingId"

    /** Accoda il lavoro per una registrazione; [force] e' il tap esplicito dell'utente. */
    fun enqueue(context: Context, recordingId: Long, force: Boolean = false): Boolean {
        if (recordingId <= 0L) return false
        val request = OneTimeWorkRequestBuilder<TranscriptionWorker>()
            .setInputData(
                workDataOf(
                    KEY_RECORDING_ID to recordingId,
                    KEY_FORCE to force,
                ),
            )
            // La trascrizione non deve svuotare la batteria di chi sta lavorando.
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(workName(recordingId))
            .build()
        runCatching {
            // In coda: l'ordine di arrivo decide, e la card segue il lavoro dal tag.
            WorkManager.getInstance(context.applicationContext).beginUniqueWork(
                LANE,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request,
            ).enqueue()
        }.onFailure { return false }
        return true
    }

    /**
     * Percorso automatico: parte solo col consenso acceso e con almeno 3 secondi di audio.
     * Il resto lo decide il worker, che ha in mano la riga vera del vault.
     */
    fun enqueueAuto(context: Context, recordingId: Long, durationMs: Long): Boolean {
        if (!TranscriptionPrefs.get(context).autoTranscribe) return false
        if (durationMs in 1 until TranscriptionSkipRules.MIN_DURATION_MS) return false
        return enqueue(context, recordingId, force = false)
    }

    fun enqueueModelDownload(context: Context): Boolean {
        val prefs = TranscriptionPrefs.get(context)
        val variant = if (prefs.maxQuality) {
            com.genoma.shiftrecorder.engine.transcription.WhisperModelStore.Variant.MEDIUM
        } else {
            com.genoma.shiftrecorder.engine.transcription.WhisperModelStore.Variant.SMALL
        }
        val request = OneTimeWorkRequestBuilder<WhisperModelWorker>()
            .setInputData(workDataOf(WhisperModelWorker.KEY_VARIANT to variant.id))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.UNMETERED)
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .addTag(TAG)
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                MODEL_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }.onFailure { return false }
        return true
    }

    /** Riprende le registrazioni rimaste senza motore, ad esempio dopo il download. */
    fun enqueuePending(context: Context): Int {
        val prefs = TranscriptionPrefs.get(context)
        val pending = prefs.pendingRecordingIds()
        if (pending.isEmpty()) return 0
        // Dopo un fallimento definitivo non si ritenta da soli a ogni avvio: il tap
        // dell'utente sulla card resta la strada per riprovare.
        val variant = if (prefs.maxQuality) {
            com.genoma.shiftrecorder.engine.transcription.WhisperModelStore.Variant.MEDIUM
        } else {
            com.genoma.shiftrecorder.engine.transcription.WhisperModelStore.Variant.SMALL
        }
        val modelMissing = !com.genoma.shiftrecorder.engine.transcription.WhisperModelStore
            .isInstalled(context.filesDir, variant)
        if (modelMissing && prefs.modelState == TranscriptionPrefs.MODEL_FAILED) return 0
        var queued = 0
        // Questa coda contiene solo registrazioni rimaste senza testo perche' mancava il motore:
        // il lavoro va rifatto anche se una riga vecchia di Vosk fosse rimasta nel vault.
        pending.forEach { recordingId ->
            if (enqueue(context, recordingId, force = true)) queued++
        }
        return queued
    }

    fun cancelAll(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelAllWorkByTag(TAG)
        }
    }
}
