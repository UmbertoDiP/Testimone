package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Contratto di immutabilita' delle segnalazioni (A11), verificato sulla SORGENTE del DAO.
 *
 * Perche' sulla sorgente e non sul DB: il modulo `data:vault` non ha Robolectric, e l'invariante
 * che conta e' "nessuna API puo' modificare o cancellare il materiale". Un test che legga il file
 * fallisce appena qualcuno aggiunge un `@Delete` o un `UPDATE` sui campi immutabili, senza bisogno
 * di un database strumentato.
 */
class CaseImmutabilityTest {

    private val daoFile: File
        get() {
            val candidates = listOf(
                File("src/main/java/com/genoma/shiftrecorder/data/vault/CaseDao.kt"),
                File("data/vault/src/main/java/com/genoma/shiftrecorder/data/vault/CaseDao.kt"),
            )
            return candidates.firstOrNull { it.isFile }
                ?: error("CaseDao.kt non trovato dal working dir ${File(".").absolutePath}")
        }

    private val dao: String by lazy {
        // Il testo dei commenti cita "@Delete"/"@Update" per documentare l'invariante: si ignorano.
        daoFile.readText()
            .replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
            .replace(Regex("(?m)^\\s*//.*$"), "")
    }

    @Test
    fun `nessun Delete nel DAO delle segnalazioni`() {
        assertFalse("CaseDao non deve avere @Delete", dao.contains("@Delete"))
        assertFalse("CaseDao non deve avere DELETE FROM", Regex("DELETE\\s+FROM", RegexOption.IGNORE_CASE).containsMatchIn(dao))
    }

    @Test
    fun `nessun Update automatico sulle entita della segnalazione`() {
        assertFalse("CaseDao non deve avere @Update (sostituirebbe righe intere)", dao.contains("@Update"))
    }

    @Test
    fun `l unico update sugli item tocca solo label e notes`() {
        val updates = Regex("UPDATE\\s+case_items\\s+SET([^\"\\n]*)", RegexOption.IGNORE_CASE)
            .findAll(dao)
            .map { it.groupValues[1] }
            .toList()
        assertTrue("deve esistere l'update organizzativo", updates.isNotEmpty())
        for (setClause in updates) {
            val columns = setClause.split(',')
                .map { it.substringBefore('=').trim() }
                .filter { it.isNotEmpty() }
            assertEquals("update sugli item consentito solo su label/notes, trovato: $columns", 2, columns.size)
            assertTrue("label obbligatoria nel SET", columns.any { it == "label" })
            assertTrue("notes obbligatoria nel SET", columns.any { it == "notes" })
        }
    }

    @Test
    fun `l insert degli item ignora i duplicati invece di sovrascrivere`() {
        val insertItem = Regex("@Insert\\(onConflict\\s*=\\s*OnConflictStrategy\\.(\\w+)\\)\\s*\\n\\s*suspend fun insertItem")
            .find(dao)
        assertTrue("insertItem con OnConflictStrategy esplicita", insertItem != null)
        assertEquals(
            "un duplicato (caseId, sha256) non deve sovrascrivere: serve IGNORE",
            "IGNORE",
            insertItem!!.groupValues[1],
        )
    }

    @Test
    fun `i campi immutabili dell item sono presenti e tipizzati`() {
        val entity = listOf(
            File("src/main/java/com/genoma/shiftrecorder/data/vault/CaseEntity.kt"),
            File("data/vault/src/main/java/com/genoma/shiftrecorder/data/vault/CaseEntity.kt"),
        ).firstOrNull { it.isFile }?.readText() ?: error("CaseEntity.kt non trovato")
        for (campo in listOf("sha256: String", "mime: String", "bytes: Long", "sourceRef: String", "addedAtEpochMs: Long", "kind: String", "origin: String")) {
            assertTrue("campo immutabile mancante: $campo", entity.contains(campo))
        }
        assertTrue("chiave esterna al caso", entity.contains("caseId: String"))
    }

    @Test
    fun `la migrazione e additiva e porta la versione a 11`() {
        val db = listOf(
            File("src/main/java/com/genoma/shiftrecorder/data/vault/VaultDatabase.kt"),
            File("data/vault/src/main/java/com/genoma/shiftrecorder/data/vault/VaultDatabase.kt"),
        ).firstOrNull { it.isFile }?.readText() ?: error("VaultDatabase.kt non trovato")
        assertTrue("migrazione 9 -> 10 registrata", db.contains("MIGRATION_9_10"))
        assertTrue("migrazione 10 -> 11 registrata", db.contains("MIGRATION_10_11"))
        assertTrue("CREATE TABLE cases", db.contains("CREATE TABLE IF NOT EXISTS `cases`"))
        assertTrue("CREATE TABLE case_items", db.contains("CREATE TABLE IF NOT EXISTS `case_items`"))
        assertTrue(
            "descrizione additiva su cases",
            db.contains("ALTER TABLE `cases` ADD COLUMN `description`"),
        )
        assertFalse("nessun DROP TABLE nella migrazione", db.contains("DROP TABLE"))
        assertTrue("migrazione 11 -> 12 registrata", db.contains("MIGRATION_11_12"))
        assertTrue(
            "il verdetto di qualita' e' additivo e idempotente",
            db.contains("addColumnIfMissing(\"recordings\", \"quality\"") &&
                db.contains("PRAGMA table_info"),
        )
        assertTrue("migrazione 12 -> 13 registrata", db.contains("MIGRATION_12_13"))
        assertTrue("tabelle di sync registrate", db.contains("SyncOutboxEntity::class"))
        assertTrue("migrazione 13 -> 14 registrata", db.contains("MIGRATION_13_14"))
        assertTrue(
            "lo stato di lettura dei messaggi e' additivo",
            db.contains("ALTER TABLE `messages` ADD COLUMN `readAtEpochMs`"),
        )
        assertTrue("migrazione 14 -> 15 registrata", db.contains("MIGRATION_14_15"))
        assertTrue(
            "la tabella delle trascrizioni e' additiva",
            db.contains("TranscriptSchema.CREATE_TABLE") && db.contains("TranscriptEntity::class"),
        )
        assertTrue("migrazione 15 -> 16 registrata", db.contains("MIGRATION_15_16"))
        assertTrue(
            "il riassunto e' additivo e idempotente",
            db.contains("TranscriptSchema.SUMMARY_COLUMNS") && db.contains("addColumnIfMissing"),
        )
        assertTrue("versione 16", db.contains("version = 16"))
    }

    @Test
    fun `il draft di un item richiede la provenienza e la sorgente`() {
        val draft = CaseItemDraft(
            origin = "phone",
            kind = "audio",
            mime = "audio/mp4",
            sourceRef = "recording:42",
            source = CaseItemSource.TextContent("nota"),
        )
        assertEquals("phone", draft.origin)
        assertEquals("recording:42", draft.sourceRef)
        assertTrue(draft.source is CaseItemSource.TextContent)
    }
}
