package com.genoma.shiftrecorder.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveKeysTest {

    @Test
    fun `stesso SMS produce la stessa impronta`() {
        val a = LiveKeys.smsFingerprint("+391234", 1_700_000_000_000L, "ciao")
        val b = LiveKeys.smsFingerprint("+391234", 1_700_000_000_000L, "ciao")
        assertEquals(a, b)
    }

    @Test
    fun `SMS diversi hanno impronte diverse`() {
        val a = LiveKeys.smsFingerprint("+391234", 1_700_000_000_000L, "ciao")
        val b = LiveKeys.smsFingerprint("+391234", 1_700_000_060_000L, "ciao")
        assertNotEquals(a, b)
    }

    @Test
    fun `la stessa notifica WhatsApp nello stesso minuto non entra due volte`() {
        val base = 1_700_000_000_000L
        val a = LiveKeys.whatsAppFingerprint("Mario", "ciao", base)
        val b = LiveKeys.whatsAppFingerprint("Mario", "ciao", base + 20_000L)
        assertEquals(a, b)
    }

    @Test
    fun `lo stesso testo in minuti diversi e un nuovo messaggio`() {
        val base = 1_700_000_000_000L
        val a = LiveKeys.whatsAppFingerprint("Mario", "ciao", base)
        val b = LiveKeys.whatsAppFingerprint("Mario", "ciao", base + 90_000L)
        assertNotEquals(a, b)
    }

    @Test
    fun `numero normalizzato mantiene il prefisso internazionale`() {
        assertEquals("+393391234567", LiveKeys.normalizeNumber("+39 339 123 4567"))
        assertEquals("3391234567", LiveKeys.normalizeNumber("339-123-4567"))
        assertEquals("unknown", LiveKeys.normalizeNumber("   "))
    }

    @Test
    fun `la chiave del thread SMS usa il numero normalizzato`() {
        assertEquals("sms:+393391234567", LiveKeys.smsThreadKey("+39 339 123 4567"))
    }

    @Test
    fun `la chiave del thread WhatsApp e stabile e leggibile`() {
        assertEquals("wa:mario-rossi", LiveKeys.whatsAppThreadKey("Mario Rossi"))
        // Niente "wa:whatsapp": la chiave non deve portarsi dietro un'etichetta generica.
        assertEquals("wa:unknown", LiveKeys.whatsAppThreadKey("   "))
    }

    @Test
    fun `riconosce le chiamate WhatsApp dal testo`() {
        assertTrue(LiveKeys.isWhatsAppCall("Chiamata persa", null))
        assertTrue(LiveKeys.isWhatsAppCall("Chiamata in corso", null))
        assertFalse(LiveKeys.isWhatsAppCall("Ciao, come stai?", null))
    }

    @Test
    fun `riconosce una chiamata WhatsApp dalla categoria della notifica`() {
        assertTrue(LiveKeys.isWhatsAppCall("Qualcosa", "call"))
    }

    @Test
    fun `la direzione della chiamata WhatsApp e quella dichiarata dal testo`() {
        assertTrue(LiveKeys.isOutgoingCall("Chiamata in uscita"))
        assertFalse(LiveKeys.isOutgoingCall("Chiamata persa"))
    }
}
