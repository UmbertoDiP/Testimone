package com.genoma.shiftrecorder.service.shift

import android.content.Intent
import android.provider.CallLog

/**
 * Guardia hard solo chiamate in ENTRATA (Regola 191 / Testimone A6).
 *
 * Contratto di prodotto:
 *  - Il prodotto NON effettua, avvia o instrada chiamate in uscita (`ACTION_CALL`, `ACTION_DIAL`,
 *    `tel:`, `am start` verso dialer o permessi `CALL_PHONE`/`PROCESS_OUTGOING_CALLS`).
 *  - La cattura automatica SIM e' ammessa esclusivamente per chiamate in entrata:
 *    - fase osservata preceduta da `RINGING` nella sessione corrente, oppure
 *    - voce CallLog verificata con tipo `CallLog.Calls.INCOMING_TYPE`.
 *  - Ogni tentativo di avvio intent verso il dialer o di registrazione su chiamata `OUTGOING_TYPE`
 *    viene rifiutato a runtime.
 */
object InboundOnlyGuard {

    private val FORBIDDEN_ACTIONS = setOf(
        "android.intent.action.CALL",
        "android.intent.action.CALL_PRIVILEGED",
        "android.intent.action.CALL_EMERGENCY",
        "android.intent.action.DIAL",
    )

    private val FORBIDDEN_COMMAND_PATTERNS = listOf(
        Regex("""\bam\s+start\b.*\b(ACTION_CALL|ACTION_DIAL|android\.intent\.action\.CALL|android\.intent\.action\.DIAL|tel:)""", RegexOption.IGNORE_CASE),
        Regex("""\bservice\s+call\s+phone\b""", RegexOption.IGNORE_CASE),
    )

    /**
     * Verifica a runtime che un [Intent] non tenti di avviare una chiamata o aprire il dialer.
     * Lancia [SecurityException] se l'intent viola la Regola 191.
     */
    fun assertNoOutboundCallIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action.orEmpty()
        if (action in FORBIDDEN_ACTIONS) {
            throw SecurityException("Regola 191: azione chiamata in uscita bloccata ($action)")
        }
        val scheme = intent.data?.scheme.orEmpty()
        if (scheme.equals("tel", ignoreCase = true) || scheme.equals("sip", ignoreCase = true)) {
            throw SecurityException("Regola 191: URI telefonico in uscita bloccato ($scheme)")
        }
    }

    /**
     * Verifica a runtime che un comando shell/adb non invochi dialer o chiamate in uscita.
     * Lancia [SecurityException] se il comando viola la Regola 191.
     */
    fun assertNoOutboundShellCommand(command: String) {
        if (FORBIDDEN_COMMAND_PATTERNS.any { it.containsMatchIn(command) }) {
            throw SecurityException("Regola 191: comando dialer/chiamata in uscita bloccato")
        }
    }

    /**
     * Determina se una chiamata SIM e' idonea alla registrazione secondo la Regola 191:
     * solo chiamate in ENTRATA.
     *
     * @param sawRinging true se la chiamata corrente e' transitata da `CALL_STATE_RINGING`.
     * @param callLogType tipo letto da `CallLog.Calls.TYPE`, oppure `null` se non ancora disponibile.
     * @param callTypeLabel etichetta testuale in `CallMeta.callType` (es. `"INCOMING"`, `"OUTGOING"`).
     */
    fun isInboundCallAllowed(
        sawRinging: Boolean,
        callLogType: Int?,
        callTypeLabel: String? = null,
    ): Boolean {
        if (callLogType != null && callLogType != CallLog.Calls.INCOMING_TYPE) {
            return false
        }
        if (!callTypeLabel.isNullOrBlank() &&
            !callTypeLabel.equals("INCOMING", ignoreCase = true) &&
            !callTypeLabel.equals("UNKNOWN", ignoreCase = true)
        ) {
            return false
        }
        return sawRinging || callLogType == CallLog.Calls.INCOMING_TYPE
    }
}
