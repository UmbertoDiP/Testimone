package com.genoma.testimone.bridge.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.genoma.testimone.bridge.BridgeBinderRegistry
import com.genoma.testimone.bridge.api.BridgeContract

/**
 * Provider Testimone Bridge: e' il punto in cui il processo privilegiato consegna il binder
 * all'app. Autorita' `${applicationId}.bridge`, dichiarata nel manifest dell'app.
 *
 * Finche' nessun server ha registrato il binder, [call] risponde "non pronto" invece di
 * restare in attesa: il motore Enhanced fa failover sullo Standalone, non si blocca.
 */
class BridgeProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = when (method) {
        BridgeContract.DELIVERY_METHOD_GET_BINDER -> Bundle().apply {
            putBoolean(BridgeContract.DELIVERY_EXTRA_READY, BridgeBinderRegistry.isReady())
            BridgeBinderRegistry.serverBinder()?.let {
                putBinder(BridgeContract.DELIVERY_EXTRA_BINDER, it)
            }
        }

        BridgeContract.DELIVERY_METHOD_GET_STATUS -> Bundle().apply {
            putBoolean(BridgeContract.DELIVERY_EXTRA_READY, BridgeBinderRegistry.isReady())
        }

        else -> super.call(method, arg, extras)
    }

    // Solo call(): le altre operazioni del provider non sono un canale del bridge.
    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?,
    ): Int = 0
}
