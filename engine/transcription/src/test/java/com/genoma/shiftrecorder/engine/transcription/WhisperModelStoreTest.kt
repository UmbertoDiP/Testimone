package com.genoma.shiftrecorder.engine.transcription

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Il modello whisper non e' un dettaglio: un file troncato o sbagliato produce testo inventato
 * senza errore. Qui si difende il cancello (dimensione esatta + SHA-256) e la pulizia dei parziali.
 */
class WhisperModelStoreTest {

    private lateinit var filesDir: File

    @Before
    fun setUp() {
        filesDir = Files.createTempDirectory("whisper-store").toFile()
    }

    @After
    fun tearDown() {
        filesDir.deleteRecursively()
    }

    @Test
    fun `unknown id ricade sul modello piccolo`() {
        assertEquals(WhisperModelStore.Variant.SMALL, WhisperModelStore.Variant.fromId("non-esiste"))
        assertEquals(WhisperModelStore.Variant.MEDIUM, WhisperModelStore.Variant.fromId("whisper-medium-q5_0"))
    }

    @Test
    fun `modello assente non risulta installato`() {
        assertFalse(WhisperModelStore.isInstalled(filesDir, WhisperModelStore.Variant.SMALL))
    }

    @Test
    fun `file di dimensione diversa non risulta installato`() {
        val root = WhisperModelStore.root(filesDir).apply { mkdirs() }
        File(root, WhisperModelStore.Variant.SMALL.fileName).writeBytes(ByteArray(16))
        assertFalse(WhisperModelStore.isInstalled(filesDir, WhisperModelStore.Variant.SMALL))
    }

    @Test
    fun `sha diverso invalida la verifica`() {
        val root = WhisperModelStore.root(filesDir).apply { mkdirs() }
        val file = File(root, WhisperModelStore.Variant.SMALL.fileName)
        file.writeBytes(ByteArray(32) { it.toByte() })
        assertFalse(WhisperModelStore.verify(file, WhisperModelStore.Variant.SMALL))
    }

    @Test
    fun `lo sha calcolato e' quello di un file noto`() {
        val file = File(filesDir, "noto.bin")
        file.writeBytes("abc".toByteArray())
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            WhisperModelStore.sha256(file),
        )
    }

    @Test
    fun `cleanup toglie i parziali e lascia i modelli interi`() {
        val root = WhisperModelStore.root(filesDir).apply { mkdirs() }
        val part = File(root, "ggml-small-q5_1.bin.part").apply { writeBytes(ByteArray(8)) }
        val model = File(root, "ggml-small-q5_1.bin").apply { writeBytes(ByteArray(8)) }

        WhisperModelStore.cleanup(filesDir)

        assertFalse(part.exists())
        assertTrue(model.exists())
    }
}
