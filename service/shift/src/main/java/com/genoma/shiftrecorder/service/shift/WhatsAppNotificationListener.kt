package com.genoma.shiftrecorder.service.shift

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Rileva le chiamate VoIP (WhatsApp, WhatsApp Business, Telegram) dalla notifica di
 * chiamata. E' un segnale di stato: l'audio arriva dal motore selezionato, non da qui.
 */
class WhatsAppNotificationListener : NotificationListenerService() {

    companion object {
        private val VOIP_PACKAGES = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "org.telegram.plus",
        )
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        if (ShiftRuntime.isInitialized) {
            ShiftRuntime.signals.setNotificationAccess(true)
            ShiftRuntime.coordinator.refresh()
        }
    }

    override fun onListenerDisconnected() {
        if (ShiftRuntime.isInitialized) {
            ShiftRuntime.signals.setNotificationAccess(false)
            ShiftRuntime.signals.setVoip(false, null)
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        if (sbn.packageName !in VOIP_PACKAGES) return
        if (!ShiftRuntime.isInitialized) return
        if (looksLikeCall(notification)) {
            // Il titolo della notifica e' il contatto (o il gruppo): e' l'unico nome disponibile.
            ShiftRuntime.signals.setVoip(true, sbn.packageName, callerTitle(notification))
            ShiftRuntime.coordinator.onVoipChanged(true)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val packageName = sbn?.packageName ?: return
        if (packageName !in VOIP_PACKAGES) return
        if (!ShiftRuntime.isInitialized) return
        if (looksLikeCall(sbn.notification)) {
            ShiftRuntime.signals.setVoip(false, null)
            ShiftRuntime.coordinator.onVoipChanged(false)
        }
    }

    private fun looksLikeCall(notification: Notification): Boolean {
        if (notification.category == Notification.CATEGORY_CALL) return true
        val ongoing = notification.flags and Notification.FLAG_ONGOING_EVENT != 0
        val hangUpAction = notification.actions?.any { action ->
            val label = action.title?.toString()?.lowercase().orEmpty()
            label.contains("riaggancia") || label.contains("hang") || label.contains("termina")
        } ?: false
        return ongoing && hangUpAction
    }

    /** Contatto o gruppo scritto nella notifica di chiamata: null se il sistema non lo espone. */
    private fun callerTitle(notification: Notification): String? =
        runCatching {
            notification.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
        }.getOrNull()?.takeIf { it.isNotEmpty() }
}
