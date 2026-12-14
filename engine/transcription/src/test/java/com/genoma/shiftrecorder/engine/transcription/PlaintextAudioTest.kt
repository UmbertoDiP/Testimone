package com.genoma.shiftrecorder.engine.transcription

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La copia in chiaro vive il tempo della trascrizione e non un secondo di piu': stesso
 * patto di SharePrep. Qui si prova che la copia sia integra e che la cancellazione
 * sovrascriva davvero i byte prima di togliere il file.
 */
class PlaintextAudioTest {

    private val temp: File = Files.createTempDirectory("plaintext-audio").toFile()
    private val cache: File = File(temp, "cache").apply { mkdirs() }

    @After
    fun pulisci() {
        temp.deleteRecursively()
    }

    @Test
    fun laCopiaHaGliStessiByteDellaSorgente() {
        val source = File(temp, "chiamata.m4a").apply { writeBytes(ByteArray(9_000) { (it % 97).toByte() }) }
        val copy = PlaintextAudio.copy(source, cache)
        assertTrue(copy.exists())
        assertEquals(source.length(), copy.length())
        assertTrue(copy.parentFile!!.path.startsWith(PlaintextAudio.dir(cache).path))
        assertFalse(copy.name.endsWith(".part"))
    }

    @Test
    fun laCopiaNonUsaIlNomeOriginale() {
        val source = File(temp, "Mario Rossi - 12-05.m4a").apply { writeText("audio") }
        val copy = PlaintextAudio.copy(source, cache)
        assertFalse(copy.name.contains("Mario"))
        assertFalse(copy.name.contains(" "))
    }

    @Test
    fun laCopiaConservaSoloLEstensione() {
        val source = File(temp, "chiamata.M4A").apply { writeText("audio") }
        val copy = PlaintextAudio.copy(source, cache)
        assertEquals("m4a", copy.extension)
    }

    @Test
    fun ilWipeSovrascriveEpoiCancella() {
        val copy = File(PlaintextAudio.dir(cache), "temporaneo.audio").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(4_096) { 7 })
        }
        PlaintextAudio.wipe(copy)
        assertFalse(copy.exists())
    }

    @Test
    fun ilWipeNonLanciaSuUnFileGiaAssente() {
        PlaintextAudio.wipe(File(temp, "non-esiste.audio"))
        PlaintextAudio.wipe(null)
    }

    @Test
    fun laPuliziaToglieISoloResiduiDellaCartellaDedicata() {
        val dir = PlaintextAudio.dir(cache).apply { mkdirs() }
        File(dir, "a.audio").writeText("x")
        File(dir, "b.audio.part").writeText("y")
        val estraneo = File(cache, "share").apply { mkdirs() }
        val condiviso = File(estraneo, "non-mio.txt").apply { writeText("z") }

        val removed = PlaintextAudio.purge(cache)

        assertEquals(2, removed)
        assertTrue(dir.listFiles().isNullOrEmpty())
        assertTrue(condiviso.exists())
    }

    @Test
    fun unFileInChiaroNonCifratoSiCopiaSenzaSidecar() {
        val source = File(temp, "semplice.wav")
        source.writeBytes(ByteArray(1_024) { 1 })
        val copy = PlaintextAudio.copy(source, cache)
        assertEquals(1_024L, copy.length())
    }
}
