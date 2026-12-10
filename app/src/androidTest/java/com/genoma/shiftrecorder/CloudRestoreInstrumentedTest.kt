package com.genoma.shiftrecorder

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.genoma.shiftrecorder.cloud.VaultRestore
import com.genoma.shiftrecorder.data.backup.BackupApiClient
import com.genoma.shiftrecorder.data.backup.BackupFileEntry
import com.genoma.shiftrecorder.data.backup.BackupKeyFile
import com.genoma.shiftrecorder.data.backup.BackupManifest
import com.genoma.shiftrecorder.data.backup.BackupSnapshot
import com.genoma.shiftrecorder.data.backup.CloudBackupEngine
import com.genoma.shiftrecorder.data.backup.CloudRestoreEngine
import com.genoma.shiftrecorder.data.backup.HttpRequest
import com.genoma.shiftrecorder.data.backup.HttpResponse
import com.genoma.shiftrecorder.data.backup.HttpTransport
import com.genoma.shiftrecorder.data.backup.RecoveryCode
import com.genoma.shiftrecorder.data.backup.SyncOpWire
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.data.vault.VaultRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/**
 * Il giro completo del cloud sul database vero: carica, ripristina, rimette nel vault.
 * E' la prova che "il telefono si perde" non significa "le prove si perdono".
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class CloudRestoreInstrumentedTest {

    /** Server in memoria: stesse rotte del Worker, nessuna rete. */
    private class FakeServer : HttpTransport {
        val blobs = LinkedHashMap<String, ByteArray>()
        val stamps = LinkedHashMap<String, String>()

        override fun execute(request: HttpRequest): HttpResponse {
            val path = request.url.substringAfter("://test").substringBefore("?")
            return when {
                request.method == "POST" -> {
                    val id = Regex("\"id\"\\s*:\\s*\"([A-Za-z0-9_-]+)\"")
                        .find(request.body?.toString(Charsets.UTF_8) ?: "")
                        ?.groupValues?.get(1) ?: return HttpResponse(400, "{}".toByteArray())
                    blobs[id] = ByteArray(0)
                    stamps[id] = "2026-12-02T10:%02d:00Z".format(stamps.size + 1)
                    HttpResponse(201, """{"ok":true}""".toByteArray())
                }
                request.method == "PUT" && path.endsWith("/blob") -> {
                    val id = path.removePrefix("/api/backups/").removeSuffix("/blob")
                    blobs[id] = request.body ?: ByteArray(0)
                    HttpResponse(200, """{"ok":true}""".toByteArray())
                }
                request.method == "GET" && path == "/api/my/backups" -> {
                    val rows = blobs.keys.joinToString(",") {
                        """{"id":"$it","bytes":${blobs[it]?.size ?: 0},"creato":"${stamps[it]}"}"""
                    }
                    HttpResponse(200, """{"ok":true,"rows":[$rows]}""".toByteArray())
                }
                request.method == "GET" && path.endsWith("/blob") -> {
                    val id = path.removePrefix("/api/backups/").removeSuffix("/blob")
                    HttpResponse(200, blobs[id] ?: return HttpResponse(404, "{}".toByteArray()))
                }
                else -> HttpResponse(404, "{}".toByteArray())
            }
        }

        override fun executeFile(request: HttpRequest, file: File): HttpResponse =
            execute(request.copy(body = file.readBytes()))
    }

    private lateinit var db: VaultDatabase
    private lateinit var repository: VaultRepository
    private lateinit var work: File

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = VaultRepository(
            db.recordingDao(),
            db.messageDao(),
            context,
            db.folderDao(),
            db.caseDao(),
        )
        work = Files.createTempDirectory("ripristino").toFile()
    }

    @After
    fun tearDown() {
        db.close()
        work.deleteRecursively()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun seed(server: FakeServer, code: String, payload: ByteArray): String {
        val vmk = BackupKeyFile.newVmk()
        val sha = sha256(payload)
        val recordsJson = """
            {"schema":"shiftrecorder.vault.v1","count":1,"recordings":[
              {"sessionId":"sessione-1","shiftId":"turno-1",
               "startedAt":"2026-12-01T09:00:00.000+01:00","endedAt":"2026-12-01T09:04:00.000+01:00",
               "phoneNumber":"+390000000000","contactName":"Contatto di prova","contactSource":"test",
               "engine":"STANDALONE","source":"test","segmentIndex":0,"interrupted":false,
               "sha256":"$sha","labels":["prova"],"notes":null}
            ]}
        """.trimIndent().toByteArray()
        val recordsSha = sha256(recordsJson)
        val api = BackupApiClient("https://test", server)
        val engine = CloudBackupEngine(api, "sess", vmk, 1, work)
        engine.uploadRaw("k", BackupKeyFile.seal(vmk, code.toCharArray(), 1, iterations = 10_000))
        engine.uploadBytes("m", BackupManifest.pretty(emptySnapshot()).toByteArray())
        val audio = engine.uploadBytes("f", payload)
        engine.uploadBytes("f", recordsJson)
        engine.uploadBytes(
            "m",
            BackupManifest.pretty(
                BackupSnapshot(
                    snapshotId = "snap-1",
                    deviceId = "device-1",
                    epoch = 1,
                    files = listOf(
                        BackupFileEntry(
                            path = "metadata/recordings.json",
                            kind = "metadata",
                            sizeBytes = recordsJson.size.toLong(),
                            sha256 = recordsSha,
                            chunks = emptyList(),
                        ),
                        BackupFileEntry(
                            path = "audio/sessione-1-s1-chiamata.m4a",
                            kind = "audio",
                            sizeBytes = payload.size.toLong(),
                            sha256 = audio.sha256,
                            chunks = audio.chunks,
                            contactName = "Contatto di prova",
                        ),
                    ),
                    batches = emptyList(),
                    dedupSavedBytes = 0,
                    createdAtEpochMs = 1_766_000_000_000,
                ),
            ).toByteArray(),
        )
        return sha
    }

    private fun emptySnapshot() = BackupSnapshot(
        snapshotId = "snap-0",
        deviceId = "device-1",
        epoch = 1,
        files = emptyList(),
        batches = emptyList(),
        dedupSavedBytes = 0,
        createdAtEpochMs = 1_765_000_000_000,
    )

    @Test
    fun il_ripristino_rimette_le_voci_nel_vault_senza_duplicati() = runBlocking {
        val server = FakeServer()
        val code = RecoveryCode.format(ByteArray(32) { (it + 4).toByte() })
        val payload = "audio di prova del turno".toByteArray()
        val sha = seed(server, code, payload)

        val api = BackupApiClient("https://test", server)
        val engine = CloudRestoreEngine(api, "sess")
        val opened = engine.open(api.myBackups("sess"), code)
        assertEquals(2, opened.entries.size)

        val target = File(work, "restore")
        val result = engine.restore(opened, target)
        assertEquals(2, result.files)

        val summary = VaultRestore.apply(repository, File(work, "vault"), result.restored)
        assertEquals(1, summary.recordings)
        assertEquals(0, summary.missing)

        val stored = repository.all()
        assertEquals(1, stored.size)
        assertEquals(sha, stored[0].sha256)
        assertEquals("Contatto di prova", stored[0].contactName)
        assertTrue("l'audio e' nel vault", File(stored[0].filePath).isFile)

        // Un secondo ripristino non crea doppioni: la stessa impronta si salta.
        val again = VaultRestore.apply(repository, File(work, "vault"), result.restored)
        assertEquals(0, again.recordings)
        assertEquals(1, again.recordingsSkipped)
        assertEquals(1, repository.all().size)
    }

    @Test
    fun ripristino_completo_telefono_nuovo_con_media_gruppi_tombstone_e_due_segnali() = runBlocking {
        val server = FakeServer()
        val code = RecoveryCode.format(ByteArray(32) { (it + 9).toByte() })
        val vmk = BackupKeyFile.newVmk()

        // Fixture:
        // - 2 registrazioni valide + 1 registrazione colpita da tombstone (non deve risorgere)
        // - 3 messaggi (1 testo, 1 OPUS, 1 MP4)
        // - 2 gruppi (folders) + assegnazioni contatto
        val rec1Bytes = "RIFF....WAVEfmt audio-turno-mattina".toByteArray()
        val rec2Bytes = "RIFF....WAVEfmt audio-turno-pomeriggio".toByteArray()
        val recTombBytes = "RIFF....WAVEfmt audio-eliminato-tombstone".toByteArray()
        val opusBytes = byteArrayOf(0x4F, 0x67, 0x67, 0x53, 0x00, 0x02, 0x01, 0x02, 0x03, 0x04)
        val mp4Bytes = byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70, 0x6D, 0x70, 0x34, 0x32)

        val shaRec1 = sha256(rec1Bytes)
        val shaRec2 = sha256(rec2Bytes)
        val shaRecTomb = sha256(recTombBytes)
        val shaOpus = sha256(opusBytes)
        val shaMp4 = sha256(mp4Bytes)

        val recordsJson = """
            {"schema":"shiftrecorder.vault.v1","count":3,"recordings":[
              {"sessionId":"sess-rec-1","shiftId":"turno-1",
               "startedAt":"2026-12-03T08:00:00.000+01:00","endedAt":"2026-12-03T08:05:00.000+01:00",
               "phoneNumber":"+39333000111","contactName":"Cliente Uno","contactSource":"rubrica",
               "engine":"STANDALONE","source":"test","segmentIndex":0,"interrupted":false,
               "sha256":"$shaRec1","labels":["turno-a"],"notes":null},
              {"sessionId":"sess-rec-2","shiftId":"turno-1",
               "startedAt":"2026-12-03T14:00:00.000+01:00","endedAt":"2026-12-03T14:03:00.000+01:00",
               "phoneNumber":"+39333000222","contactName":"Cliente Due","contactSource":"rubrica",
               "engine":"STANDALONE","source":"test","segmentIndex":0,"interrupted":false,
               "sha256":"$shaRec2","labels":["turno-b"],"notes":null},
              {"sessionId":"sess-rec-tomb","shiftId":"turno-1",
               "startedAt":"2026-12-03T18:00:00.000+01:00","endedAt":"2026-12-03T18:01:00.000+01:00",
               "phoneNumber":"+39333000999","contactName":"Voce Eliminata","contactSource":"rubrica",
               "engine":"STANDALONE","source":"test","segmentIndex":0,"interrupted":false,
               "sha256":"$shaRecTomb","labels":[],"notes":null}
            ]}
        """.trimIndent().toByteArray()

        val messagesJson = """
            [
              {"id":"msg-txt-1","kind":"WHATSAPP","thread":"Gruppo Turno A","sender":"Mario",
               "outgoing":false,"body":"Messaggio testo di prova","media":false,
               "sent_at":"2026-12-03T09:10:00.000+01:00"},
              {"id":"msg-opus-2","kind":"WHATSAPP","thread":"Gruppo Turno A","sender":"Anna",
               "outgoing":true,"body":"","media":true,"media_name":"nota_vocale.opus",
               "media_kind":"AUDIO","media_mime":"audio/ogg","media_sha256":"$shaOpus",
               "sent_at":"2026-12-03T09:12:00.000+01:00"},
              {"id":"msg-mp4-3","kind":"WHATSAPP","thread":"Gruppo Turno B","sender":"Luca",
               "outgoing":false,"body":"Video sopralluogo","media":true,"media_name":"clip_turno.mp4",
               "media_kind":"VIDEO","media_mime":"video/mp4","media_sha256":"$shaMp4",
               "sent_at":"2026-12-03T09:15:00.000+01:00"}
            ]
        """.trimIndent().toByteArray()

        val foldersJson = """
            {"schema":"shiftrecorder.folders.v1",
             "folders":[
               {"id":"grp-1","name":"Gruppo Turno A","colorIndex":1,"reserved":false,"archived":false},
               {"id":"grp-2","name":"Gruppo Turno B","colorIndex":2,"reserved":false,"archived":false}
             ],
             "contacts":[
               {"folderId":"grp-1","contactKey":"+39333000111","contactKind":"CALL"},
               {"folderId":"grp-2","contactKey":"+39333000222","contactKind":"CALL"}
             ]}
        """.trimIndent().toByteArray()

        val api = BackupApiClient("https://test", server)
        val backupEngine = CloudBackupEngine(api, "sess", vmk, 1, work)
        backupEngine.uploadRaw("k", BackupKeyFile.seal(vmk, code.toCharArray(), 1, iterations = 10_000))

        val upRec1 = backupEngine.uploadBytes("f", rec1Bytes)
        val upRec2 = backupEngine.uploadBytes("f", rec2Bytes)
        val upRecTomb = backupEngine.uploadBytes("f", recTombBytes)
        val upOpus = backupEngine.uploadBytes("f", opusBytes)
        val upMp4 = backupEngine.uploadBytes("f", mp4Bytes)
        val upRecJson = backupEngine.uploadBytes("f", recordsJson)
        val upMsgJson = backupEngine.uploadBytes("f", messagesJson)
        val upFldJson = backupEngine.uploadBytes("f", foldersJson)

        val entries = listOf(
            BackupFileEntry("metadata/recordings.json", "metadata", recordsJson.size.toLong(), upRecJson.sha256, upRecJson.chunks),
            BackupFileEntry("metadata/messages.json", "metadata", messagesJson.size.toLong(), upMsgJson.sha256, upMsgJson.chunks),
            BackupFileEntry("metadata/folders.json", "metadata", foldersJson.size.toLong(), upFldJson.sha256, upFldJson.chunks),
            BackupFileEntry("audio/sess-rec-1-s1-uno.wav", "audio", rec1Bytes.size.toLong(), upRec1.sha256, upRec1.chunks),
            BackupFileEntry("audio/sess-rec-2-s1-due.wav", "audio", rec2Bytes.size.toLong(), upRec2.sha256, upRec2.chunks),
            BackupFileEntry("audio/sess-rec-tomb-s1-tomb.wav", "audio", recTombBytes.size.toLong(), upRecTomb.sha256, upRecTomb.chunks),
            BackupFileEntry("media/2-nota_vocale.opus", "media", opusBytes.size.toLong(), upOpus.sha256, upOpus.chunks),
            BackupFileEntry("media/3-clip_turno.mp4", "media", mp4Bytes.size.toLong(), upMp4.sha256, upMp4.chunks),
        )
        backupEngine.uploadBytes(
            "m",
            BackupManifest.pretty(
                BackupSnapshot(
                    snapshotId = "snap-full-1",
                    deviceId = "phone-old",
                    epoch = 1,
                    files = entries,
                    batches = emptyList(),
                    dedupSavedBytes = 0L,
                    createdAtEpochMs = 1_766_100_000_000L,
                ),
            ).toByteArray(),
        )

        // Simula telefono nuovo: download, decifratura, tombstone dal sync e reimport
        val restoreEngine = CloudRestoreEngine(api, "sess")
        val opened = restoreEngine.open(api.myBackups("sess"), code)
        assertEquals(8, opened.entries.size)

        val staging = File(work, "staging-new-phone")
        val downloaded = restoreEngine.restore(opened, staging)
        assertEquals(8, downloaded.files)

        val tombstones = VaultRestore.TombstoneIndex.fromOps(
            listOf(
                SyncOpWire(
                    id = "op-tomb-rec",
                    deviceId = "phone-old",
                    entity = "recording_meta",
                    entityId = "sess-rec-tomb",
                    op = "delete",
                    version = 2,
                ),
            ),
        )

        var playedFile: File? = null
        val vaultDir = File(work, "vault-new-phone")
        val summary = VaultRestore.apply(
            vault = repository,
            filesDir = vaultDir,
            restored = downloaded.restored,
            tombstones = tombstones,
            mediaPlaybackProbe = { candidate ->
                val ok = candidate.isFile && candidate.length() > 0L
                if (ok && playedFile == null) playedFile = candidate
                ok
            },
        )
        // Pulizia staging plaintext dopo reimport
        staging.deleteRecursively()

        // Verifica conteggi e assenza del tombstone
        assertEquals(2, summary.recordings)
        assertEquals(3, summary.messages)
        assertEquals(2, summary.folders)
        assertEquals(2, summary.media)
        assertEquals(1, summary.tombstonesSkipped)
        assertEquals(0, summary.missing)

        val storedRecs = repository.all()
        assertEquals(2, storedRecs.size)
        assertTrue("tombstone non deve risorgere", storedRecs.none { it.sessionId == "sess-rec-tomb" })
        assertEquals(setOf(shaRec1, shaRec2), storedRecs.map { it.sha256 }.toSet())

        val storedMsgs = repository.messagesBetween(0L, Long.MAX_VALUE)
        assertEquals(3, storedMsgs.size)
        val opusMsg = storedMsgs.first { it.mediaKind == "AUDIO" }
        val mp4Msg = storedMsgs.first { it.mediaKind == "VIDEO" }
        assertEquals(shaOpus, opusMsg.mediaSha256)
        assertEquals(shaMp4, mp4Msg.mediaSha256)
        assertTrue("file OPUS presente nel vault", opusMsg.mediaPath != null && File(opusMsg.mediaPath!!).isFile)
        assertTrue("file MP4 presente nel vault", mp4Msg.mediaPath != null && File(mp4Msg.mediaPath!!).isFile)

        val storedFolders = repository.allFolders()
        assertEquals(2, storedFolders.size)
        assertEquals(setOf("Gruppo Turno A", "Gruppo Turno B"), storedFolders.map { it.name }.toSet())

        // Verifica assenza plaintext in staging
        assertTrue("staging plaintext rimosso", !staging.exists())

        // Verifica dei 2 segnali finali: righe ripristinate (>0) + file media riprodotto
        assertEquals(7, summary.signals.rowsRestored)
        assertTrue("segnale 1: righe ripristinate > 0", summary.signals.rowsRestored > 0)
        assertTrue("segnale 2: file media riprodotto", summary.signals.mediaPlayed && playedFile != null)
    }
}
