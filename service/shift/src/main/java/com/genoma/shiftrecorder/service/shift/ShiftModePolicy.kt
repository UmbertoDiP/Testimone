package com.genoma.shiftrecorder.service.shift

/**
 * Decisioni pure della modalita': si presidiano in JVM, senza Android.
 * Il servizio e l'interfaccia leggono SOLO queste regole, cosi' non esistono due verita'.
 */
object ShiftModePolicy {

    /** In "a turno" il turno si apre e si chiude a mano; in "sempre attivo" non serve. */
    fun requiresManualTurn(mode: ShiftMode): Boolean = mode == ShiftMode.SHIFT

    /** Il servizio in primo piano deve restare acceso? Solo in "sempre attivo" e fuori pausa. */
    fun serviceShouldRun(mode: ShiftMode, paused: Boolean): Boolean =
        mode == ShiftMode.ALWAYS_ON && !paused

    /**
     * Al boot: "sempre attivo" riparte da solo salvo pausa; "a turno" riparte solo se
     * l'utente lo aveva lasciato in corso (comportamento storico del ripristino).
     */
    fun bootStartsService(mode: ShiftMode, paused: Boolean, turnWasRunning: Boolean): Boolean {
        if (paused) return false
        return when (mode) {
            ShiftMode.ALWAYS_ON -> true
            ShiftMode.SHIFT -> turnWasRunning
        }
    }

    /**
     * Il PIN vale in entrambe le modalita': spento non e' un cancello, acceso chiede lo sblocco.
     * `unlocked` arriva da [ShiftPinGate.isUnlocked], cosi' la finestra dei 30 minuti resta una sola.
     */
    fun pinAllowsStart(pinActive: Boolean, unlocked: Boolean): Boolean = !pinActive || unlocked
}
