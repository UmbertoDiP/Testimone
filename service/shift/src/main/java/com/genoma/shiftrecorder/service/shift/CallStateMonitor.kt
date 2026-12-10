package com.genoma.shiftrecorder.service.shift

import android.content.Context
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Aggancio istantaneo alle chiamate SIM (solo in ENTRATA — Regola 191).
 *
 * TelephonyCallback da' la transizione di stato in tempo reale; CallLog fornisce numero e
 * nome in cache (serve READ_CALL_LOG), la rubrica completa il nome quando manca.
 * Le chiamate in uscita (`OUTGOING_TYPE` o `OFFHOOK` non preceduto da `RINGING`) vengono scartate.
 */
private const val RECENT_CALL_WINDOW_MS = 10 * 60 * 1000L

class CallStateMonitor(
    private val context: Context,
    private val signals: CallSignals,
) {

    private val telephony: TelephonyManager? = context.getSystemService(TelephonyManager::class.java)
    private val executor = ContextCompat.getMainExecutor(context)
    private var callback: TelephonyCallback? = null

    @Volatile
    private var sawRingingInCurrentCall: Boolean = false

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
        sawRingingInCurrentCall = false
    }

    private fun handle(state: Int) {
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                sawRingingInCurrentCall = true
                // Il numero va risolto PRIMA di pubblicare lo stato: chi ascolta legge
                // signals.number nel momento stesso in cui vede OFFHOOK. (SR-02)
                resolveCaller(sawRinging = true)
                signals.setSimPhase(SimCallPhase.RINGING)
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                val isInbound = resolveCaller(sawRinging = sawRingingInCurrentCall)
                if (!isInbound) {
                    // Regola 191: chiamata in uscita rilevata (nessun RINGING previo e nessuna
                    // voce INCOMING nel CallLog). Non pubblicare OFFHOOK per non avviare cattura.
                    signals.clearCaller()
                    signals.setSimPhase(SimCallPhase.IDLE)
                    return
                }
                signals.setSimPhase(SimCallPhase.OFFHOOK)
            }
            else -> {
                sawRingingInCurrentCall = false
                signals.clearCaller()
                signals.setSimPhase(SimCallPhase.IDLE)
            }
        }
    }

    private fun resolveCaller(sawRinging: Boolean): Boolean = resolveEntry(latestCallEntry(), sawRinging)

    private fun resolveEntry(entry: CallEntry?, sawRinging: Boolean): Boolean {
        if (entry == null) {
            // Nessuna riga recente nel CallLog: ammesso solo se la chiamata ha squillato (RINGING).
            signals.clearCaller()
            return sawRinging
        }
        if (!InboundOnlyGuard.isInboundCallAllowed(sawRinging = sawRinging, callLogType = entry.type)) {
            signals.clearCaller()
            return false
        }
        val cached = entry.cachedName?.takeIf { it.isNotBlank() }
        val contact = cached ?: lookupContactName(entry.number)
        signals.setCaller(
            number = entry.number,
            contact = contact,
            contactSource = if (cached != null) "call-log" else "rubrica",
        )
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
                callType = "INCOMING",
                simSlot = -1,
                phoneAccount = entry.accountId,
                metadataJson = json,
            ),
        )
        return true
    }

    private data class CallEntry(
        val number: String?,
        val cachedName: String?,
        val type: Int,
        val accountId: String?,
    )

    /** Numero e nome di una chiamata in entrata gia' scritta nel CallLog. */
    data class CallerInfo(val number: String, val cachedName: String?)

    /**
     * La riga di CallLog della chiamata appena conclusa. Android la scrive quando la chiamata
     * finisce: all'inizio il numero non c'e', alla fine si puo' recuperare e completare il nome.
     * Si accetta solo una riga che comincia vicino a [anchorMs] (lo squillo), mai una chiamata
     * precedente: attribuire il numero sbagliato a una persona e' peggio che non averlo.
     */
    suspend fun incomingCallStartedAt(anchorMs: Long, windowMs: Long = 120_000L): CallerInfo? =
        withContext(Dispatchers.IO) {
            if (anchorMs <= 0L) return@withContext null
            // La riga di CallLog compare quando la chiamata finisce, e su questo telefono
            // l'IMS la scrive anche qualche secondo dopo: con 3 tentativi da 250 ms il numero
            // restava vuoto e la registrazione si chiamava "Numero sconosciuto" (2026-12-10).
            repeat(10) { attempt ->
                // La riga della nostra chiamata e' la piu' recente: nessuna chiamata puo' iniziare
                // dopo di lei mentre e' in corso. L'estremo superiore e' "adesso", non l'ancora:
                // una chiamata da 140 secondi cade fuori da una finestra chiusa a +120 s.
                val entry = queryNewest(anchorMs - windowMs, System.currentTimeMillis() + 5_000L)
                if (entry != null && entry.type == CallLog.Calls.INCOMING_TYPE) {
                    val number = entry.number?.takeIf { it.isNotBlank() }
                    if (number != null) return@withContext CallerInfo(number, entry.cachedName)
                }
                if (attempt < 9) runCatching { Thread.sleep(400L) }
            }
            null
        }

    /** Riga piu' recente del CallLog nell'intervallo; il tipo lo decide chi chiama. */
    private fun queryNewest(fromMs: Long, toMs: Long): CallEntry? = runCatching {
        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.PHONE_ACCOUNT_ID,
        )
        // Solo righe recenti: un CallLog di ore fa non e' la chiamata in corso.
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.DATE} <= ?",
            arrayOf(fromMs.toString(), toMs.toString()),
            "${CallLog.Calls.DEFAULT_SORT_ORDER} LIMIT 1",
        )?.use { cursor ->
            if (!cursor.moveToFirst()) {
                null
            } else {
                CallEntry(
                    number = cursor.getString(cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)),
                    cachedName = cursor.getString(cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)),
                    type = cursor.getInt(cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)),
                    accountId = cursor.getString(cursor.getColumnIndexOrThrow(CallLog.Calls.PHONE_ACCOUNT_ID)),
                )
            }
        }
    }.getOrNull()

    /** Regola 191: l'ultima riga vale solo se e' una chiamata in entrata. */
    private fun latestCallEntry(): CallEntry? =
        queryNewest(System.currentTimeMillis() - RECENT_CALL_WINDOW_MS, Long.MAX_VALUE)
            ?.takeIf { it.type == CallLog.Calls.INCOMING_TYPE }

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
