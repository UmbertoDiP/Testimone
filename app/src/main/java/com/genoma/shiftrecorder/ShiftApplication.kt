package com.genoma.shiftrecorder

import android.app.Application
import com.genoma.shiftrecorder.cleaner.StorageJanitorWorker
import com.genoma.shiftrecorder.cloud.CloudRuntime
import com.genoma.shiftrecorder.live.LiveCapture
import com.genoma.shiftrecorder.live.TurnoWatchdogWorker
import com.genoma.shiftrecorder.service.shift.ShiftForegroundService
import com.genoma.shiftrecorder.service.shift.ShiftRuntime
import com.genoma.shiftrecorder.ui.VaultPlaybackSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ShiftApplication : Application() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        VaultPlaybackSession.purgeOrphanedTempFiles(cacheDir)
        ShiftRuntime.init(this)
        CloudRuntime.init(this)
        StorageJanitorWorker.schedule(this)
        TurnoWatchdogWorker.schedule(this)
        ShiftForegroundService.restoreIfNeeded(this)
        // All'apertura dell'app gli SMS gia' presenti entrano nel vault, una volta sola.
        scope.launch { LiveCapture.captureSms(this@ShiftApplication) }
    }
}
