package com.genoma.shiftrecorder

import android.app.Application
import com.genoma.shiftrecorder.cleaner.StorageJanitorWorker
import com.genoma.shiftrecorder.cloud.CloudRuntime
import com.genoma.shiftrecorder.service.shift.ShiftRuntime

class ShiftApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        ShiftRuntime.init(this)
        CloudRuntime.init(this)
        StorageJanitorWorker.schedule(this)
    }
}
