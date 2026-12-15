package com.genoma.shiftrecorder.summary

import com.genoma.shiftrecorder.data.vault.SummaryBullets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Il formato dei pallini e' un contratto: la risposta del modello, il riassunto locale e il
 * testo mostrato devono coincidere, e i prefissi che il modello inventa non devono arrivare
 * all'utente.
 */
class SummaryBulletsTest {

    @Test
    fun leggeLeRigheConIlTrattino() {
        assertEquals(
            listOf("chiamare il cantiere entro lunedi", "confermare il preventivo"),
            SummaryBullets.parse("- chiamare il cantiere entro lunedi\n- confermare il preventivo"),
        )
    }

    @Test
    fun accettaAncheListeNumerateEAsterischi() {
        assertEquals(
            listOf("primo fatto", "secondo fatto", "terzo fatto"),
            SummaryBullets.parse("1. primo fatto\n2) secondo fatto\n* terzo fatto"),
        )
    }

    @Test
    fun scartaLeRigheVuoteEIlPallinoDaSolo() {
        assertEquals(
            listOf("un fatto"),
            SummaryBullets.parse("\n\n- un fatto\n   \n-\n"),
        )
    }

    @Test
    fun nonSuperaIlTettoDiNovePunti() {
        val raw = (1..20).joinToString("\n") { "- punto $it" }
        val parsed = SummaryBullets.parse(raw)
        assertEquals(SummaryBullets.MAX, parsed.size)
        assertEquals("punto 1", parsed.first())
        assertEquals("punto 9", parsed.last())
    }

    @Test
    fun unTestoVuotoNonProducePunti() {
        assertTrue(SummaryBullets.parse(null).isEmpty())
        assertTrue(SummaryBullets.parse("").isEmpty())
        assertEquals("", SummaryBullets.render(emptyList()))
    }

    @Test
    fun ilTestoSalvatoHaUnPuntoPerRiga() {
        assertEquals(
            "- primo\n- secondo",
            SummaryBullets.render(listOf("primo", "* secondo")),
        )
    }

    @Test
    fun salvareERileggereNonCambiaIPunti() {
        val original = listOf("fatto uno", "fatto due", "fatto tre")
        assertEquals(original, SummaryBullets.parse(SummaryBullets.render(original)))
    }
}
