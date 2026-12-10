package com.genoma.shiftrecorder.live

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Cattura le notifiche di WhatsApp (WhatsApp e WhatsApp Business): messaggi, gruppi e
 * chiamate perse entrano subito nel vault. Non si legge il database dell'app.
 */
class WaNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        // Avvisi di servizio (backup, aggiornamenti, "Controlla le nuove chat") non sono conversazioni.
        if (title.equals("WhatsApp", ignoreCase = true) && !text.contains(":")) return
        // Il titolo e' il contatto o il gruppo; per le notifiche di gruppo il mittente sta nel testo.
        val thread = title.ifBlank { text.substringBefore(':', "").trim() }
        val call = LiveKeys.isWhatsAppCall(text, notification.category)
        val outgoing = LiveKeys.isOutgoingCall(text)
        val at = if (sbn.postTime > 0L) sbn.postTime else System.currentTimeMillis()
        scope.launch {
            LiveCapture.captureWhatsApp(
                context = applicationContext,
                thread = thread,
                text = text,
                outgoing = outgoing,
                call = call,
                atMs = at,
            )
            LiveCapture.requestCloudSync(applicationContext)
        }
    }
}
