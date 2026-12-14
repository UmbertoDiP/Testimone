package com.genoma.shiftrecorder.transcription

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.genoma.shiftrecorder.R

/**
 * Progresso del download del modello. La notifica e' un di piu': se l'utente non ha dato il
 * permesso, il download va avanti lo stesso e la percentuale resta visibile nella schermata
 * della trascrizione.
 */
object TranscriptionNotifications {

    const val CHANNEL_ID = "transcription"
    private const val NOTIFICATION_ID = 7101

    fun progress(context: Context, percent: Int) {
        post(
            context = context,
            title = context.getString(R.string.transcribe_model_channel),
            text = context.getString(R.string.transcribe_model_downloading, percent.coerceIn(0, 100)),
            ongoing = true,
            indeterminate = false,
            percent = percent,
            icon = android.R.drawable.stat_sys_download,
        )
    }

    fun ready(context: Context) {
        post(
            context = context,
            title = context.getString(R.string.transcribe_model_channel),
            text = context.getString(R.string.transcribe_model_ready),
            ongoing = false,
            indeterminate = false,
            percent = 100,
            icon = android.R.drawable.stat_sys_download_done,
        )
    }

    fun failed(context: Context) {
        post(
            context = context,
            title = context.getString(R.string.transcribe_model_channel),
            text = context.getString(R.string.transcribe_model_failed),
            ongoing = false,
            indeterminate = false,
            percent = 0,
            icon = android.R.drawable.stat_notify_error,
        )
    }

    private fun post(
        context: Context,
        title: String,
        text: String,
        ongoing: Boolean,
        indeterminate: Boolean,
        percent: Int,
        icon: Int,
    ) {
        if (!canNotify(context)) return
        ensureChannel(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (indeterminate) {
            builder.setProgress(0, 0, true)
        } else if (ongoing) {
            builder.setProgress(100, percent, false)
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.transcribe_model_channel),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
