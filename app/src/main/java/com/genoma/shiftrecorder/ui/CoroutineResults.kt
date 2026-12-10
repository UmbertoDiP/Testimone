package com.genoma.shiftrecorder.ui

import kotlinx.coroutines.CancellationException

/**
 * `runCatching` che non scambia la CANCELLAZIONE per un errore.
 *
 * Perche' esiste: `runCatching` cattura anche `CancellationException`. In un ViewModel che cancella
 * il job precedente prima di rilanciarlo (schede, ricariche, filtri) il risultato era un messaggio
 * all'utente tipo "Impossibile caricare le segnalazioni: StandaloneCoroutine was cancelled" ogni
 * volta che si cambiava scheda in fretta. Visto sul dispositivo il 2026-12-10.
 *
 * La cancellazione non e' un guasto: si rilancia, cosi' il job muore come deve.
 */
internal inline fun <T> catchingCancellation(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}

/**
 * Come `onFailure`, ma se il guasto e' la cancellazione del job la rilancia: un job cancellato non
 * ha niente da dire all'utente. Il corpo dell'handler resta identico.
 */
internal inline fun <T> Result<T>.onFailureUnlessCancelled(action: (Throwable) -> Unit): Result<T> {
    val error = exceptionOrNull()
    if (error != null) {
        if (error is CancellationException) throw error
        action(error)
    }
    return this
}
