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
        const val ACTION_ALWAYS_ON = "com.genoma.shiftrecorder.action.ALWAYS_ON"
        const val ACTION_ALWAYS_PAUSE = "com.genoma.shiftrecorder.action.ALWAYS_PAUSE"
        const val ACTION_AMBIENT = "com.genoma.shiftrecorder.action.AMBIENT"
        const val ACTION_STOP_RECORDING = "com.genoma.shiftrecorder.action.STOP_RECORDING"
        const val ACTION_LIVE_START = "com.genoma.shiftrecorder.action.LIVE_START"
        const val ACTION_LIVE_STOP = "com.genoma.shiftrecorder.action.LIVE_STOP"
        const val ACTION_UPGRADE_MIC = "com.genoma.shiftrecorder.action.UPGRADE_MIC"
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
         * Al boot o dopo un aggiornamento la modalita' decide da sola:
         *  - "sempre attivo" riparte (salvo pausa) senza aprire l'interfaccia;
         *  - "a turno" riparte solo se il turno era rimasto in corso.
         * Nessun default implicito: un telefono nuovo NON registra da solo.
         */
        fun restoreIfNeeded(context: Context) {
            if (instance != null) return
            val prefs = context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
            val app = context.applicationContext
            val settings = ShiftSettings(app)
            val mode = settings.mode()
            val turnWasRunning = prefs.getBoolean(KEY_TURNO, false)
            if (ShiftModePolicy.bootStartsService(mode, settings.alwaysOnPaused(), turnWasRunning)) {
                val action = if (mode == ShiftMode.ALWAYS_ON) ACTION_ALWAYS_ON else ACTION_RESTORE
                // Android 12+ puo' negare l'avvio in primo piano da background: si dichiara nel log,
                // non si fa crashare il boot receiver (il watchdog ritenta).
                runCatching {
                    ContextCompat.startForegroundService(
                        app,
                        Intent(app, ShiftForegroundService::class.java).setAction(action),
                    )
                }.onFailure {
                    android.util.Log.w("ShiftService", "ripristino rifiutato da Android: ${it.message}")
                }
            }
            if (prefs.getBoolean(KEY_AMBIENT, false)) {
                ambient(app)
            }
        }

        fun startAlwaysOn(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ShiftForegroundService::class.java).setAction(ACTION_ALWAYS_ON),
            )
        }

        /** Pausa: ferma servizio e cattura, la modalita' resta "sempre attivo" (riprendibile). */
        fun pauseAlwaysOn(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, ShiftForegroundService::class.java).setAction(ACTION_ALWAYS_PAUSE),
                )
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

        /**
         * Spegne la memoria dell'ambient. Senza questa riga il ripristino (aggiornamento, riavvio)
         * riaccendeva la registrazione ambientale da sola: il motore restava occupato e le chiamate
         * in entrata non si registravano piu' (misurato il 2026-12-10, due chiamate perse).
         */
        fun forgetAmbient(context: Context) {
            context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_AMBIENT, false).apply()
        }

        /**
         * Riallinea il tipo MICROFONO del servizio quando l'app torna in primo piano.
         * Da background Android 14+ puo' rifiutarlo: senza quel tipo il registratore viene mutato
         * dal sistema e l'audio esce silenzioso (misurato 2026-12-11 su tutte le sessioni).
         */
        fun upgradeMicrophone(context: Context) {
            if (instance == null) return
            runCatching {
                context.startService(
                    Intent(context, ShiftForegroundService::class.java).setAction(ACTION_UPGRADE_MIC),
                )
            }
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
            ACTION_ALWAYS_ON -> {
                val settings = ShiftSettings(this)
                settings.setAlwaysOnPaused(false)
                remember(this, KEY_TURNO, false)
                startInForeground(includeMicrophone = false, text = getString(R.string.shift_mode_always))
                ShiftRuntime.coordinator.refresh()
            }

            ACTION_ALWAYS_PAUSE -> {
                val settings = ShiftSettings(this)
                // La pausa vale solo dentro "sempre attivo": non deve spegnere il ripristino del turno.
                if (settings.mode() == ShiftMode.ALWAYS_ON) settings.setAlwaysOnPaused(true)
                remember(this, KEY_TURNO, false)
                forgetAmbient(this)
                ShiftRuntime.coordinator.stopActive()
                ShiftRuntime.coordinator.refresh()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_STOP -> {
                // In "sempre attivo" il comando della notifica mette in pausa (la modalita' resta);
                // in "a turno" termina davvero il turno, come prima.
                if (ShiftSettings(this).mode() == ShiftMode.ALWAYS_ON) {
                    ShiftSettings(this).setAlwaysOnPaused(true)
                }
                remember(this, KEY_TURNO, false)
                forgetAmbient(this)
                ShiftRuntime.coordinator.stopShift()
                ShiftRuntime.coordinator.refresh()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_AMBIENT -> {
                // Il tipo MICROFONO e' quello che tiene sbloccata la cattura in background: senza,
                // Android muta il registratore e il file esce silenzioso (misurato 2026-12-11:
                // tutte le nostre sessioni risultavano "silenced" a schermo spento).
                remember(this, KEY_AMBIENT, true)
                val micOk = startInForeground(includeMicrophone = true, text = "Registrazione ambientale")
                if (!micOk) {
                    postNotification("Microfono bloccato dal sistema: apri Testimone")
                    return START_STICKY
                }
                ShiftRuntime.coordinator.startAmbient()
            }

            ACTION_RESTORE -> {
                if (!ShiftRuntime.coordinator.startShift(restore = true)) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                // Anche il turno registra: si chiede il tipo MICROFONO. Da background Android 14+
                // puo' rifiutarlo; in quel caso la notifica lo dice e l'app lo riprende quando
                // viene aperta (ACTION_UPGRADE_MIC).
                if (!startInForeground(includeMicrophone = true, text = "Turno attivo")) {
                    postNotification("Microfono bloccato dal sistema: apri Testimone")
                }
            }

            ACTION_UPGRADE_MIC -> {
                // L'app e' in primo piano: qui il tipo MICROFONO si puo' ottenere davvero.
                val text = if (alwaysOnMode()) getString(R.string.shift_mode_always) else "Turno attivo"
                val micOk = startInForeground(includeMicrophone = true, text = text)
                if (micOk) {
                    android.util.Log.i("ShiftService", "tipo MICROFONO acquisito con l'app aperta")
                    if (ambientWanted()) ShiftRuntime.coordinator.startAmbient()
                }
            }

            ACTION_STOP_RECORDING -> {
                // Fermare la registrazione spegne anche la memoria dell'ambient.
                forgetAmbient(this)
                ShiftRuntime.coordinator.stopActive()
                postNotification("In attesa di chiamate")
            }

            ACTION_LIVE_START -> {
                startInForeground(includeMicrophone = true, text = "Sessione libera")
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                if (!ShiftRuntime.coordinator.startLive(title)) {
                    if (!ShiftRuntime.coordinator.state.value.shiftRunning && !alwaysOnMode()) {
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    postNotification(if (alwaysOnMode()) getString(R.string.shift_mode_always) else "Turno attivo")
                }
            }

            ACTION_LIVE_STOP -> {
                ShiftRuntime.coordinator.stopActive()
                // In "sempre attivo" la fine di una sessione libera non deve spegnere il servizio.
                if (!ShiftRuntime.coordinator.state.value.shiftRunning && !alwaysOnMode()) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                postNotification(if (alwaysOnMode()) getString(R.string.shift_mode_always) else "Turno attivo")
            }

            else -> {
                // startForegroundService impone una notifica entro pochi secondi: la si
                // pubblica e la si toglie subito se il turno non puo' partire (PIN scaduto),
                // altrimenti l'utente vedrebbe "Turno attivo" senza alcun turno.
                if (ShiftSettings(this).mode() == ShiftMode.ALWAYS_ON) {
                    // In "sempre attivo" avviare significa riprendere, non aprire un turno.
                    ShiftSettings(this).setAlwaysOnPaused(false)
                    remember(this, KEY_TURNO, false)
                    startInForeground(includeMicrophone = false, text = getString(R.string.shift_mode_always))
                    ShiftRuntime.coordinator.refresh()
                    return START_STICKY
                }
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

    private fun alwaysOnMode(): Boolean = ShiftSettings(this).mode() == ShiftMode.ALWAYS_ON

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    private fun startInForeground(includeMicrophone: Boolean, text: String): Boolean {
        // Con il microfono richiesto si prova PRIMA il tipo completo: e' quello che sblocca la
        // cattura in background. Se Android lo rifiuta si resta vivi con gli altri tipi, ma senza
        // fingere che la registrazione sia udibile.
        if (includeMicrophone) {
            val micOk = runCatching {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    buildNotification(text),
                    foregroundType(includeMicrophone = true),
                )
            }.isSuccess
            if (micOk) return true
            android.util.Log.w(
                "ShiftService",
                "tipo MICROFONO rifiutato da Android: la cattura verrebbe mutata dal sistema",
            )
        }
        runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(text),
                foregroundType(includeMicrophone = false),
            )
        }
        // Quando il microfono non era richiesto non c'e' nulla da segnalare: il servizio e' su.
        return !includeMicrophone
    }

    /** L'ambient e' "voluto" (l'utente l'ha acceso) e non e' ancora partito. */
    private fun ambientWanted(): Boolean =
        getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_AMBIENT, false)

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
        val alwaysOn = ShiftSettings(this).mode() == ShiftMode.ALWAYS_ON
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shift)
            .setContentTitle(
                getString(if (alwaysOn) R.string.shift_mode_always else R.string.shift_notification_title),
            )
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
            getString(if (alwaysOn) R.string.shift_action_pause else R.string.shift_action_stop),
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
