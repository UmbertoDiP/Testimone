package com.genoma.shiftrecorder.service.shift

/** Stato osservabile dalla UI. Un solo oggetto, nessuna verita' duplicata. */
data class ShiftState(
    val shiftRunning: Boolean = false,
    /** L'utente ha chiesto il PIN (anche se non l'ha ancora impostato). */
    val pinRequired: Boolean = false,
    /** Vero solo se il PIN e' RICHIESTO e impostato: con la richiesta spenta non c'e' cancello. */
    val pinConfigured: Boolean = false,
    val unlocked: Boolean = false,
    val engineActive: Boolean = false,
    val engineKind: String? = null,
    val shellAvailable: Boolean = false,
    val shellReason: String = "",
    val simPhase: String = "IDLE",
    val voipActive: Boolean = false,
    val lastEvent: String? = null,
    val activeSinceEpochMs: Long? = null,
    val accessibilityConnected: Boolean = false,
    val notificationAccess: Boolean = false,
    val policy: String = "SELECTED_PLUS_UNKNOWN",
    val autoImportWhatsApp: Boolean = true,
    /** Registratore libero: sessione dal vivo in corso. */
    val liveActive: Boolean = false,
    val liveStartedAtEpochMs: Long? = null,
    val liveTitle: String? = null,
    val liveParts: Int = 0,
    /** "SHIFT" (turno a mano) oppure "ALWAYS_ON" (servizio sempre acceso). */
    val mode: String = "SHIFT",
    /** Vero solo in "sempre attivo" e fuori pausa: il servizio in primo piano deve restare acceso. */
    val alwaysOnActive: Boolean = false,
    val alwaysOnPaused: Boolean = false,
)
