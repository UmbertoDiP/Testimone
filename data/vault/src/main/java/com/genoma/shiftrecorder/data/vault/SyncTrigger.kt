package com.genoma.shiftrecorder.data.vault

import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * La registrazione si scrive nel vault dentro il servizio; il push verso il pannello vive nel
 * modulo app, dove ci sono la sessione e la chiave di backup. Questo broadcast esplicito e' il
 * ponte: niente duplicazione della logica di sessione, e il destinatario e' il nostro receiver
 * (i broadcast impliciti sono bloccati da Android 8, uno esplicito no).
 */
object SyncTrigger {

    const val ACTION_PUSH_NOW = "com.genoma.shiftrecorder.action.SYNC_PUSH"
    const val RECEIVER_CLASS = "com.genoma.shiftrecorder.cloud.SyncNowReceiver"

    fun requestPush(context: Context) {
        val intent = Intent(ACTION_PUSH_NOW).setComponent(
            ComponentName(context.packageName, RECEIVER_CLASS),
        )
        runCatching { context.sendBroadcast(intent) }
    }
}