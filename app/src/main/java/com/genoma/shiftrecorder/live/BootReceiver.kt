package com.genoma.shiftrecorder.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.genoma.shiftrecorder.cloud.CloudBackupScheduler
import com.genoma.shiftrecorder.service.shift.ShiftForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Dopo un riavvio (o un aggiornamento) riarma backup, turno e registrazione ambientale. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        CloudBackupScheduler.schedule(app)
        TurnoWatchdogWorker.schedule(app)
        ShiftForegroundService.restoreIfNeeded(app)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                LiveCapture.captureSms(app)
                LiveCapture.requestCloudSync(app, force = true)
            } finally {
                pending.finish()
            }
        }
    }
}
