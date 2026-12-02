package com.genoma.shiftrecorder

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.genoma.shiftrecorder.data.vault.MessageEntity
import com.genoma.shiftrecorder.data.vault.RecordingDraft
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.data.vault.VaultRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile

/**
 * Lo ZIP del periodo e' il modo con cui l'utente porta via le prove: deve contenere audio,
 * media dei messaggi e un manifest verificabile. Qui si prova sul database vero (in memoria).
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class ExportZipInstrumentedTest {

    private lateinit var db: VaultDatabase
    private lateinit var repository: VaultRepository
    private lateinit var audio: File
    private lateinit var media: File

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = VaultRepository(db.recordingDao(), db.messageDao(), context)
        audio = File(context.cacheDir, "prova-audio.m4a").apply { writeBytes(ByteArray(2048) { it.toByte() }) }
        media = File(context.cacheDir, "prova-foto.jpg").apply { writeBytes(ByteArray(1024) { (it + 7).toByte() }) }
    }

    @After
    fun tearDown() {
        db.close()
        audio.delete()
        media.delete()
    }

    @Test
    fun loZipContieneAudioMediaEManifestCoerenti() = runBlocking {
        val now = System.currentTimeMillis()
        repository.insert(
            RecordingDraft(
                sessionId = "sessione-prova",
                shiftId = "turno-prova",
                startedAtEpochMs = now - 60_000,
                endedAtEpochMs = now,
                phoneNumber = "+390000000000",
                contactName = "Contatto di prova",
                contactSource = "test",
                engine = "STANDALONE",
                source = "test",
                segmentIndex = 0,
                interrupted = false,
                notes = null,
                file = audio,
            ),
        )
        db.messageDao().insertAll(
            listOf(
                MessageEntity(
                    kind = "WHATSAPP",
                    threadKey = "thread-prova",
                    threadTitle = "Gruppo di prova",
                    sender = "Contatto di prova",
                    outgoing = false,
                    body = "Messaggio con foto",
                    media = true,
                    mediaName = media.name,
                    mediaPath = media.absolutePath,
                    mediaBytes = media.length(),
                    system = false,
                    sentAtEpochMs = now - 30_000,
                    importId = 1,
                    fingerprint = "impronta-prova-1",
                    createdAtEpochMs = now,
                ),
            ),
        )

        val zipFile = repository.exportRange(now - 120_000, now + 1_000, "prova-periodo")
        assertNotNull(zipFile)
        ZipFile(zipFile!!).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            assertTrue("manca il manifest", names.contains("manifest.json"))
            assertTrue("manca recordings.csv", names.contains("recordings.csv"))
            assertTrue("manca messages.csv", names.contains("messages.csv"))
            assertTrue("manca l'audio", names.any { it.startsWith("audio/") })
            val mediaEntry = names.firstOrNull { it.startsWith("messages/media/") }
            assertNotNull("manca il media del messaggio", mediaEntry)
            val manifest = zip.getInputStream(zip.getEntry("manifest.json")!!)
                .bufferedReader().use { it.readText() }
            assertTrue("manifest senza conteggio messaggi", manifest.contains("\"messages_count\": 1"))
            // org.json su Android escapa le "/" come "\/": si confronta il testo normalizzato.
            val normalized = manifest.replace("\\/", "/")
            assertTrue("manifest senza il media ($mediaEntry)", normalized.contains(mediaEntry!!))
        }

        // Un periodo senza voci non crea un file inutile.
        assertNull(repository.exportRange(now + 10_000, now + 20_000, "vuoto"))
    }
}
