package com.genoma.shiftrecorder.service.shift

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Verifica runtime della Regola 191 (Testimone A6) con le classi Android REALI:
 * la guardia rifiuta intent di chiamata in uscita, apertura dialer e URI `tel:`.
 *
 * Perche' e' un test strumentato: in una unit test JVM `android.content.Intent` e' uno stub
 * (nessuna azione/data reale), quindi la prova dell'intent deve girare su dispositivo/emulatore.
 */
class InboundOnlyGuardRuntimeTest {

    @Test
    fun outboundCallIntentIsRejected() {
        val callIntent = Intent("android.intent.action.CALL")
        assertThrows(SecurityException::class.java) {
            InboundOnlyGuard.assertNoOutboundCallIntent(callIntent)
        }
    }

    @Test
    fun dialerIntentIsRejected() {
        val dialIntent = Intent("android.intent.action.DIAL")
        assertThrows(SecurityException::class.java) {
            InboundOnlyGuard.assertNoOutboundCallIntent(dialIntent)
        }
    }

    @Test
    fun telUriIntentIsRejected() {
        val telUriIntent = Intent("android.intent.action.VIEW").apply {
            data = Uri.parse("tel:+39000000000")
        }
        assertThrows(SecurityException::class.java) {
            InboundOnlyGuard.assertNoOutboundCallIntent(telUriIntent)
        }
    }

    @Test
    fun nonTelephonyIntentIsAllowed() {
        InboundOnlyGuard.assertNoOutboundCallIntent(Intent("android.intent.action.MAIN"))
    }
}
