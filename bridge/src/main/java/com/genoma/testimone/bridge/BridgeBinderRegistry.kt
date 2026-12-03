package com.genoma.testimone.bridge

import android.os.IBinder
import com.genoma.testimone.bridge.api.BridgeAllowlist

/**
 * Punto unico in cui il server del bridge pubblica il binder ai client della stessa app.
 * Il provider lo legge, il motore lo adopera. Finche' e' vuoto il bridge non e' pronto e
 * l'Enhanced fa failover sullo Standalone: nessuna attesa muta.
 */
object BridgeBinderRegistry {

    @Volatile
    private var server: IBinder? = null

    @Volatile
    private var owner: String? = null

    /** Accetta il binder solo dal package in allowlist: un chiamante estraneo non registra nulla. */
    fun publish(packageName: String, binder: IBinder) {
        if (!BridgeAllowlist.allows(packageName)) return
        owner = packageName
        server = binder
    }

    fun clear() {
        server = null
        owner = null
    }

    fun serverBinder(): IBinder? = server

    fun ownerPackage(): String? = owner

    fun isReady(): Boolean = server?.pingBinder() == true
}
