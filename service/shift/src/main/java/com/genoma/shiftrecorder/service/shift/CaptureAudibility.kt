package com.genoma.shiftrecorder.service.shift

import android.content.Context
import android.media.AudioManager

/**
 * Il sistema puo' mutare la nostra cattura: succede quando l'app registra in background senza il
 * tipo `FOREGROUND_SERVICE_MICROPHONE`, oppure quando la politica del produttore blocca il microfono
 * a schermo spento. Il file esce come AAC valido ma silenzioso: l'utente sente "non si sente" e non
 * sa perche'. Misurato il 2026-12-11 su questo telefono: tutte le sessioni risultavano `silenced`.
 *
 * Qui lo si legge dallo stato reale del sistema (`AudioRecordingConfiguration.isClientSilenced`)
 * invece di dedurlo: senza permessi privilegiati Android mostra solo le configurazioni dell'app.
 */
object CaptureAudibility {

    fun isSilenced(context: Context): Boolean {
        val manager = context.getSystemService(AudioManager::class.java) ?: return false
        val configs = runCatching { manager.activeRecordingConfigurations }
            .getOrDefault(emptyList())
        if (configs.isEmpty()) return false
        return configs.any { config -> runCatching { config.isClientSilenced }.getOrDefault(false) }
    }

    /** Nota da mettere nella riga del vault: l'utente deve sapere che l'audio e' muto per causa esterna. */
    fun note(silenced: Boolean): String? =
        if (silenced) "Audio mutato dal sistema (microfono in background)" else null
}