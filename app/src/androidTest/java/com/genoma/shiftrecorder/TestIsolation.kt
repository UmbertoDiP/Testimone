package com.genoma.shiftrecorder

import android.content.Context
import com.genoma.shiftrecorder.service.shift.ShiftForegroundService
import com.genoma.shiftrecorder.service.shift.ShiftMode
import com.genoma.shiftrecorder.service.shift.ShiftRuntime

/**
 * Isolamento fra classi di test strumentati.
 *
 * Perche' esiste: l'orchestrator isola il PROCESSO di test, non lo stato dell'app. Preferenze
 * (`shift-pin`), turno e catture vivono nel processo dell'app e sopravvivono da una classe alla
 * successiva: senza questo reset una classe che accende il PIN faceva fallire le successive
 * ("8 rossi in suite, tutti verdi se eseguiti da soli", misurato 2026-12-10).
 */
object TestIsolation {

    /** Riporta l'app allo stato di default: nessun turno, nessuna cattura, PIN spento. */
    fun reset(context: Context) {
        runCatching { ShiftRuntime.coordinator.stopActive() }
        runCatching { ShiftRuntime.coordinator.stopShift() }
        runCatching { ShiftForegroundService.stop(context) }
        runCatching {
            ShiftRuntime.pinGate.setRequired(false)
            ShiftRuntime.pinGate.lock()
        }
        // La modalita' e' stato condiviso come il PIN: una classe che accende il "sempre attivo"
        // non deve lasciare il servizio acceso alle successive.
        runCatching {
            ShiftRuntime.settings.setMode(ShiftMode.SHIFT)
            ShiftRuntime.settings.setAlwaysOnPaused(false)
        }
        runCatching { ShiftRuntime.coordinator.refresh() }
        // I motori chiudono il file in modo asincrono: si aspetta, senza inventare un'attesa infinita.
        val deadline = System.currentTimeMillis() + 8_000
        while (System.currentTimeMillis() < deadline && ShiftRuntime.engines.state.value.active) {
            Thread.sleep(200)
        }
    }
}
