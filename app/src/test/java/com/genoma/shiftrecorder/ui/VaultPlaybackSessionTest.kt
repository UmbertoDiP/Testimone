package com.genoma.shiftrecorder.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

class VaultPlaybackSessionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `sotto soglia 20MB usa buffer in RAM e azzera su dispose senza file temporanei`() {
        val cacheDir = tempFolder.newFolder("cache")
        val source = tempFolder.newFile("nota.m4a")
        val payload = "ftypM4A_test_payload_seek_0123456789".toByteArray()
        var exposedBuffer: ByteArray? = null

        val session = VaultPlaybackSession(
            file = source,
            cacheDir = cacheDir,
            inMemoryThresholdBytes = 1024L,
            decryptToBytes = {
                payload.copyOf().also { exposedBuffer = it }
            },
            openDecryptStream = { ByteArrayInputStream(ByteArray(0)) },
            plaintextLengthFn = { payload.size.toLong() },
        )

        assertEquals(payload.size.toLong(), session.ensurePrepared())
        assertFalse(session.usesTempFile)

        val tail = ByteArray(10)
        val n = session.readAt(payload.size.toLong() - 10L, tail, 0, tail.size)
        assertEquals(10, n)
        assertArrayEquals(payload.copyOfRange(payload.size - 10, payload.size), tail)

        session.dispose()
        assertTrue(exposedBuffer!!.all { it == 0.toByte() })
        val tmpDir = File(cacheDir, VaultPlaybackSession.TEMP_DIR_NAME)
        assertTrue(!tmpDir.exists() || tmpDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun `sopra soglia decifra in cacheDir con random-access seek e cancella il temporaneo su dispose`() {
        val cacheDir = tempFolder.newFolder("cache_large")
        val source = tempFolder.newFile("turno_lungo.m4a")
        val payload = ByteArray(256) { idx -> (idx % 251).toByte() }

        val session = VaultPlaybackSession(
            file = source,
            cacheDir = cacheDir,
            inMemoryThresholdBytes = 64L,
            decryptToBytes = { error("Non deve allocare tutto in RAM sopra soglia") },
            openDecryptStream = { ByteArrayInputStream(payload) },
            plaintextLengthFn = { payload.size.toLong() },
        )

        assertEquals(payload.size.toLong(), session.ensurePrepared())
        assertTrue(session.usesTempFile)

        val tmpDir = File(cacheDir, VaultPlaybackSession.TEMP_DIR_NAME)
        assertEquals(1, tmpDir.listFiles()?.size ?: 0)

        val slice = ByteArray(32)
        val read = session.readAt(120L, slice, 0, slice.size)
        assertEquals(32, read)
        assertArrayEquals(payload.copyOfRange(120, 152), slice)

        session.dispose()
        assertEquals(0, tmpDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `purgeOrphanedTempFiles rimuove file residui da crash precedenti`() {
        val cacheDir = tempFolder.newFolder("cache_orphan")
        val tmpDir = File(cacheDir, VaultPlaybackSession.TEMP_DIR_NAME).apply { mkdirs() }
        val orphan = File(tmpDir, "old.media").apply { writeBytes("segreto".toByteArray()) }
        assertTrue(orphan.exists())

        VaultPlaybackSession.purgeOrphanedTempFiles(cacheDir)
        assertFalse(orphan.exists())
    }
}
