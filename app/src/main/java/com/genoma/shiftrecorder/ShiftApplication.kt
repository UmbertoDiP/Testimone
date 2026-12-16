package com.genoma.shiftrecorder

import android.app.Application
import com.genoma.shiftrecorder.cleaner.StorageJanitorWorker
import com.genoma.shiftrecorder.cloud.CloudRuntime
import com.genoma.shiftrecorder.engine.transcription.PlaintextAudio
import com.genoma.shiftrecorder.engine.transcription.WhisperModelStore
import com.genoma.shiftrecorder.live.LiveCapture
import com.genoma.shiftrecorder.live.TurnoWatchdogWorker
import com.genoma.shiftrecorder.service.shift.ShiftForegroundService
import com.genoma.shiftrecorder.service.shift.ShiftRuntime
import com.genoma.shiftrecorder.transcription.TranscriptionPrefs
import com.genoma.shiftrecorder.transcription.TranscriptionScheduler
import com.genoma.shiftrecorder.ui.VaultPlaybackSession
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ShiftApplication : Application() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        VaultPlaybackSession.purgeOrphanedTempFiles(cacheDir)
        // Copie in chiaro rimaste da un processo morto a meta' trascrizione.
        PlaintextAudio.purge(cacheDir)
        // Il motore Vosk e' stato rimosso: il suo modello (~50 MB) non serve piu' a nessuno.
        runCatching { File(filesDir, "models/vosk-it").deleteRecursively() }
        // Lo stato del modello e' un fatto del disco, non un ricordo: se il file c'e', e' pronto.
        runCatching {
            val prefs = TranscriptionPrefs.get(this)
            val variant = if (prefs.maxQuality) {
                WhisperModelStore.Variant.MEDIUM
            } else {
                WhisperModelStore.Variant.SMALL
            }
            if (WhisperModelStore.isInstalled(filesDir, variant)) {
                prefs.modelState = TranscriptionPrefs.MODEL_READY
                prefs.modelProgress = 100
            }
        }
        TranscriptionScheduler.enqueuePending(this)
        ShiftRuntime.init(this)
        CloudRuntime.init(this)
        StorageJanitorWorker.schedule(this)
        TurnoWatchdogWorker.schedule(this)
        ShiftForegroundService.restoreIfNeeded(this)
        // All'apertura dell'app gli SMS gia' presenti entrano nel vault, una volta sola.
        scope.launch { LiveCapture.captureSms(this@ShiftApplication) }
    }
}
