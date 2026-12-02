package com.genoma.shiftrecorder

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.genoma.shiftrecorder.data.vault.FolderContactEntity
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.data.vault.testing.VaultDatabaseV5
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v5 -> v6 (fascicoli): il database che l'utente ha gia' sul telefono non deve perdere nulla.
 * La v5 viene creata davvero da Room (stesse entita', senza fascicoli), poi si apre la v6
 * con le migrazioni di produzione. Non e' una simulazione: e' lo stesso percorso dell'update.
 */
@RunWith(AndroidJUnit4::class)
class VaultMigrationTest {

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val dbName = "migration-5-6-test.db"

    @Before
    fun preparaIlDatabaseVecchio() {
        context.deleteDatabase(dbName)
        val v5 = Room.databaseBuilder(context, VaultDatabaseV5::class.java, dbName).build()
        runBlocking {
            v5.recordingDao().insert(
                RecordingEntity(
                    sessionId = "sessione-1",
                    shiftId = "turno-1",
                    startedAtEpochMs = 1_764_600_000_000,
                    endedAtEpochMs = 1_764_600_060_000,
                    durationMs = 60_000,
                    phoneNumber = "+390000000000",
                    contactName = "Mario Rossi",
                    contactSource = "rubrica",
                    engine = "ENHANCED",
                    source = "CALL",
                    filePath = "/data/user/0/app/files/audio/sessione-1.m4a",
                    fileSizeBytes = 98_765,
                    sha256 = "ab".repeat(32),
                    segmentIndex = 0,
                    interrupted = false,
                    notes = null,
                    createdAtEpochMs = 1_764_600_060_000,
                    labels = "|turno|",
                ),
            )
        }
        v5.close()
    }

    @After
    fun pulisci() {
        context.deleteDatabase(dbName)
    }

    private fun apriV6(): VaultDatabase =
        Room.databaseBuilder(context, VaultDatabase::class.java, dbName)
            .addMigrations(*VaultDatabase.migrations())
            .build()

    @Test
    fun laMigrazioneConservaLeRegistrazioniECreaIlFascicoloPrincipale() {
        val db = apriV6()
        try {
            runBlocking {
                // La registrazione c'era prima e deve esserci dopo, con lo stesso hash.
                val records = db.recordingDao().all()
                assertEquals(1, records.size)
                assertEquals("sessione-1", records[0].sessionId)
                assertEquals("ab".repeat(32), records[0].sha256)
                assertEquals(listOf("turno"), records[0].labelList)

                // Il fascicolo predefinito esiste: nessuna voce resta senza casa.
                val folders = db.folderDao().all()
                assertEquals(1, folders.size)
                assertEquals("folder_default_main", folders[0].id)
                assertEquals("Lavoro principale", folders[0].name)
                assertTrue(!folders[0].archived)
                assertTrue(!folders[0].reserved)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun ilFascicoloPredefinitoAccettaContattiSenzaDuplicati() {
        val db = apriV6()
        try {
            runBlocking {
                repeat(2) {
                    db.folderDao().linkContact(
                        FolderContactEntity(
                            folderId = "folder_default_main",
                            contactKey = "mario.rossi@example.test",
                            contactKind = "PHONE",
                            createdAtEpochMs = 1_764_600_060_000,
                        ),
                    )
                }
                val contatti = db.folderDao().observeContacts("folder_default_main").first()
                assertEquals(1, contatti.size)
                assertEquals("mario.rossi@example.test", contatti[0].contactKey)
            }
        } finally {
            db.close()
        }
    }
}
