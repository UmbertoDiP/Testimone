package com.genoma.shiftrecorder.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/**
 * Ripristino vero: si carica con [CloudBackupEngine] e si riscarica con
 * [CloudRestoreEngine] dallo stesso finto server. Il giro completo e' l'unica
 * prova che cifratura, manifest e percorsi combaciano.
 */
class CloudRestoreEngineTest {

    /** Server in memoria: POST/PUT scrivono, GET restituisce. Nessuna rete. */
    private class FakeServer : HttpTransport {
        val blobs = LinkedHashMap<String, ByteArray>()
        val createdAt = LinkedHashMap<String, String>()
        var tamper: String? = null

        override fun execute(request: HttpRequest): HttpResponse {
            // Il client puo' aggiungere query string (?limit=...): il finto server guarda il path.
            val path = request.url.substringAfter("://api.test").substringBefore("?")
            return when {
                request.method == "POST" && path == "/api/backups" -> {
                    val id = idFromBody(request)
                    blobs[id] = ByteArray(0)
                    createdAt[id] = stamp(createdAt.size + 1)
                    HttpResponse(201, """{"ok":true}""".toByteArray())
                }
                request.method == "PUT" && path.endsWith("/blob") -> {
                    val id = path.removePrefix("/api/backups/").removeSuffix("/blob")
                    blobs[id] = request.body ?: ByteArray(0)
                    HttpResponse(200, """{"ok":true}""".toByteArray())
                }
                request.method == "GET" && path == "/api/my/backups" -> {
                    val rows = blobs.keys.joinToString(",") { id ->
                        """{"id":"$id","bytes":${blobs[id]?.size ?: 0},"creato":"${createdAt[id]}"}"""
                    }
                    HttpResponse(200, """{"ok":true,"rows":[$rows]}""".toByteArray())
                }
                request.method == "GET" && path.endsWith("/blob") -> {
                    val id = path.removePrefix("/api/backups/").removeSuffix("/blob")
                    val data = blobs[id]?.copyOf() ?: return HttpResponse(404, "{}".toByteArray())
                    if (id == tamper) data[data.size - 1] = (data[data.size - 1].toInt() xor 0xFF).toByte()
                    HttpResponse(200, data)
                }
                else -> HttpResponse(404, "{}".toByteArray())
            }
        }

        override fun executeFile(request: HttpRequest, file: File): HttpResponse =
            execute(request.copy(body = file.readBytes()))

        private fun idFromBody(request: HttpRequest): String {
            val text = request.body?.toString(Charsets.UTF_8) ?: ""
            return Regex("\"id\"\\s*:\\s*\"([A-Za-z0-9_-]+)\"").find(text)?.groupValues?.get(1)
                ?: throw IllegalStateException("id assente: $text")
        }

        private fun stamp(index: Int): String = "2026-12-02T10:%02d:00Z".format(index)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("restore-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun manifest(files: List<BackupFileEntry>): String = BackupManifest.pretty(
        BackupSnapshot(
            snapshotId = "snap-1",
            deviceId = "device-1",
            epoch = 1,
            files = files,
            batches = emptyList(),
            dedupSavedBytes = 0,
            createdAtEpochMs = 1_766_000_000_000,
        ),
    )

    /** Prepara il cloud: chiave grezza, un file cifrato e il manifest. */
    private fun seed(
        server: FakeServer,
        vmk: ByteArray,
        code: String,
        payload: ByteArray,
        path: String = "audio/sessione-s1-20261202.m4a",
    ): BackupFileEntry {
        val dir = Files.createTempDirectory("restore-seed").toFile()
        try {
            val api = BackupApiClient("https://api.test", server)
            val engine = CloudBackupEngine(api, "sess", vmk, 1, dir)
            engine.uploadRaw("k", BackupKeyFile.seal(vmk, code.toCharArray(), 1, iterations = 10_000))
            engine.uploadBytes("m", manifest(emptyList()).toByteArray()) // manifest provvisorio, poi quello vero
            val uploaded = engine.uploadBytes("f", payload)
            val entry = BackupFileEntry(
                path = path,
                kind = "audio",
                sizeBytes = payload.size.toLong(),
                sha256 = uploaded.sha256,
                chunks = uploaded.chunks,
            )
            engine.uploadBytes("m", manifest(listOf(entry)).toByteArray())
            return entry
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun il_giro_completo_riapre_il_file_con_il_codice() = withTempDir { dir ->
        val server = FakeServer()
        val vmk = ByteArray(32) { (it * 3).toByte() }
        val code = RecoveryCode.format(ByteArray(32) { (it + 7).toByte() })
        val payload = "chiamata del turno, contenuto di prova".toByteArray()
        val entry = seed(server, vmk, code, payload)

        val api = BackupApiClient("https://api.test", server)
        val rows = api.myBackups("sess")
        assertEquals(4, rows.size)

        val restore = CloudRestoreEngine(api, "sess")
        val opened = restore.open(rows, code)
        assertEquals(1, opened.entries.size)
        assertEquals(entry.sha256, opened.entries[0].sha256)

        val target = File(dir, "restore")
        var lastDone = 0
        var lastTotal = 0
        val result = restore.restore(opened, target) { done, total -> lastDone = done; lastTotal = total }

        assertEquals(1, result.files)
        assertEquals(0, result.skipped)
        assertEquals(payload.size.toLong(), result.bytes)
        assertEquals(1, lastDone)
        assertEquals(1, lastTotal)
        assertArrayEquals(payload, File(target, entry.path).readBytes())

        // Ripetere non riscarica: il file c'e' gia' con la stessa impronta.
        val again = restore.restore(opened, target)
        assertEquals(0, again.files)
        assertEquals(1, again.skipped)
    }

    @Test
    fun codice_errato_non_apre_nulla() = withTempDir { dir ->
        val server = FakeServer()
        val vmk = ByteArray(32) { it.toByte() }
        val good = RecoveryCode.format(ByteArray(32) { (it + 1).toByte() })
        val bad = RecoveryCode.format(ByteArray(32) { (it + 2).toByte() })
        seed(server, vmk, good, "contenuto".toByteArray())

        val api = BackupApiClient("https://api.test", server)
        try {
            CloudRestoreEngine(api, "sess").open(api.myBackups("sess"), bad)
            fail("un codice errato non deve aprire il backup")
        } catch (error: RestoreException) {
            assertEquals("wrong_code", error.code)
        }
    }

    @Test
    fun un_blob_manomesso_ferma_il_ripristino() = withTempDir { dir ->
        val server = FakeServer()
        val vmk = ByteArray(32) { (it * 2).toByte() }
        val code = RecoveryCode.format(ByteArray(32) { (it + 9).toByte() })
        val entry = seed(server, vmk, code, "contenuto integro".toByteArray())
        server.tamper = CloudBackupPlan.remoteId("f", entry.sha256)

        val api = BackupApiClient("https://api.test", server)
        val restore = CloudRestoreEngine(api, "sess")
        val opened = restore.open(api.myBackups("sess"), code)
        try {
            restore.restore(opened, File(dir, "restore"))
            fail("un file manomesso non deve passare")
        } catch (error: RestoreException) {
            // Il tag GCM cade prima dell'hash: entrambi sono "non passare", mai un file scritto.
            assertTrue(error.code in setOf("corrupt", "hash_mismatch"))
        }
        val written = File(File(dir, "restore"), entry.path)
        assertTrue("nessun file sbagliato sul disco", !written.exists())
    }

    @Test
    fun un_percorso_che_esce_dalla_cartella_e_rifiutato() {
        try {
            RestoreManifest.safePath("../../etc/passwd")
            fail("un percorso con .. deve essere rifiutato")
        } catch (error: RestoreException) {
            assertEquals("bad_path", error.code)
        }
        assertEquals("audio/file.m4a", RestoreManifest.safePath("audio\\file.m4a"))
    }

    @Test
    fun senza_backup_il_ripristino_lo_dice() {
        val api = BackupApiClient("https://api.test", FakeServer())
        try {
            CloudRestoreEngine(api, "sess").open(emptyList(), "AAAA")
            fail("senza righe deve fallire")
        } catch (error: RestoreException) {
            assertEquals("no_backup", error.code)
        }
    }

    @Test
    fun il_manifest_si_legge_dal_formato_scritto_dal_backup() {
        val entry = BackupFileEntry(
            path = "audio/s1-s1-x.m4a",
            kind = "audio",
            sizeBytes = 12,
            sha256 = "a".repeat(64),
            chunks = listOf("c1", "c2"),
            startedAtEpochMs = 1_766_000_000_000,
            contactName = "Contatto",
            phoneNumber = "+390000000000",
            labels = listOf("prova"),
        )
        val parsed = RestoreManifest.parse(manifest(listOf(entry)))
        assertEquals(1, parsed.size)
        assertEquals(entry, parsed[0])
        assertNotNull(parsed[0].startedAtEpochMs)
    }
}
