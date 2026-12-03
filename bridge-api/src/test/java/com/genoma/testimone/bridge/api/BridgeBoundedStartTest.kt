package com.genoma.testimone.bridge.api

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeBoundedStartTest {

    @Test
    fun servizioCheNonRispondeSfociaInTimedOut() = runBlocking {
        val outcome = BridgeBoundedStart.await(50L) {
            delay(5_000L)
            "non arriva mai"
        }
        assertTrue("deve scadere, non restare appeso", outcome is BoundedStart.TimedOut)
        assertEquals(50L, (outcome as BoundedStart.TimedOut).timeoutMs)
    }

    @Test
    fun servizioCheRispondeEntroIlTettoTornaReached() = runBlocking {
        val outcome = BridgeBoundedStart.await(5_000L) { "binder" }
        assertTrue(outcome is BoundedStart.Reached)
        assertEquals("binder", (outcome as BoundedStart.Reached).value)
    }

    @Test
    fun ilValoreDiDefaultDelTettoEQuelloDelTask1571() = runBlocking {
        // Se il default cambia senza passare da BridgeContract, il comportamento non e' piu' quello.
        val outcome = BridgeBoundedStart.await {
            // Nessun blocco: deve ritornare subito, con il tetto di default (8s).
            "ok"
        }
        assertTrue(outcome is BoundedStart.Reached)
        assertEquals(8_000L, BridgeContract.START_TIMEOUT_MS)
    }
}
