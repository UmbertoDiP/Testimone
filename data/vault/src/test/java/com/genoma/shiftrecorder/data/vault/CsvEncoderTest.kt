package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvEncoderTest {

    @Test
    fun `campi semplici restano invariati`() {
        assertEquals("abc", CsvEncoder.escape("abc"))
        assertEquals("", CsvEncoder.escape(null))
    }

    @Test
    fun `virgolette raddoppiate e campi con separatori racchiusi`() {
        assertEquals("\"a,b\"", CsvEncoder.escape("a,b"))
        assertEquals("\"lui disse \"\"ciao\"\"\"", CsvEncoder.escape("lui disse \"ciao\""))
        assertEquals("\"riga1\nriga2\"", CsvEncoder.escape("riga1\nriga2"))
    }

    @Test
    fun `document produce header e righe con CRLF`() {
        val csv = CsvEncoder.document(
            header = listOf("a", "b"),
            rows = listOf(listOf("1", "2,3"), listOf(null, "4")),
        )
        assertEquals("a,b\r\n1,\"2,3\"\r\n,4\r\n", csv)
    }
}
