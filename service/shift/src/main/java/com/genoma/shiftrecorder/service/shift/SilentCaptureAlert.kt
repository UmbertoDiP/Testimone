package com.genoma.shiftrecorder.service.shift

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * Avviso durante una chiamata registrata senza audio.
 *
 * Da Android 14 il sistema muta il microfono delle app di terze parti mentre la chiamata e' attiva
 * (misurato il 2026-12-12: file da 0:29 con tutti i campioni a zero). L'unica via che funziona senza
 * root e' il vivavoce: il microfono sente la voce dell'altra persona. Se non lo si dice durante la
 * chiamata, l'utente scopre il problema a registrazione finita, quando non puo' piu' rimediare.
 */
object SilentCaptureAlert {

    private const val CHANNEL_ID = "shift-foreground"
    private const val NOTIFICATION_ID = 4201

    fun speakerphoneHint(context: Context) {
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = PendingIntent.getActivity(
            context,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shift)
            .setContentTitle("Chiamata registrata senza audio")
            .setContentText("Android blocca il microfono durante la chiamata: metti il vivavoce per sentire entrambe le voci.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Android blocca il microfono delle app durante la chiamata: la registrazione salva chi, " +
                        "quando e durata ma non le voci. Metti la chiamata in vivavoce: cosi il microfono " +
                        "sente anche l'altra persona.",
                ),
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }
}
