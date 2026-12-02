package com.genoma.shiftrecorder.engine.audio

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class EngineFileNamesTest {

    @Test
    fun `withExtension sostituisce l estensione senza duplicarla`() {
        val base = File("/tmp/20261201-0830_3391234567")
        assertEquals("20261201-0830_3391234567.wav", EngineFileNames.withExtension(base, "wav").name)
        assertEquals(
            "20261201-0830_3391234567.m4a",
            EngineFileNames.withExtension(File("/tmp/20261201-0830_3391234567.wav"), "m4a").name,
        )
    }

    @Test
    fun `segment numera dal secondo segmento in poi`() {
        val base = File("/tmp/session")
        assertEquals(base, EngineFileNames.segment(base, 0))
        assertEquals("session-s2", EngineFileNames.segment(base, 1).name)
        assertEquals("session-s3.wav", EngineFileNames.segment(File("/tmp/session.wav"), 2).name)
    }

    // SR-01: due segmenti non devono mai scrivere lo stesso file (il secondo troncherebbe il primo).
    @Test
    fun `segmenti diversi producono file diversi`() {
        val base = File("/tmp/20261201-0830_339")
        val first = EngineFileNames.withExtension(EngineFileNames.segment(base, 0), "m4a")
        val second = EngineFileNames.withExtension(EngineFileNames.segment(base, 1), "m4a")
        val third = EngineFileNames.withExtension(EngineFileNames.segment(base, 2), "m4a")
        assertEquals(listOf("20261201-0830_339.m4a", "20261201-0830_339-s2.m4a", "20261201-0830_339-s3.m4a"),
            listOf(first.name, second.name, third.name))
        assertEquals(3, setOf(first.name, second.name, third.name).size)
    }

    @Test
    fun `sanitize rimuove caratteri non sicuri e limita la lunghezza`() {
        assertEquals("39-339-123-4567", EngineFileNames.sanitize("+39 339/123 4567"))
        assertEquals("rec", EngineFileNames.sanitize("///"))
        assertEquals(60, EngineFileNames.sanitize("a".repeat(120)).length)
    }
}
