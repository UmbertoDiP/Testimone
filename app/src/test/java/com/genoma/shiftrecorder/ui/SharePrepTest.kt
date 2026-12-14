package com.genoma.shiftrecorder.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * La condivisione prepara una copia in cache: nome, MIME e scadenza non devono mai
 * lasciare l'app con un file illeggibile per il destinatario.
 */
class SharePrepTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `il nome della copia non contiene separatori ne caratteri di controllo`() {
        val name = SharePrep.fileName("../../etichetta/nota\u0000.m4a", "vault.m4a")

        assertFalse(name.contains("/"))
        assertFalse(name.contains("\\"))
        assertFalse(name.contains("\u0000"))
        assertTrue(name.endsWith("nota.m4a"))
    }

    @Test
    fun `senza nome usa quello del file e poi un fallback fisso`() {
        assertEquals("vault.m4a", SharePrep.fileName("   ", "vault.m4a"))
        assertEquals("file", SharePrep.fileName(null, null))
    }

    @Test
    fun `il nome resta corto come nel salvataggio in Download`() {
        assertEquals(120, SharePrep.fileName("a".repeat(500), "vault.m4a").length)
    }

    @Test
    fun `il MIME dell intent non e mai vuoto ne jolly`() {
        assertEquals("audio/mp4", SharePrep.mimeOrDefault(" audio/mp4 "))
        assertEquals("video/mp4", SharePrep.mimeOrDefault("video/mp4"))
        assertEquals("application/octet-stream", SharePrep.mimeOrDefault(""))
        assertEquals("application/octet-stream", SharePrep.mimeOrDefault(null))
        assertEquals("application/octet-stream", SharePrep.mimeOrDefault("*/*"))
    }

    @Test
    fun `la copia sta in cacheDir share ed e identica alla sorgente`() {
        val cacheDir = tempFolder.newFolder("cache")
        val source = tempFolder.newFile("nota.m4a").apply { writeBytes(PAYLOAD) }

        val copy = SharePrep.copyTo(cacheDir, source, SharePrep.fileName("nota.m4a", source.name))

        assertEquals(File(cacheDir, SharePrep.DIR_NAME), copy.parentFile)
        assertTrue(copy.readBytes().contentEquals(PAYLOAD))
        assertTrue(source.exists())
        assertTrue(source.readBytes().contentEquals(PAYLOAD))
        assertFalse(File(copy.parentFile, "${copy.name}.part").exists())
    }

    @Test
    fun `prune cancella le copie vecchie e tiene quelle fresche`() {
        val cacheDir = tempFolder.newFolder("cache-prune")
        val now = System.currentTimeMillis()
        val root = SharePrep.dir(cacheDir).apply { mkdirs() }
        val old = File(root, "vecchia.m4a").apply { writeBytes(PAYLOAD) }
            .apply { setLastModified(now - SharePrep.MAX_AGE_MS - 60_000) }
        val fresh = File(root, "fresca.m4a").apply { writeBytes(PAYLOAD) }
            .apply { setLastModified(now - 60_000) }
        val exactlyADay = File(root, "limite.m4a").apply { writeBytes(PAYLOAD) }
            .apply { setLastModified(now - SharePrep.MAX_AGE_MS) }

        val removed = SharePrep.prune(cacheDir, SharePrep.MAX_AGE_MS, now)

        assertEquals(1, removed)
        assertFalse(old.exists())
        assertTrue(fresh.exists())
        assertTrue(exactlyADay.exists())
    }

    @Test
    fun `prune su una cache senza copie non fa nulla`() {
        assertEquals(0, SharePrep.prune(tempFolder.newFolder("cache-vuota")))
    }

    private companion object {
        val PAYLOAD = ByteArray(4096) { idx -> (idx * 31 % 251).toByte() }
    }
}
