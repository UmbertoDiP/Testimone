package com.genoma.shiftrecorder.data.vault

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fixture reali dei formati WhatsApp: se una riga non combacia, il test lo dice. */
class WhatsAppExportParserTest {

    private val zone = ZoneId.of("Europe/Rome")

    @Test
    fun orologioAUnaDodiciOre() {
        val text = "3/12/24, 2:05 PM - Luke: Ci vediamo alle 15"
        val result = WhatsAppExportParser.parse(text, "Luke", zone)
        assertEquals(1, result.messages.size)
        assertEquals("2024-03-12T14:05", iso(result.messages[0].sentAtEpochMs))
        assertEquals("MM/DD", result.dateOrder)
    }

    @Test
    fun spazioInsecabileENBSP() {
        val text = "3/12/18, 13:55\u00A0- Mario: ciao\u202F"
        val result = WhatsAppExportParser.parse(text, "Mario", zone)
        assertEquals(1, result.messages.size)
        assertEquals("2018-12-03T13:55", iso(result.messages[0].sentAtEpochMs))
    }

    @Test
    fun allegatoAndroidHaUnNome() {
        val body = "<Allegato: IMG-20240101-WA0001.jpg>"
        assertEquals("IMG-20240101-WA0001.jpg", WhatsAppExportParser.mediaName(body))
        assertTrue(WhatsAppExportParser.isMedia(body))
    }

    @Test
    fun allegatoIOSConSuffisso() {
        val body = "IMG-20240101-WA0001.jpg (file attached)"
        assertEquals("IMG-20240101-WA0001.jpg", WhatsAppExportParser.mediaName(body))
    }

    @Test
    fun mediaOmessoNonHaNome() {
        val body = "\u200eimmagine omessa"
        assertNull(WhatsAppExportParser.mediaName(body))
        assertTrue(WhatsAppExportParser.isMedia(body))
    }

    @Test
    fun annoPerPrimo() {
        val text = "2024. 03. 27. 14:05 - Mario: verbale"
        val result = WhatsAppExportParser.parse(text, "Mario", zone)
        assertEquals("2024-03-27T14:05", iso(result.messages[0].sentAtEpochMs))
    }

    @Test
    fun finlandeseConOreColPunto() {
        val text = "13.6.2018 klo 21.25.15 - Mario: hyvaa iltaa"
        val result = WhatsAppExportParser.parse(text, "Mario", zone)
        assertEquals("2018-06-13T21:25", iso(result.messages[0].sentAtEpochMs).substring(0, 16))
    }

    @Test
    fun messaggioSuPiuRigheEConversazioneDiGruppo() {
        val text = "01/12/24, 09:00 - Messaggi e chiamate sono protetti con la crittografia end-to-end.\r\n" +
            "01/12/24, 09:01 - Mario: riga uno\r\nriga due\r\n\r\nriga tre\r\n" +
            "01/12/24, 09:02 - Anna: risposta"
        val result = WhatsAppExportParser.parse(text, "Gruppo", zone)
        assertEquals(3, result.messages.size)
        assertEquals("riga uno\nriga due\n\nriga tre", result.messages[1].body)
        assertEquals(2, result.distinctSenders)
        assertTrue(result.messages[0].system)
    }

    @Test
    fun nomeChatDalFile() {
        assertEquals("Mario Rossi", WhatsAppExportParser.chatNameFromFileName("WhatsApp Chat with Mario Rossi.txt"))
        assertEquals("Mario", WhatsAppExportParser.chatNameFromFileName("Chat WhatsApp con Mario.zip"))
    }

    private fun iso(ms: Long): String =
        java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), zone).toString()
}
