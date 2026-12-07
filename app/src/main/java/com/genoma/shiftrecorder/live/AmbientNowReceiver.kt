package com.genoma.shiftrecorder.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.genoma.shiftrecorder.service.shift.ShiftForegroundService
import com.genoma.shiftrecorder.service.shift.ShiftRuntime

/**
 * Avvio dell'ambient da shell (ADB), senza aprire l'interfaccia e senza sbloccare il
 * telefono. Serve quando il device e' bloccato e il turno deve restare in registrazione.
 *
 * Protetto dal permesso DUMP (solo shell/root) e dal PIN dell'app passato come extra:
 * un PIN errato non avvia nulla.
 */
class AmbientNowReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION = "com.genoma.shiftrecorder.action.AMBIENT_START"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION) return
        val pin = intent.getStringExtra("pin") ?: return
        val app = context.applicationContext
        ShiftForegroundService.restoreIfNeeded(app)
        val ok = runCatching { ShiftRuntime.coordinator.startAmbientWithPin(pin) }
            .getOrDefault(false)
        android.util.Log.i("ShiftCoordinator", "ambient su richiesta: avviato=$ok")
    }
}
