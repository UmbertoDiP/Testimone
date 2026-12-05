package com.genoma.shiftrecorder.service.shift

/**
 * Decisione pura "posso innestare la cattura di una chiamata in entrata?".
 *
 * Il monitoraggio totale (R-888) vale SEMPRE: una chiamata in entrata (SIM o VoIP via notifica)
 * si registra anche con il turno FERMO. `shiftRunning` non e' un ingresso di questa decisione e
 * non deve mai tornarci: il turno resta la condizione della sola sessione libera/ambientale.
 *
 * Restano le difese reali:
 *  - PIN configurato (il telefono e' armato dal proprietario);
 *  - motore libero (`livePhase == IDLE`): una sessione libera in corso non si interrompe;
 *  - nessuna sessione gia' attiva (`activeSessionId == null`): due catture non si sovrappongono.
 *
 * Perche' "configurato" e non "sbloccato": la finestra di sblocco dura 30 minuti e ha fatto
 * perdere le chiamate in arrivo quando l'app era in background da tempo (misurato il
 * 2026-12-05 20:13: "chiamata in entrata non innestata: pin=false"). Il PIN resta la chiave
 * dell'interfaccia e delle sessioni manuali; la cattura delle chiamate in entrata deve essere
 * sempre pronta, perche' e' il motivo per cui l'app esiste.
 *
 * La policy dei contatti ([com.genoma.shiftrecorder.data.vault.RecordingGate]) resta un secondo
 * cancello applicato a valle, sul numero risolto.
 */
object CallCapturePolicy {

    fun canStart(
        engineIdle: Boolean,
        pinConfigured: Boolean,
        hasActiveSession: Boolean,
    ): Boolean = engineIdle && pinConfigured && !hasActiveSession
}
