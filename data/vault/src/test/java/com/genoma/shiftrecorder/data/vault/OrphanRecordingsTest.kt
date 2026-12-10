package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Recupero dei segmenti rimasti su disco senza riga nel vault.
 *
 * La scrittura nel vault e' uscita dal percorso critico della cattura (2026-12-10): se il processo
 * muore in quella finestra il file resta li', in chiaro e invisibile all'app. Qui si verifica che
 * venga riconosciuto, che i file gia' indicizzati non si tocchino e che la durata stimata sia sana.
 */
class OrphanRecordingsTest {

    @Test
    fun trovaSoloIFileNonIndicizzati() {
        val dir = File.createTempFile("orphans", "").let { f ->
            f.delete()
            File(f.absolutePath + "-dir").apply { mkdirs() }
        }
        try {
            val known = File(dir, "20261210-230332_Registrazione-ambientale.m4a").apply { writeBytes(ByteArray(16)) }
            val fresh = File(dir, "20261210-231500_chiamata.m4a").apply { writeBytes(ByteArray(32)) }
            val other = File(dir, "note.txt").apply { writeText("non audio") }
            assertTrue(known.exists() && fresh.exists() && other.exists())

            val found = OrphanRecordings.find(dir, setOf(known.absolutePath))
            assertEquals(listOf(fresh.absolutePath), found.map { it.absolutePath })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun cartellaAssenteNonEsplode() {
        assertTrue(OrphanRecordings.find(File("non-esiste-123"), emptySet()).isEmpty())
    }

    @Test
    fun durataStimataDalPeso() {
        // 64 kbit/s mono = 8000 byte al secondo: 800.000 byte sono 100 secondi.
        assertEquals(100_000L, OrphanRecordings.estimatedDurationMs(800_000L))
        assertEquals(0L, OrphanRecordings.estimatedDurationMs(0L))
    }
}