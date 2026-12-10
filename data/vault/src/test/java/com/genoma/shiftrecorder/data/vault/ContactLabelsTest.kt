package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactLabelsTest {

    @Test
    fun nomeENumero_ilNomeVinceMaIlNumeroRestaNelFile() {
        val name = "Luca Bianchi"
        val number = "+39 333 123 4567"
        assertEquals("Luca Bianchi", ContactLabels.display(name, number, null))
        assertEquals("Luca Bianchi · +39 333 123 4567", ContactLabels.displayWithNumber(name, number, null))
        assertEquals("Luca-Bianchi-393331234567", ContactLabels.fileSlug(name, number, null))
    }

    @Test
    fun soloNumero_ilNumeroFaDaNome() {
        assertEquals("+39 333 123 4567", ContactLabels.display(null, "+39 333 123 4567", null))
        assertEquals("393331234567", ContactLabels.fileSlug(null, "+39 333 123 4567", null))
    }

    @Test
    fun soloNome() {
        assertEquals("Luca Bianchi", ContactLabels.display("Luca Bianchi", null, null))
        assertEquals("Luca-Bianchi", ContactLabels.fileSlug("Luca Bianchi", null, null))
    }

    @Test
    fun threadWhatsApp_ilTitoloDelThreadEUnMetadatoUtile() {
        assertEquals("Cantiere Nord", ContactLabels.display(null, null, "Cantiere Nord"))
        assertEquals("Cantiere-Nord", ContactLabels.fileSlug(null, null, "Cantiere Nord"))
    }

    @Test
    fun nienteDiNiente_numeroSconosciuto() {
        assertEquals(ContactLabels.UNKNOWN, ContactLabels.display(null, null, null))
        assertEquals("Numero-sconosciuto", ContactLabels.fileSlug(null, null, null))
        assertNull(ContactLabels.displayOrNull("  ", " ", ""))
    }

    @Test
    fun etichettaGenerica_nonBattexIlNumero() {
        for (generic in listOf("WhatsApp", "Chiamata", "Sconosciuto", "Chiamata registrata", "SIM", "VOIP", "com.whatsapp")) {
            assertTrue("atteso generico: $generic", ContactLabels.isGeneric(generic))
            assertEquals("+39 333 123 4567", ContactLabels.display(generic, "+39 333 123 4567", generic))
            assertEquals("393331234567", ContactLabels.fileSlug(generic, "+39 333 123 4567", generic))
        }
    }

    @Test
    fun etichettaGenericaSenzaNumero_restaLUltimaRisorsa() {
        assertEquals(ContactLabels.UNKNOWN, ContactLabels.display("WhatsApp", null, "Sconosciuto"))
    }

    @Test
    fun nomiVeri_nonSonoGenerici() {
        assertFalse(ContactLabels.isGeneric("Luca Bianchi"))
        assertFalse(ContactLabels.isGeneric("Mamma"))
        assertFalse(ContactLabels.isGeneric("Cantiere Nord"))
    }

    @Test
    fun slug_ripiegaGliAccenti_eNonPerdeIlNumero() {
        assertEquals("Citta-di-Milano", ContactLabels.asciiSlug("Città di Milano"))
        assertEquals("Nicolo", ContactLabels.asciiSlug("Nicolò"))
        val longName = "A".repeat(80)
        val slug = ContactLabels.fileSlug(longName, "+39 333 123 4567", null)
        assertTrue("numero perso in $slug", slug.endsWith("-393331234567"))
        assertTrue("slug troppo lungo: ${slug.length}", slug.length <= 60)
    }
}
