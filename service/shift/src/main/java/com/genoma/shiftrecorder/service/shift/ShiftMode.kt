package com.genoma.shiftrecorder.service.shift

/**
 * Come vive il turno: avviato a mano oppure sempre attivo con pausa.
 * La modalita' si salva come chiave (non come ordinale): un riordino dell'enum non cambia i dati.
 */
enum class ShiftMode(val key: String) {
    SHIFT("SHIFT"),
    ALWAYS_ON("ALWAYS_ON");

    companion object {
        /** Assente o illeggibile vale "a turno": nessuna registrazione parte da sola per errore. */
        fun fromKey(raw: String?): ShiftMode {
            val clean = raw?.trim().orEmpty()
            return entries.firstOrNull { it.key.equals(clean, ignoreCase = true) } ?: SHIFT
        }
    }
}
