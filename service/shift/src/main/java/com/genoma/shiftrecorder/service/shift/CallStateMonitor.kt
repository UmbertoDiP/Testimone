package com.genoma.shiftrecorder.service.shift

import android.content.Context
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/**
 * Aggancio istantaneo alle chiamate SIM.
 *
 * TelephonyCallback da' la transizione di stato in tempo reale; CallLog fornisce numero e
 * nome in cache (serve READ_CALL_LOG), la rubrica completa il nome quando manca.
 */
private const val RECENT_CALL_WINDOW_MS = 10 * 60 * 1000L

class CallStateMonitor(
    private val context: Context,
    private val signals: CallSignals,
) {

    private val telephony: TelephonyManager? = context.getSystemService(TelephonyManager::class.java)
    private val executor = ContextCompat.getMainExecutor(context)
    private var callback: TelephonyCallback? = null

    fun start() {
        if (callback != null) return
        val manager = telephony ?: return
        val listener = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) = handle(state)
        }
        runCatching { manager.registerTelephonyCallback(executor, listener) }
            .onSuccess { callback = listener }
    }

    fun stop() {
        val current = callback ?: return
        runCatching { telephony?.unregisterTelephonyCallback(current) }
        callback = null
    }

    private fun handle(state: Int) {
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                // Il numero va risolto PRIMA di pubblicare lo stato: chi ascolta legge
                // signals.number nel momento stesso in cui vede OFFHOOK. (SR-02)
                resolveCaller()
                signals.setSimPhase(SimCallPhase.RINGING)
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                resolveCaller()
                signals.setSimPhase(SimCallPhase.OFFHOOK)
            }
            else -> {
                signals.clearCaller()
                signals.setSimPhase(SimCallPhase.IDLE)
            }
        }
    }

    private fun resolveCaller() {
        val entry = latestCallEntry() ?: run {
            // Nessuna riga recente: meglio "sconosciuto" che attribuire la chiamata
            // al contatto precedente. (SR-02)
            signals.clearCaller()
            return
        }
        val cached = entry.cachedName?.takeIf { it.isNotBlank() }
        val contact = cached ?: lookupContactName(entry.number)
        signals.setCaller(
            number = entry.number,
            contact = contact,
            contactSource = if (cached != null) "call-log" else "rubrica",
        )
        val callType = when (entry.type) {
            CallLog.Calls.INCOMING_TYPE -> "INCOMING"
            CallLog.Calls.OUTGOING_TYPE -> "OUTGOING"
            CallLog.Calls.MISSED_TYPE -> "MISSED"
            CallLog.Calls.REJECTED_TYPE -> "REJECTED"
            else -> "UNKNOWN"
        }
        val json = runCatching {
            org.json.JSONObject()
                .put("callLogType", entry.type)
                .put("phoneAccountId", entry.accountId ?: org.json.JSONObject.NULL)
                .put("number", entry.number ?: org.json.JSONObject.NULL)
                .put("cachedName", cached ?: org.json.JSONObject.NULL)
                .toString()
        }.getOrDefault("{}")
        signals.setCallMeta(
            CallMeta(
                callType = callType,
                simSlot = -1,
                phoneAccount = entry.accountId,
                metadataJson = json,
            ),
        )
    }

    private data class CallEntry(
        val number: String?,
        val cachedName: String?,
        val type: Int,
        val accountId: String?,
    )

    private fun latestCallEntry(): CallEntry? = runCatching {
        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.PHONE_ACCOUNT_ID,
        )
        // Solo righe recenti: un CallLog di ore fa non e' la chiamata in corso.
        val since = System.currentTimeMillis() - RECENT_CALL_WINDOW_MS
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            "${CallLog.Calls.DATE} >= ?",
            arrayOf(since.toString()),
            "${CallLog.Calls.DEFAULT_SORT_ORDER} LIMIT 1",
        )?.use { cursor ->
            if (!cursor.moveToFirst()) {
                null
            } else {
                val type = cursor.getInt(cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE))
                if (type != CallLog.Calls.INCOMING_TYPE && type != CallLog.Calls.OUTGOING_TYPE) {
                    null
                } else {
                    CallEntry(
                        number = cursor.getString(cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)),
                        cachedName = cursor.getString(cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)),
                        type = type,
                        accountId = cursor.getString(cursor.getColumnIndexOrThrow(CallLog.Calls.PHONE_ACCOUNT_ID)),
                    )
                }
            }
        }
    }.getOrNull()

    private fun lookupContactName(number: String?): String? {
        if (number.isNullOrBlank()) return null
        val uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(number),
        )
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}
