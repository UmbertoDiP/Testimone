package com.genoma.shiftrecorder.cloud

import android.content.Context
import com.genoma.shiftrecorder.service.shift.ShiftRuntime

/**
 * Composizione del cloud lato app. Nessun lavoro parte da qui: si crea il
 * coordinatore e si registra il lavoro periodico (che resta inerte senza consenso).
 */
object CloudRuntime {

    lateinit var coordinator: CloudBackupCoordinator
        private set

    fun init(context: Context) {
        if (::coordinator.isInitialized) return
        synchronized(this) {
            if (::coordinator.isInitialized) return
            coordinator = CloudBackupCoordinator(context.applicationContext, ShiftRuntime.vault)
            CloudBackupScheduler.schedule(context.applicationContext)
        }
    }
}
