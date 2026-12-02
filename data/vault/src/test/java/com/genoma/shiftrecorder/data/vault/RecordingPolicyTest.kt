package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingPolicyTest {

    @Test
    fun `normalizza prefissi separatori e spazi`() {
        assertEquals("393331234567", NumberMatcher.normalize("+39 333 123 4567"))
        assertEquals("", NumberMatcher.normalize(null))
        assertEquals("", NumberMatcher.normalize("abc"))
    }

    @Test
    fun `confronta per suffisso solo sopra le otto cifre`() {
        assertTrue(NumberMatcher.matches("+39 333 123 4567", "3331234567"))
        assertTrue(NumberMatcher.matches("333 123 4567", "393331234567"))
        assertFalse(NumberMatcher.matches("123456", "1234567"))
        assertFalse(NumberMatcher.matches("3331234567", "3339999999"))
        assertFalse(NumberMatcher.matches(null, "3331234567"))
    }

    @Test
    fun `policy tutti registra anche i non selezionati`() {
        assertTrue(
            RecordingGate.shouldRecord(
                policy = RecordingPolicy.ALL,
                number = "3331234567",
                selectedNumbers = emptyList(),
                isInAddressBook = true,
            ),
        )
    }

    @Test
    fun `policy solo selezionati blocca chi non e in elenco`() {
        assertFalse(
            RecordingGate.shouldRecord(
                policy = RecordingPolicy.SELECTED_ONLY,
                number = "3331234567",
                selectedNumbers = listOf("3399999999"),
                isInAddressBook = true,
            ),
        )
    }

    @Test
    fun `policy solo selezionati registra il numero in elenco anche con prefisso diverso`() {
        assertTrue(
            RecordingGate.shouldRecord(
                policy = RecordingPolicy.SELECTED_ONLY,
                number = "+39 333 123 4567",
                selectedNumbers = listOf("3331234567"),
                isInAddressBook = false,
            ),
        )
    }

    @Test
    fun `selezionati piu sconosciuti registra chi non e in rubrica`() {
        assertTrue(
            RecordingGate.shouldRecord(
                policy = RecordingPolicy.SELECTED_PLUS_UNKNOWN,
                number = "3331234567",
                selectedNumbers = emptyList(),
                isInAddressBook = false,
            ),
        )
    }

    @Test
    fun `selezionati piu sconosciuti esclude i conoscenti non selezionati`() {
        assertFalse(
            RecordingGate.shouldRecord(
                policy = RecordingPolicy.SELECTED_PLUS_UNKNOWN,
                number = "3331234567",
                selectedNumbers = emptyList(),
                isInAddressBook = true,
            ),
        )
    }

    // SR-03: un numero che non conosciamo non puo' aggirare la scelta "solo selezionati".
    @Test
    fun `senza numero solo selezionati blocca`() {
        assertFalse(
            RecordingGate.shouldRecord(
                policy = RecordingPolicy.SELECTED_ONLY,
                number = null,
                selectedNumbers = emptyList(),
                isInAddressBook = true,
            ),
        )
    }

    @Test
    fun `senza numero selezionati piu sconosciuti registra`() {
        assertTrue(
            RecordingGate.shouldRecord(
                policy = RecordingPolicy.SELECTED_PLUS_UNKNOWN,
                number = null,
                selectedNumbers = emptyList(),
                isInAddressBook = true,
            ),
        )
        assertTrue(
            RecordingGate.shouldRecord(
                policy = RecordingPolicy.ALL,
                number = null,
                selectedNumbers = emptyList(),
                isInAddressBook = false,
            ),
        )
    }

    @Test
    fun `policy sconosciuta ricade sul default`() {
        assertEquals(RecordingPolicy.SELECTED_PLUS_UNKNOWN, RecordingPolicy.fromKey(null))
        assertEquals(RecordingPolicy.SELECTED_ONLY, RecordingPolicy.fromKey("SELECTED_ONLY"))
    }
}
