package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

/**
 * La migrazione 14 -> 15 non puo' sbagliare una colonna: qui il DDL della migrazione viene
 * confrontato con i campi veri dell'entita' Room. Se qualcuno aggiunge un campo e non tocca
 * il DDL, questo test fallisce prima che il vault si rompa sul telefono.
 */
class TranscriptSchemaTest {

    private val columns: List<String> = TranscriptEntity::class.java.declaredFields
        .filter { !it.isSynthetic && !Modifier.isStatic(it.modifiers) }
        .map { it.name }

    @Test
    fun ogniCampoDellEntitaEsisteNelDdl() {
        columns.forEach { column ->
            assertTrue("colonna mancante nel DDL: $column", TranscriptSchema.CREATE_TABLE.contains("`$column`"))
        }
    }

    @Test
    fun ilDdlNonHaColonneCheLEntitaNonHa() {
        val declared = Regex("`([A-Za-z0-9_]+)`\\s+(INTEGER|TEXT|REAL)")
            .findAll(TranscriptSchema.CREATE_TABLE)
            .map { it.groupValues[1] }
            .toList()
        assertEquals(columns.sorted(), declared.sorted())
    }

    @Test
    fun leColonneNonNullSonoDichiarateNotNull() {
        // I tipi Kotlin non nullable devono restare NOT NULL: un valore mancante diventa zero
        // silenzioso e la trascrizione sembra valida quando non lo e'.
        val nonNull = listOf(
            "recordingId", "text", "engine", "modelVersion", "meanConfidence",
            "durationMs", "createdAtEpochMs", "status", "reason",
        )
        nonNull.forEach { column ->
            val pattern = Regex("`$column`\\s+(INTEGER|TEXT|REAL)\\s+NOT NULL")
            assertTrue("colonna senza NOT NULL: $column", pattern.containsMatchIn(TranscriptSchema.CREATE_TABLE))
        }
    }

    @Test
    fun lIndiceUnicoEVersoLaRegistrazione() {
        assertTrue(TranscriptSchema.CREATE_INDEX.contains("UNIQUE INDEX"))
        assertTrue(TranscriptSchema.CREATE_INDEX.contains("`recordingId`"))
        assertTrue(TranscriptSchema.CREATE_INDEX.contains(TranscriptSchema.TABLE))
    }

    @Test
    fun gliStatiSonoQuelliDichiaratiDallaMigrazione() {
        assertEquals(listOf("OK", "VUOTA", "ERRORE", "SCARTATA"), TranscriptStatus.ALL)
        assertEquals(TranscriptStatus.ALL.size, TranscriptStatus.ALL.toSet().size)
    }

    @Test
    fun iMotoriSonoDueEMaiVuoti() {
        assertEquals("MLKIT", TranscriptEngineName.MLKIT)
        assertEquals("VOSK", TranscriptEngineName.VOSK)
    }

    @Test
    fun unaTrascrizioneEProntaSoloConStatoOk() {
        val ready = TranscriptEntity(
            recordingId = 7,
            text = "buongiorno questa e una prova",
            engine = TranscriptEngineName.VOSK,
            modelVersion = "vosk-model-small-it-0.22",
            meanConfidence = 0.87,
            durationMs = 10_000,
            createdAtEpochMs = 1_700_000_000_000,
            status = TranscriptStatus.OK,
        )
        assertTrue(ready.isReady)
        assertEquals(0.87, ready.confidenceOrNull!!, 0.0001)
        assertTrue(ready.copy(status = TranscriptStatus.SCARTATA).confidenceOrNull == 0.87)
    }

    @Test
    fun unaConfidenzaNonMisurataNonVieneInventata() {
        val unknown = TranscriptEntity(
            recordingId = 8,
            text = "testo",
            engine = TranscriptEngineName.MLKIT,
            modelVersion = "basic",
            meanConfidence = -1.0,
            durationMs = 4_000,
            createdAtEpochMs = 1L,
            status = TranscriptStatus.OK,
        )
        assertEquals(null, unknown.confidenceOrNull)
    }
}
