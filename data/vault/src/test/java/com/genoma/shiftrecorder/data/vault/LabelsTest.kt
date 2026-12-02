package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelsTest {

    @Test
    fun `normalizza in minuscolo senza separatore`() {
        assertEquals("turno", Labels.normalize("  Turno "))
        assertEquals("straordinario", Labels.normalize("STRAORDINARIO"))
        assertEquals("a b", Labels.normalize("a|b"))
        assertEquals("", Labels.normalize("   "))
        assertEquals(40, Labels.normalize("x".repeat(80)).length)
    }

    @Test
    fun `forma canonica deduplica e ordina l ordine di inserimento`() {
        assertEquals("", Labels.canonical(emptyList()))
        assertEquals("|turno|", Labels.canonical(listOf("Turno", "turno")))
        assertEquals("|turno|riunione|", Labels.canonical(listOf("turno", "riunione")))
    }

    @Test
    fun `parse ignora i vuoti`() {
        assertEquals(listOf("turno", "riunione"), Labels.parse("|turno|riunione|"))
        assertEquals(emptyList<String>(), Labels.parse(""))
        assertEquals(emptyList<String>(), Labels.parse("||"))
    }

    @Test
    fun `una etichetta con caratteri strani non rompe il formato`() {
        val canonical = Labels.canonical(listOf("a|b", "  C  "))
        assertEquals("|a b|c|", canonical)
        assertEquals(listOf("a b", "c"), Labels.parse(canonical))
    }

    @Test
    fun `integrita sana solo se tutto presente e coerente`() {
        assertTrue(IntegrityReport(total = 3, ok = 3, missing = 0, mismatch = 0).healthy)
        assertFalse(IntegrityReport(total = 3, ok = 2, missing = 1, mismatch = 0).healthy)
        assertFalse(IntegrityReport(total = 3, ok = 2, missing = 0, mismatch = 1).healthy)
        assertFalse("vault vuoto non e' una prova di integrita'", IntegrityReport(0, 0, 0, 0).healthy)
    }
}
