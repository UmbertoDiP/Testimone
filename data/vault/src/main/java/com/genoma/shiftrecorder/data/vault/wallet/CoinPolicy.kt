package com.genoma.shiftrecorder.data.vault.wallet

/**
 * Politiche di consumo, assegnazione iniziale e privilegi amministrativi per il wallet locale.
 * Implementazione basata esclusivamente su aritmetica intera senza dipendenze Android.
 */
object CoinPolicy {
    const val INITIAL_GRANT: Int = 50
    const val MESSAGES_PER_COIN: Int = 1000
    const val AUDIO_MINUTES_PER_COIN: Int = 10
    const val ADMIN_ROLE: String = "admin"

    /**
     * Calcola le monete necessarie per elaborare [n] messaggi con arrotondamento per eccesso.
     * Restituisce 0 se [n] e' minore o uguale a 0.
     */
    fun coinsForMessages(n: Int): Int {
        if (n <= 0) return 0
        val numerator = n.toLong() + (MESSAGES_PER_COIN - 1).toLong()
        return (numerator / MESSAGES_PER_COIN.toLong()).toInt()
    }

    /**
     * Calcola le monete necessarie per elaborare [m] minuti di audio con arrotondamento per eccesso.
     * Restituisce 0 se [m] e' minore o uguale a 0.
     */
    fun coinsForAudioMinutes(m: Int): Int {
        if (m <= 0) return 0
        val numerator = m.toLong() + (AUDIO_MINUTES_PER_COIN - 1).toLong()
        return (numerator / AUDIO_MINUTES_PER_COIN.toLong()).toInt()
    }

    /**
     * Verifica se il [role] indicato dispone di saldo illimitato senza consumo di monete.
     */
    fun isUnlimited(role: String?): Boolean =
        role != null && role.equals(ADMIN_ROLE, ignoreCase = true)
}
