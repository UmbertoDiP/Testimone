package com.genoma.shiftrecorder.service.shift

import android.content.pm.ServiceInfo
import android.os.Build

/**
 * Tipi di foreground service ammessi per la cattura del turno.
 *
 * `DATA_SYNC` e' deliberatamente escluso: da Android 15 quel tipo ha un tetto di 6 ore cumulative
 * ogni 24 e allo scadere il sistema ferma il servizio e uccide l'app
 * (`ForegroundServiceDidNotStopInTimeException`) anche con la registrazione in corso. Il servizio
 * non fa sync di rete (quello sta in WorkManager): chiedere `DATA_SYNC` era un tipo in piu' con un
 * limite in piu' e nessun beneficio.
 */
object ForegroundTypePolicy {
    fun types(includeMicrophone: Boolean, sdkInt: Int = Build.VERSION.SDK_INT): Int {
        var type = 0
        if (includeMicrophone) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        }
        return type
    }
}
