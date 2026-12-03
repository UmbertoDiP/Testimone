package com.genoma.testimone.bridge.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeContractTest {

    @Test
    fun timeoutDiAvvioBloccatoAOttomilaMillisecondi() {
        // Valore vincolante del task #1571: se cambia, questo test lo rileva.
        assertEquals(8_000L, BridgeContract.START_TIMEOUT_MS)
    }

    @Test
    fun authorityDelProviderHaIlSuffissoAtteso() {
        assertEquals(".bridge", BridgeContract.PROVIDER_AUTHORITY_SUFFIX)
    }

    @Test
    fun allowlistAmmessaSoloPerTestimone() {
        assertTrue(BridgeAllowlist.allows("com.genoma.shiftrecorder"))
        assertTrue(BridgeAllowlist.allows("com.genoma.shiftrecorder.debug"))
        assertFalse(BridgeAllowlist.allows("com.genoma.shiftrecorder.evil"))
        assertFalse(BridgeAllowlist.allows("eu.darken.porter"))
        assertFalse(BridgeAllowlist.allows("moe.shizuku.privileged.api"))
        assertFalse(BridgeAllowlist.allows(null))
        assertFalse(BridgeAllowlist.allows(""))
    }
}
