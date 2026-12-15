package com.genoma.shiftrecorder.transcription

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.genoma.shiftrecorder.data.vault.TranscriptDao
import com.genoma.shiftrecorder.data.vault.TranscriptEntity
import com.genoma.shiftrecorder.data.vault.TranscriptReason
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.engine.transcription.PlaintextAudio
import com.genoma.shiftrecorder.engine.transcription.TranscriptQuality
import com.genoma.shiftrecorder.engine.transcription.TranscriptRows
import com.genoma.shiftrecorder.engine.transcription.TranscriptionPolicy
import com.genoma.shiftrecorder.engine.transcription.VoskTranscriber
import com.genoma.shiftrecorder.engine.transcription.WhisperModelStore
import com.genoma.shiftrecorder.engine.transcription.WhisperTranscriber
import com.genoma.shiftrecorder.summary.SummaryScheduler
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Trascrive una registrazione del vault: copia decifrata in cache, motore on-device, riga in
 * `transcripts`, copia cancellata. Se nessun motore e' pronto non fallisce: mette la
 * registrazione in attesa e accoda il download del modello.
 */
class TranscriptionWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val recordingId = inputData.getLong(TranscriptionScheduler.KEY_RECORDING_ID, -1L)
        if (recordingId <= 0L) return Result.failure()
        val forced = inputData.getBoolean(TranscriptionScheduler.KEY_FORCE, false)

        val database = VaultDatabase.get(applicationContext)
        val record = database.recordingDao().byId(recordingId) ?: return Result.success()
        val dao = database.transcriptDao()
        val existing = dao.byRecording(recordingId)
        val prefs = TranscriptionPrefs.get(applicationContext)

        val decision = TranscriptionSkipRules.decide(
            existing = existing,
            durationMs = record.durationMs,
            autoEnabled = prefs.autoTranscribe,
            forced = forced,
        )
        if (decision is TranscriptionSkipRules.Decision.Skip) {
            // Un audio troppo corto lo diciamo all'utente, ma solo quando l'ha chiesto lui.
            if (existing == null && decision.reason == TranscriptReason.TOO_SHORT_AUDIO && forced) {
                write(dao, null, TranscriptRows.fromSkip(recordingId, decision.reason, record.durationMs))
            }
            return Result.success()
        }

        val source = File(record.filePath)
        if (!source.exists() || source.length() <= 0L) {
            write(
                dao,
                existing,
                TranscriptRows.fromFailure(
                    recordingId = recordingId,
                    engine = "",
                    modelVersion = "",
                    reason = TranscriptReason.ENGINE_FAILED,
                    durationMs = record.durationMs,
                ),
            )
            return Result.success()
        }

        var plaintext: File? = null
        return try {
            // Da qui in poi il lavoro e' lungo (decifratura, whisper): senza foreground
            // JobScheduler lo fermerebbe a 10 minuti e ripartirebbe sempre da capo.
            enterForeground(0)
            setPhase(TranscriptionScheduler.PHASE_PREPARING, 0)
            plaintext = withContext(Dispatchers.IO) {
                PlaintextAudio.copy(source, applicationContext.cacheDir)
            }
            // Motore primario whisper.cpp (modello piccolo, o medio se l'utente chiede qualita'
            // massima); Vosk resta come riserva gia' installata. 2026-12-15.
            val variant = if (prefs.maxQuality) WhisperModelStore.Variant.MEDIUM else WhisperModelStore.Variant.SMALL
            // Il modello e' il motore: finche' non c'e', la registrazione aspetta il download
            // invece di accontentarsi di Vosk (che sul dialogo vero sbagliava una parola su tre).
            // Solo un download fallito in modo definitivo fa scattare la riserva.
            if (!WhisperModelStore.isInstalled(applicationContext.filesDir, variant)) {
                prefs.addPending(recordingId)
                if (prefs.modelState != TranscriptionPrefs.MODEL_FAILED) {
                    TranscriptionScheduler.enqueueModelDownload(applicationContext)
                    return Result.success()
                }
            }
            val policy = TranscriptionPolicy.whisperFirst(
                whisper = WhisperTranscriber(
                    filesDir = applicationContext.filesDir,
                    variantProvider = { variant },
                    cacheDir = applicationContext.cacheDir,
                ),
                vosk = VoskTranscriber(applicationContext.filesDir),
                timeoutMs = TranscriptionPolicy.timeoutFor(
                    record.durationMs,
                    if (variant == WhisperModelStore.Variant.MEDIUM) 8 else 3,
                ),
            )
            when (val outcome = policy.transcribe(plaintext) { progress -> reportProgress(progress) }) {
                is TranscriptionPolicy.Outcome.Completed -> {
                    val verdict = TranscriptQuality.evaluate(
                        text = outcome.text,
                        durationMs = record.durationMs,
                        peak = outcome.peak,
                        meanConfidence = outcome.meanConfidence,
                    )
                    val row = TranscriptRows.fromSuccess(
                        recordingId = recordingId,
                        engine = outcome.engine,
                        modelVersion = outcome.modelVersion,
                        text = outcome.text,
                        meanConfidence = outcome.meanConfidence,
                        durationMs = record.durationMs,
                        verdict = verdict,
                    )
                    write(dao, existing, row)
                    prefs.removePending(recordingId)
                    // Solo una trascrizione pubblicabile ha un testo di cui vale la pena il riassunto.
                    if (row.isReady) SummaryScheduler.enqueue(applicationContext, recordingId)
                    Result.success()
                }

                is TranscriptionPolicy.Outcome.NeedModel -> {
                    // Nessun motore adesso: non e' un errore, e' un download da fare.
                    prefs.addPending(recordingId)
                    TranscriptionScheduler.enqueueModelDownload(applicationContext)
                    Result.success()
                }

                is TranscriptionPolicy.Outcome.Failed -> retryOrGiveUp(dao, existing, recordingId, record.durationMs, outcome.reasons)
            }
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (t: Throwable) {
            retryOrGiveUp(dao, existing, recordingId, record.durationMs, listOf(t.message.orEmpty()))
        } finally {
            PlaintextAudio.wipe(plaintext)
        }
    }

    /** Backoff esponenziale di WorkManager; dopo [MAX_ATTEMPTS] il verdetto lo scriviamo noi. */
    private suspend fun retryOrGiveUp(
        dao: TranscriptDao,
        existing: TranscriptEntity?,
        recordingId: Long,
        durationMs: Long,
        reasons: List<String>,
    ): Result {
        if (runAttemptCount < MAX_ATTEMPTS) return Result.retry()
        android.util.Log.w(
            TAG,
            "trascrizione ${recordingId} arresa dopo $MAX_ATTEMPTS tentativi: " +
                reasons.filter { it.isNotBlank() }.joinToString(" | "),
        )
        write(
            dao,
            existing,
            TranscriptRows.fromFailure(
                recordingId = recordingId,
                engine = "",
                modelVersion = "",
                reason = TranscriptReason.ENGINE_FAILED,
                durationMs = durationMs,
            ),
        )
        return Result.success()
    }

    private suspend fun write(dao: TranscriptDao, previous: TranscriptEntity?, row: TranscriptEntity) {
        if (previous != null) {
            dao.update(
                id = previous.id,
                text = row.text,
                engine = row.engine,
                modelVersion = row.modelVersion,
                meanConfidence = row.meanConfidence,
                durationMs = row.durationMs,
                status = row.status,
                reason = row.reason,
                createdAtEpochMs = row.createdAtEpochMs,
            )
        } else {
            dao.upsert(row)
        }
    }

    private suspend fun setPhase(phase: String, percent: Int) {
        runCatching {
            setProgress(
                workDataOf(
                    TranscriptionScheduler.KEY_PHASE to phase,
                    TranscriptionScheduler.KEY_PROGRESS to percent,
                ),
            )
        }
        if (phase == TranscriptionScheduler.PHASE_TRANSCRIBING) enterForeground(percent)
    }

    /** Il servizio in foreground e' quello che tiene vivo il calcolo oltre il limite del job. */
    private suspend fun enterForeground(percent: Int) {
        runCatching {
            val notification = TranscriptionNotifications.foreground(
                applicationContext,
                applicationContext.getString(com.genoma.shiftrecorder.R.string.transcribe_running),
                percent,
            )
            // Da Android 14 il tipo va dichiarato qui oltre che nel manifest, altrimenti il
            // sistema rifiuta il servizio con InvalidForegroundServiceTypeException.
            val info = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                androidx.work.ForegroundInfo(
                    FOREGROUND_ID,
                    notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                androidx.work.ForegroundInfo(FOREGROUND_ID, notification)
            }
            setForeground(info)
        }
    }

    private var lastReported = -1

    private suspend fun reportProgress(progress: Float) {
        val percent = (progress.coerceIn(0f, 1f) * 100f).toInt()
        // Un aggiornamento ogni 5 punti: WorkManager non serve a disegnare un contachilometri.
        if (percent < lastReported + 5 && percent < 100) return
        lastReported = percent
        setPhase(TranscriptionScheduler.PHASE_TRANSCRIBING, percent)
    }

    companion object {
        const val MAX_ATTEMPTS = 3
        private const val FOREGROUND_ID = 7102
        private const val TAG = "TranscriptionWorker"
    }
}
