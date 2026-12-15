package com.genoma.shiftrecorder.ui

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

/**
 * Il file scaricato e' l'unica copia che l'utente porta fuori dall'app: nome prevedibile e
 * contenuto nell'ordine dichiarato, sempre. Questi test fissano entrambi.
 */
class TranscriptExportTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val original = Locale.getDefault()

    // 2026-12-15 09:30 UTC: istante fisso, cosi' il nome del file non dipende dall'ora del test.
    private val momento = 1_797_327_000_000L

    private val labels = TranscriptExport.Labels(
        title = "Titolo",
        dateTime = "Data e ora",
        duration = "Durata",
        engine = "Motore",
        confidence = "Confidenza",
        summary = "RIASSUNTO",
        fullText = "TESTO COMPLETO",
    )

    @Before
    fun fissaLaLingua() {
        // Il file segue la lingua del telefono: qui si fissa, altrimenti il decimale cambia col PC.
        Locale.setDefault(Locale.ITALY)
    }

    @After
    fun ripristinaLaLingua() {
        Locale.setDefault(original)
    }

    @Test
    fun ilNomeDelFileHaDataOraETitolo() {
        assertEquals(
            "Testimone_2026-12-15_09-30_Chiamata-con-il-capo.txt",
            TranscriptExport.fileName(momento, "Chiamata con il capo", utc),
        )
    }

    @Test
    fun ilTitoloDiventaUnNomeSicuro() {
        assertEquals("Colloquio-con-annuncio-12", TranscriptExport.safeTitle("Colloquio con annuncio / 12"))
        assertEquals("registrazione", TranscriptExport.safeTitle("   "))
        assertEquals("registrazione", TranscriptExport.safeTitle("///"))
        assertEquals("a-b", TranscriptExport.safeTitle("a---b"))
        assertTrue(TranscriptExport.safeTitle("x".repeat(200)).length <= TranscriptExport.MAX_TITLE_CHARS)
    }

    @Test
    fun ilNomeNonContieneCaratteriVietati() {
        val name = TranscriptExport.fileName(momento, "A/A: B\\C? D*E", utc)
        listOf("/", "\\", ":", "?", "*").forEach { forbidden ->
            assertFalse("contiene $forbidden: $name", name.drop("Testimone_2026-12-15_09-30_".length).contains(forbidden))
        }
        assertTrue(name.endsWith(".txt"))
    }

    @Test
    fun ilContenutoRispettaLOrdine() {
        val content = TranscriptExport.content(
            labels = labels,
            title = "Chiamata con il capo",
            createdAtEpochMs = momento,
            durationLabel = "2:05",
            engineLabel = "Vosk",
            confidenceOrNull = 0.82,
            bullets = listOf("chiamare il cantiere", "confermare il preventivo"),
            text = "Buongiorno, devo chiamare il cantiere.",
            zone = utc,
        )
        val lines = content.lines()
        assertEquals("Titolo: Chiamata con il capo", lines[0])
        assertEquals("Data e ora: 15/12/2026 09:30", lines[1])
        assertEquals("Durata: 2:05", lines[2])
        assertEquals("Motore: Vosk", lines[3])
        assertEquals("Confidenza: 0,82", lines[4])
        assertEquals("", lines[5])
        assertEquals("RIASSUNTO", lines[6])
        assertEquals("• chiamare il cantiere", lines[7])
        assertEquals("• confermare il preventivo", lines[8])
        assertEquals("", lines[9])
        assertEquals("TESTO COMPLETO", lines[10])
        assertEquals("Buongiorno, devo chiamare il cantiere.", lines[11])
    }

    @Test
    fun senzaRiassuntoLaSezioneSparisce() {
        val content = TranscriptExport.content(
            labels = labels,
            title = "Chiamata",
            createdAtEpochMs = momento,
            durationLabel = "0:30",
            engineLabel = "ML Kit",
            confidenceOrNull = null,
            bullets = emptyList(),
            text = "Solo testo.",
            zone = utc,
        )
        assertFalse(content.contains("RIASSUNTO"))
        assertFalse(content.contains("Confidenza"))
        assertTrue(content.contains("TESTO COMPLETO"))
        assertTrue(content.contains("Solo testo."))
    }

    @Test
    fun unTitoloVuotoNonLasciaUnaRigaSenzaValore() {
        val content = TranscriptExport.content(
            labels = labels,
            title = "  ",
            createdAtEpochMs = momento,
            durationLabel = "0:10",
            engineLabel = "Vosk",
            confidenceOrNull = null,
            bullets = listOf("un fatto"),
            text = "testo",
            zone = utc,
        )
        assertEquals("Titolo: ${TranscriptExport.FALLBACK_TITLE}", content.lines()[0])
    }
}
