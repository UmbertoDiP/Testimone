package com.genoma.shiftrecorder.service.shift

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Servizio del turno: tiene viva la sessione in primo piano e offre le azioni rapide
 * (ambientale, termina turno). Il lavoro audio resta nel coordinatore.
 */
class ShiftForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "shift-foreground"
        private const val NOTIFICATION_ID = 4101

        const val ACTION_START = "com.genoma.shiftrecorder.action.START"
        const val ACTION_RESTORE = "com.genoma.shiftrecorder.action.RESTORE"
        const val ACTION_STOP = "com.genoma.shiftrecorder.action.STOP"
        const val ACTION_AMBIENT = "com.genoma.shiftrecorder.action.AMBIENT"
        const val ACTION_STOP_RECORDING = "com.genoma.shiftrecorder.action.STOP_RECORDING"
        const val ACTION_LIVE_START = "com.genoma.shiftrecorder.action.LIVE_START"
        const val ACTION_LIVE_STOP = "com.genoma.shiftrecorder.action.LIVE_STOP"
        const val EXTRA_TITLE = "live_title"

        private const val STATE_PREFS = "testimone_service_state"
        private const val KEY_TURNO = "turno"
        private const val KEY_AMBIENT = "ambient"

        @Volatile
        private var instance: ShiftForegroundService? = null

        private fun remember(context: Context, key: String, value: Boolean) {
            context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(key, value).apply()
        }

        /**
         * Al boot o dopo un aggiornamento: se il turno/l'ambiente erano attivi, ripartono
         * senza UI e senza PIN (l'utente li aveva gia' avviati).
         */
        fun restoreIfNeeded(context: Context) {
            if (instance != null) return
            val prefs = context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
            val app = context.applicationContext
            if (!prefs.contains(KEY_TURNO)) {
                // Prima configurazione: il telefono nasce con turno e ambiente sempre attivi.
                prefs.edit().putBoolean(KEY_TURNO, true).putBoolean(KEY_AMBIENT, true).apply()
            }
            if (prefs.getBoolean(KEY_TURNO, false)) {
                ContextCompat.startForegroundService(
                    app,
                    Intent(app, ShiftForegroundService::class.java).setAction(ACTION_RESTORE),
                )
            }
            if (prefs.getBoolean(KEY_AMBIENT, false)) {
                ambient(app)
            }
        }

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ShiftForegroundService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ShiftForegroundService::class.java).setAction(ACTION_STOP),
            )
        }

        fun ambient(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ShiftForegroundService::class.java).setAction(ACTION_AMBIENT),
            )
        }

        /** Registratore libero: conversazione dal vivo, salvata a parti nel vault. */
        fun live(context: Context, title: String) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ShiftForegroundService::class.java)
                    .setAction(ACTION_LIVE_START)
                    .putExtra(EXTRA_TITLE, title),
            )
        }

        fun stopLive(context: Context) {
            context.startService(
                Intent(context, ShiftForegroundService::class.java).setAction(ACTION_LIVE_STOP),
            )
        }

        fun update(text: String) {
            instance?.postNotification(text)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!ShiftRuntime.isInitialized) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP -> {
                remember(this, KEY_TURNO, false)
                remember(this, KEY_AMBIENT, false)
                ShiftRuntime.coordinator.stopShift()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_AMBIENT -> {
                remember(this, KEY_AMBIENT, true)
                startInForeground(includeMicrophone = true, text = "Registrazione ambientale")
                ShiftRuntime.coordinator.startAmbient()
            }

            ACTION_RESTORE -> {
                if (!ShiftRuntime.coordinator.startShift(restore = true)) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                startInForeground(includeMicrophone = false, text = "Turno attivo")
            }

            ACTION_STOP_RECORDING -> {
                ShiftRuntime.coordinator.stopActive()
                postNotification("In attesa di chiamate")
            }

            ACTION_LIVE_START -> {
                startInForeground(includeMicrophone = true, text = "Sessione libera")
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                if (!ShiftRuntime.coordinator.startLive(title)) {
                    if (!ShiftRuntime.coordinator.state.value.shiftRunning) {
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    postNotification("Turno attivo")
                }
            }

            ACTION_LIVE_STOP -> {
                ShiftRuntime.coordinator.stopActive()
                if (!ShiftRuntime.coordinator.state.value.shiftRunning) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                postNotification("Turno attivo")
            }

            else -> {
                // startForegroundService impone una notifica entro pochi secondi: la si
                // pubblica e la si toglie subito se il turno non puo' partire (PIN scaduto),
                // altrimenti l'utente vedrebbe "Turno attivo" senza alcun turno.
                remember(this, KEY_TURNO, true)
                if (!ShiftRuntime.coordinator.startShift()) {
                    startInForeground(includeMicrophone = false, text = "Turno non avviato")
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                startInForeground(includeMicrophone = false, text = "Turno attivo")
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    private fun startInForeground(includeMicrophone: Boolean, text: String) {
        val type = foregroundType(includeMicrophone)
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(text), type)
        }
    }

    private fun foregroundType(includeMicrophone: Boolean): Int {
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        if (includeMicrophone) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        }
        return type
    }

    private fun postNotification(text: String) {
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(text))
        }
    }

    private fun buildNotification(text: String): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shift)
            .setContentTitle(getString(R.string.shift_notification_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            builder.setContentIntent(
                PendingIntent.getActivity(this, 1, launch, PendingIntent.FLAG_IMMUTABLE),
            )
        }

        builder.addAction(
            0,
            getString(R.string.shift_action_ambient),
            serviceIntent(ACTION_AMBIENT, 2),
        )
        builder.addAction(
            0,
            getString(R.string.shift_action_stop_recording),
            serviceIntent(ACTION_STOP_RECORDING, 3),
        )
        builder.addAction(
            0,
            getString(R.string.shift_action_stop),
            serviceIntent(ACTION_STOP, 4),
        )

        return builder.build()
    }

    private fun serviceIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, ShiftForegroundService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE,
        )

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.shift_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.shift_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }
}
