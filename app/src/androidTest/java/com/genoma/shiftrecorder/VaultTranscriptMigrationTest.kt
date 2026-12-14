package com.genoma.shiftrecorder

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.TranscriptDao
import com.genoma.shiftrecorder.data.vault.TranscriptEngineName
import com.genoma.shiftrecorder.data.vault.TranscriptEntity
import com.genoma.shiftrecorder.data.vault.TranscriptReason
import com.genoma.shiftrecorder.data.vault.TranscriptStatus
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.data.vault.testing.VaultDatabaseV14
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v14 -> v15 (trascrizioni): il database che l'utente ha gia' sul telefono non deve perdere
 * nulla e la tabella nuova deve funzionare subito. La v14 viene creata davvero da Room con
 * lo schema vecchio, poi si apre la v15 con le migrazioni di produzione.
 */
@RunWith(AndroidJUnit4::class)
class VaultTranscriptMigrationTest {

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val dbName = "migration-14-15-test.db"

    @Before
    fun preparaIlDatabaseVecchio() {
        context.deleteDatabase(dbName)
        val v14 = Room.databaseBuilder(context, VaultDatabaseV14::class.java, dbName).build()
        runBlocking {
            v14.recordingDao().insert(
                RecordingEntity(
                    sessionId = "sessione-trascrizione",
                    shiftId = "turno-1",
                    startedAtEpochMs = 1_765_000_000_000,
                    endedAtEpochMs = 1_765_000_060_000,
                    durationMs = 60_000,
                    phoneNumber = "+390000000001",
                    contactName = "Anna Bianchi",
                    contactSource = "rubrica",
                    engine = "ENHANCED",
                    source = "CALL",
                    filePath = "/data/user/0/app/files/audio/sessione-trascrizione.m4a",
                    fileSizeBytes = 120_000,
                    sha256 = "cd".repeat(32),
                    segmentIndex = 0,
                    interrupted = false,
                    notes = null,
                    createdAtEpochMs = 1_765_000_060_000,
                    labels = "|turno|",
                ),
            )
        }
        v14.close()
    }

    @After
    fun pulisci() {
        context.deleteDatabase(dbName)
    }

    private fun apriV15(): VaultDatabase =
        Room.databaseBuilder(context, VaultDatabase::class.java, dbName)
            .addMigrations(*VaultDatabase.migrations())
            .build()

    @Test
    fun laMigrazioneConservaLeRegistrazioniECreaLaTabellaDelleTrascrizioni() {
        val db = apriV15()
        try {
            runBlocking {
                val records = db.recordingDao().all()
                assertEquals(1, records.size)
                assertEquals("sessione-trascrizione", records[0].sessionId)
                assertEquals("cd".repeat(32), records[0].sha256)

                val dao: TranscriptDao = db.transcriptDao()
                assertEquals(0, dao.count())
                assertNull(dao.byRecording(records[0].id))

                dao.upsert(
                    TranscriptEntity(
                        recordingId = records[0].id,
                        text = "buongiorno questa e una prova di trascrizione",
                        engine = TranscriptEngineName.VOSK,
                        modelVersion = "vosk-model-small-it-0.22",
                        meanConfidence = 0.82,
                        durationMs = records[0].durationMs,
                        createdAtEpochMs = 1_765_000_100_000,
                        status = TranscriptStatus.OK,
                        reason = TranscriptReason.OK,
                    ),
                )
                assertEquals(1, dao.count())
                val saved = dao.byRecording(records[0].id)
                assertNotNull(saved)
                assertEquals(TranscriptStatus.OK, saved!!.status)
                assertEquals(0.82, saved.meanConfidence, 0.0001)
            }
        } finally {
            db.close()
        }
    }
}
