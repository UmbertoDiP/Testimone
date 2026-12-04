package com.genoma.shiftrecorder.cloud

import androidx.work.NetworkType

/**
 * Regola unica del limite di rete dei backup (default = dati mobili consentiti).
 * Un solo posto da cambiare: worker, scheduler e test leggono da qui.
 */
object CloudNetworkPolicy {

    /** false (default) = qualsiasi rete connessa (Wi-Fi o dati mobili). */
    fun networkType(wifiOnly: Boolean): NetworkType =
        if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
}
