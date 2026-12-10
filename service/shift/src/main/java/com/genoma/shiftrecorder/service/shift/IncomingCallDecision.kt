package com.genoma.shiftrecorder.service.shift

/**
 * Cosa fare quando squilla una chiamata in entrata.
 *
 * Il difetto misurato il 2026-12-10: con una registrazione ambientale in corso il motore audio
 * non e' libero, quindi la chiamata non si innesta. Il ramo che metteva in pausa l'ambient era
 * protetto da `pinGate.isActive()`, cioe' girava SOLO con il PIN acceso; con il PIN spento
 * (default di prodotto) la chiamata veniva scartata in silenzio, senza alcuna riga d'errore.
 *
 * La decisione e' pura (nessuna dipendenza Android): la scelta si puo' provare senza telefono.
 */
sealed interface IncomingCallDecision {

    /** Motore libero: la chiamata parte subito. */
    data object Capture : IncomingCallDecision

    /** Ambient in corso: si chiude l'ambient, si registra la chiamata e poi l'ambient riprende. */
    data object PauseAmbientThenCapture : IncomingCallDecision

    /** Non si registra: il motivo e' scritto e mostrato, mai taciuto. */
    data class Skip(val reason: String) : IncomingCallDecision
}

object IncomingCallPolicy {

    fun decide(
        canStart: Boolean,
        ambientPausable: Boolean,
        pinBlocked: Boolean,
        liveRunning: Boolean,
    ): IncomingCallDecision = when {
        canStart -> IncomingCallDecision.Capture
        // L'ambient non e' mai piu' importante della chiamata: si mette in pausa e si riprende dopo.
        ambientPausable -> IncomingCallDecision.PauseAmbientThenCapture
        // La sessione libera e' manuale: si rispetta e si dichiara il motivo.
        liveRunning -> IncomingCallDecision.Skip("sessione libera in corso")
        pinBlocked -> IncomingCallDecision.Skip("PIN richiesto")
        else -> IncomingCallDecision.Skip("motore occupato")
    }
}