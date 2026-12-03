package com.genoma.testimone.bridge.api

/**
 * Perimetro unico dei package ammessi al motore privilegiato: solo Testimone, release e debug.
 * Fail-closed: un package non in elenco non ottiene ne' il binder ne' il comando di avvio.
 */
object BridgeAllowlist {

    val PACKAGES: Set<String> = setOf(
        "com.genoma.shiftrecorder",
        "com.genoma.shiftrecorder.debug",
    )

    fun allows(packageName: String?): Boolean = packageName != null && packageName in PACKAGES
}
