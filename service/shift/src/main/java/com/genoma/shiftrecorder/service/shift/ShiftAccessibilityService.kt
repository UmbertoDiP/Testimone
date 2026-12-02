package com.genoma.shiftrecorder.service.shift

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Engine A - ingresso eventi.
 *
 * Non legge il contenuto dello schermo ne' il testo delle notifiche: osserva solo quale
 * pacchetto va in primo piano, per corroborare la presenza dell'interfaccia di chiamata
 * (Telefono, WhatsApp) quando il segmento audio va annotato. La cattura audio non passa
 * da qui.
 */
class ShiftAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (ShiftRuntime.isInitialized) {
            ShiftRuntime.signals.setAccessibilityConnected(true)
            ShiftRuntime.coordinator.refresh()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val current = event ?: return
        if (current.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = current.packageName?.toString() ?: return
        if (ShiftRuntime.isInitialized) {
            ShiftRuntime.signals.setForegroundPackage(packageName)
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        if (ShiftRuntime.isInitialized) {
            ShiftRuntime.signals.setAccessibilityConnected(false)
        }
        return super.onUnbind(intent)
    }
}
