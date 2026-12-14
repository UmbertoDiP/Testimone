package com.genoma.shiftrecorder.engine.transcription

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Il JSON di Vosk non e' un dettaglio: da li' escono il testo e la confidenza che l'utente
 * legge. Le forme provate qui sono quelle che il motore ha restituito nella misura del
 * 2026-12-14 (segmenti con `result[].conf`, finale con solo `text`).
 */
class VoskResultParserTest {

    @Test
    fun unSegmentoConParolePortaTestoEConfidenze() {
        val json = """
            {"result":[{"conf":0.92,"start":0.30,"end":0.66,"word":"buongiorno"},
                       {"conf":0.78,"start":0.66,"end":1.02,"word":"signora"}],
             "text":"buongiorno signora"}
        """.trimIndent()
        val parsed = VoskResultParser.parse(json)
        assertEquals("buongiorno signora", parsed.text)
        assertEquals(2, parsed.confidences.size)
        assertEquals(0.85, parsed.meanConfidence, 0.0001)
    }

    @Test
    fun ilRisultatoFinaleHaSoloIlTesto() {
        val parsed = VoskResultParser.parse("""{"text":"confermo la consegna entro venerdi"}""")
        assertEquals("confermo la consegna entro venerdi", parsed.text)
        assertTrue(parsed.confidences.isEmpty())
        assertEquals(CONFIDENCE_UNKNOWN, parsed.meanConfidence, 0.0001)
    }

    @Test
    fun unJsonRottoNonInventaTesto() {
        val parsed = VoskResultParser.parse("{non-json")
        assertEquals("", parsed.text)
        assertEquals(CONFIDENCE_UNKNOWN, parsed.meanConfidence, 0.0001)
    }

    @Test
    fun unRisultatoVuotoNonEUnErrore() {
        val parsed = VoskResultParser.parse("""{"text":""}""")
        assertEquals("", parsed.text)
    }

    @Test
    fun iSegmentiSiUnisconoInUnaFraseSola() {
        val joined = VoskResultParser.join(
            listOf("  pronto buonasera ", "", "parlo   con il signor bianchi "),
        )
        assertEquals("pronto buonasera parlo con il signor bianchi", joined)
    }

    @Test
    fun senzaSegmentiIlTestoEVuoto() {
        assertEquals("", VoskResultParser.join(emptyList()))
        assertEquals("", VoskResultParser.join(listOf("", "  ")))
    }

    @Test
    fun confidenzaMediaSoloDelleParoleMisurate() {
        val parsed = VoskResultParser.parse(
            """{"result":[{"word":"a"},{"conf":0.60,"word":"b"},{"conf":0.40,"word":"c"}],"text":"a b c"}""",
        )
        assertEquals(2, parsed.confidences.size)
        assertEquals(0.50, parsed.meanConfidence, 0.0001)
    }
}
