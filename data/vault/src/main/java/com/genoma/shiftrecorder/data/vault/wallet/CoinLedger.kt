package com.genoma.shiftrecorder.data.vault.wallet

/**
 * Logica di dominio pura per la valutazione delle operazioni di spesa e il calcolo dei costi.
 * Totalmente disaccoppiata da Room e dal framework Android per test unitari deterministici su JVM.
 */
object CoinLedger {

    const val UNLIMITED_SENTINEL: Int = Int.MAX_VALUE

    sealed interface SpendResult {
        data class Ok(val balance: Int) : SpendResult
        data object Insufficient : SpendResult
        data object Duplicate : SpendResult
        data object Unlimited : SpendResult
    }

    /**
     * Valuta un tentativo di spesa di [amount] monete sul [wallet] dato, verificando
     * l'idempotenza tramite [key] contro [seenKeys].
     */
    fun spend(
        wallet: CoinWalletEntity?,
        amount: Int,
        key: String,
        seenKeys: Set<String> = emptySet(),
    ): SpendResult {
        if (amount <= 0) return SpendResult.Insufficient
        if (key in seenKeys) return SpendResult.Duplicate
        if (wallet == null) return SpendResult.Insufficient
        if (wallet.unlimited) return SpendResult.Unlimited
        if (wallet.balance < amount) return SpendResult.Insufficient
        return SpendResult.Ok(wallet.balance - amount)
    }

    /**
     * Delega a [CoinPolicy.coinsForMessages] il calcolo delle monete per [n] messaggi.
     */
    fun coinsForMessages(n: Int): Int = CoinPolicy.coinsForMessages(n)

    /**
     * Delega a [CoinPolicy.coinsForAudioMinutes] il calcolo delle monete per [n] minuti di audio.
     */
    fun coinsForAudioMinutes(n: Int): Int = CoinPolicy.coinsForAudioMinutes(n)
}
