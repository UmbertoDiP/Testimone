package com.genoma.testimone.bridge.api

import kotlinx.coroutines.withTimeoutOrNull

/** Esito di una start() con tetto di tempo: o si e' arrivati, o si e' scaduti. */
sealed interface BoundedStart<out T> {
    data class Reached<T>(val value: T) : BoundedStart<T>
    data class TimedOut(val timeoutMs: Long) : BoundedStart<Nothing>
}

/**
 * Esegue [block] con un tetto inviolabile. Se il servizio non risponde entro il timeout si
 * ritorna [BoundedStart.TimedOut], cosi' il chiamante fa failover invece di restare appeso.
 */
object BridgeBoundedStart {

    suspend fun <T> await(
        timeoutMs: Long = BridgeContract.START_TIMEOUT_MS,
        block: suspend () -> T,
    ): BoundedStart<T> {
        val value = withTimeoutOrNull(timeoutMs) { block() }
        return if (value == null) BoundedStart.TimedOut(timeoutMs) else BoundedStart.Reached(value)
    }
}
