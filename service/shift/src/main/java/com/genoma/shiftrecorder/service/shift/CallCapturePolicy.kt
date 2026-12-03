package com.genoma.shiftrecorder.service.shift

/**
 * Decisione pura "posso innestare la cattura di una chiamata in entrata?".
 *
 * Il monitoraggio totale (R-888) vale SEMPRE: una chiamata in entrata (SIM o VoIP via notifica)
 * si registra anche con il turno FERMO. `shiftRunning` non e' un ingresso di questa decisione e
 * non deve mai tornarci: il turno resta la condizione della sola sessione libera/ambientale.
 *
 * Restano le difese reali:
 *  - PIN sbloccato (senza, non si apre il microfono);
 *  - motore libero (`livePhase == IDLE`): una sessione libera in corso non si interrompe;
 *  - nessuna sessione gia' attiva (`activeSessionId == null`): due catture non si sovrappongono.
 *
 * La policy dei contatti ([com.genoma.shiftrecorder.data.vault.RecordingGate]) resta un secondo
 * cancello applicato a valle, sul numero risolto.
 */
object CallCapturePolicy {

    fun canStart(
        engineIdle: Boolean,
        pinUnlocked: Boolean,
        hasActiveSession: Boolean,
    ): Boolean = engineIdle && pinUnlocked && !hasActiveSession
}
