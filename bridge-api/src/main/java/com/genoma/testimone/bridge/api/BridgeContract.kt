package com.genoma.testimone.bridge.api

/**
 * Valori vincolanti del Testimone Bridge. Vivono qui, in un punto solo: un test fallisce
 * se cambiano, cosi' il timeout e l'authority non possono divergere tra i moduli.
 */
object BridgeContract {

    /**
     * La start() del motore Enhanced non deve mai restare sospesa: oltre questo tetto
     * si passa allo Standalone.
     */
    const val START_TIMEOUT_MS: Long = 8_000L

    /** Suffisso dell'authority del provider: l'app dichiara `${applicationId}.bridge`. */
    const val PROVIDER_AUTHORITY_SUFFIX: String = ".bridge"

    const val PERMISSION: String = "com.genoma.testimone.bridge.permission.API"

    const val DELIVERY_METHOD_GET_BINDER: String = "getBinder"
    const val DELIVERY_METHOD_GET_STATUS: String = "getStatus"

    /** Caricato con Bundle.putBinder/getBinder, non con un Parcelable contenitore. */
    const val DELIVERY_EXTRA_BINDER: String = "com.genoma.testimone.bridge.extra.BINDER"
    const val DELIVERY_EXTRA_READY: String = "com.genoma.testimone.bridge.extra.READY"
}
