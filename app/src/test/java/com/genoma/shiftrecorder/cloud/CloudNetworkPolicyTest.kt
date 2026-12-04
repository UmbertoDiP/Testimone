package com.genoma.shiftrecorder.cloud

import androidx.work.NetworkType
import org.junit.Assert.assertEquals
import org.junit.Test

class CloudNetworkPolicyTest {

    @Test
    fun defaultConsenteDatiMobili() {
        // Default di prodotto: backup anche con dati mobili (CONNECTED, non UNMETERED).
        assertEquals(NetworkType.CONNECTED, CloudNetworkPolicy.networkType(wifiOnly = false))
    }

    @Test
    fun soloWifiQuandoSceltoDallUtente() {
        assertEquals(NetworkType.UNMETERED, CloudNetworkPolicy.networkType(wifiOnly = true))
    }
}
