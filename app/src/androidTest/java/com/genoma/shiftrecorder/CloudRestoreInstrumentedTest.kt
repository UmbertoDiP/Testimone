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
            val path = request.url.substringAfter("://test")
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
        repository = VaultRepository(db.recordingDao(), db.messageDao(), context)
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
}
