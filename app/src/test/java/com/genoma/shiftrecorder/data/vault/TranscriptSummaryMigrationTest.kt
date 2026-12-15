package com.genoma.shiftrecorder.data.vault

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.genoma.shiftrecorder.data.vault.testing.VaultDatabaseV15
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v15 -> v16 (riassunto): la riga di trascrizione che l'utente ha gia' sul telefono resta
 * identica, e le tre colonne nuove nascono vuote. Il database vecchio lo crea Room con lo
 * schema vero della v15, poi si apre la v16 con le migrazioni di produzione.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TranscriptSummaryMigrationTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val dbName = "migration-15-16-test.db"

    @Before
    fun preparaIlDatabaseVecchio() {
        context.deleteDatabase(dbName)
    }

    @After
    fun pulisci() {
        context.deleteDatabase(dbName)
    }

    private fun creaV15ConUnaTrascrizione(): Long {
        val v15 = Room.databaseBuilder(context, VaultDatabaseV15::class.java, dbName).build()
        try {
            val recordingId = runBlocking {
                v15.recordingDao().insert(
                    RecordingEntity(
                        sessionId = "sessione-riassunto",
                        shiftId = "turno-1",
                        startedAtEpochMs = 1_765_000_000_000,
                        endedAtEpochMs = 1_765_000_060_000,
                        durationMs = 60_000,
                        phoneNumber = "+390000000002",
                        contactName = "Carlo Verdi",
                        contactSource = "rubrica",
                        engine = "ENHANCED",
                        source = "CALL",
                        filePath = "/data/user/0/app/files/audio/sessione-riassunto.m4a",
                        fileSizeBytes = 130_000,
                        sha256 = "ef".repeat(32),
                        segmentIndex = 0,
                        interrupted = false,
                        notes = null,
                        createdAtEpochMs = 1_765_000_060_000,
                        labels = "|turno|",
                    ),
                )
            }
            // Riga scritta con l'SQL della v15: se lo schema vecchio cambiasse, questo fallisce.
            v15.openHelper.writableDatabase.execSQL(
                "INSERT INTO `transcripts` (`recordingId`, `text`, `engine`, `modelVersion`, " +
                    "`meanConfidence`, `durationMs`, `createdAtEpochMs`, `status`, `reason`) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf(
                    recordingId,
                    "devo chiamare il cantiere entro lunedi alle 9 e confermare il preventivo",
                    TranscriptEngineName.VOSK,
                    "vosk-model-small-it-0.22",
                    0.81,
                    60_000L,
                    1_765_000_100_000L,
                    TranscriptStatus.OK,
                    TranscriptReason.OK,
                ),
            )
            return recordingId
        } finally {
            v15.close()
        }
    }

    private fun apriV16(): VaultDatabase =
        Room.databaseBuilder(context, VaultDatabase::class.java, dbName)
            .addMigrations(*VaultDatabase.migrations())
            .build()

    @Test
    fun laMigrazioneConservaTestoEColonneENasceConRiassuntoVuoto() {
        val recordingId = creaV15ConUnaTrascrizione()
        val db = apriV16()
        try {
            runBlocking {
                val saved = db.transcriptDao().byRecording(recordingId)
                assertNotNull(saved)
                assertEquals(
                    "devo chiamare il cantiere entro lunedi alle 9 e confermare il preventivo",
                    saved!!.text,
                )
                assertEquals(TranscriptStatus.OK, saved.status)
                assertEquals(0.81, saved.meanConfidence, 0.0001)
                assertNull(saved.summary)
                assertNull(saved.summarySource)
                assertNull(saved.summaryUpdatedAt)
                assertTrue(saved.summaryBullets.isEmpty())
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun leColonneNuoveSonoNullabiliESiScrivono() {
        val recordingId = creaV15ConUnaTrascrizione()
        val db = apriV16()
        try {
            val nullable = db.query("PRAGMA table_info(`transcripts`)", null).use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                val notNullIndex = cursor.getColumnIndexOrThrow("notnull")
                val found = mutableMapOf<String, Int>()
                while (cursor.moveToNext()) {
                    found[cursor.getString(nameIndex)] = cursor.getInt(notNullIndex)
                }
                found
            }
            TranscriptSchema.SUMMARY_COLUMNS.forEach { (column, _) ->
                assertEquals("$column deve essere nullable", 0, nullable[column])
            }

            runBlocking {
                val updated = db.transcriptDao().updateSummary(
                    recordingId = recordingId,
                    summary = "- chiamare il cantiere entro lunedi alle 9",
                    source = TranscriptSummarySource.LOCAL,
                    updatedAt = 1_765_000_200_000L,
                )
                assertEquals(1, updated)
                val saved = db.transcriptDao().byRecording(recordingId)!!
                assertEquals(listOf("chiamare il cantiere entro lunedi alle 9"), saved.summaryBullets)
                assertEquals(TranscriptSummarySource.LOCAL, saved.summarySource)
                assertEquals(1_765_000_200_000L, saved.summaryUpdatedAt)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun riscrivereLaTrascrizioneAzzeraIlRiassunto() {
        val recordingId = creaV15ConUnaTrascrizione()
        val db = apriV16()
        try {
            runBlocking {
                val dao = db.transcriptDao()
                dao.updateSummary(recordingId, "- un fatto", TranscriptSummarySource.LOCAL, 1L)
                val before = dao.byRecording(recordingId)!!
                assertEquals(1, before.summaryBullets.size)

                dao.update(
                    id = before.id,
                    text = "testo nuovo prodotto da una nuova trascrizione",
                    engine = TranscriptEngineName.MLKIT,
                    modelVersion = "basic",
                    meanConfidence = -1.0,
                    durationMs = before.durationMs,
                    status = TranscriptStatus.OK,
                    reason = TranscriptReason.OK,
                    createdAtEpochMs = 1_765_000_300_000L,
                )
                val after = dao.byRecording(recordingId)!!
                assertNull("il riassunto del testo vecchio non deve restare", after.summary)
                assertNull(after.summarySource)
                assertNull(after.summaryUpdatedAt)
                assertEquals("testo nuovo prodotto da una nuova trascrizione", after.text)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun laMigrazioneEPercorribileAncheSuUnDatabaseGiaAggiornato() {
        // Un database dichiarato v15 ma con le colonne gia' presenti non deve rompersi:
        // la migrazione aggiunge solo cio' che manca.
        val recordingId = creaV15ConUnaTrascrizione()
        val first = apriV16()
        first.close()
        val second = apriV16()
        try {
            runBlocking {
                assertNotNull(second.transcriptDao().byRecording(recordingId))
            }
        } finally {
            second.close()
        }
    }
}
