package com.genoma.shiftrecorder.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/**
 * Cifratura e caricamento: si verifica il container SRB1 vero (non un finto) e le
 * richieste costruite, senza rete. Il test che conta e' il roundtrip: quello che
 * parte si deve poter riaprire con la stessa VMK.
 */
class CloudBackupEngineTest {

    private class RecordingTransport : HttpTransport {
        val requests = mutableListOf<HttpRequest>()
        val uploaded = mutableListOf<Pair<HttpRequest, ByteArray>>()
        val bodies = mutableListOf<Pair<HttpRequest, ByteArray>>()
        var code = 200

        override fun execute(request: HttpRequest): HttpResponse {
            requests += request
            request.body?.let { bodies += request to it }
            return HttpResponse(code, "{\"ok\":true}".toByteArray())
        }

        override fun executeFile(request: HttpRequest, file: File): HttpResponse {
            requests += request
            uploaded += request to file.readBytes()
            return HttpResponse(code, "{\"ok\":true}".toByteArray())
        }
    }

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("cloud-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun uploadBytes_cifra_e_riapre_con_la_stessa_vmk() = withTempDir { dir ->
        val vmk = ByteArray(32) { it.toByte() }
        val transport = RecordingTransport()
        val engine = CloudBackupEngine(
            api = BackupApiClient("https://api.test", transport),
            session = "sess",
            vmk = vmk,
            epoch = 1,
            tempDir = dir,
        )
        val payload = "registrazione di prova".toByteArray()

        val uploaded = engine.uploadBytes("f", payload)

        assertEquals(2, transport.requests.size)
        assertEquals("POST", transport.requests[0].method)
        assertEquals("PUT", transport.requests[1].method)
        assertEquals("Bearer sess", transport.requests[1].headers["authorization"])
        assertEquals(sha256(payload), uploaded.sha256)
        assertTrue(uploaded.id.matches(Regex("^[A-Za-z0-9_-]{8,64}$")))
        assertTrue(uploaded.chunks.isNotEmpty())

        val cipher = transport.uploaded.single().second
        val plain = ByteArrayOutputStream()
        SrbStreamReader(ByteArrayInputStream(cipher), vmk).copyTo(plain)
        assertTrue(payload.contentEquals(plain.toByteArray()))
    }

    @Test
    fun uploadFile_conserva_i_byte_e_le_impronte_dei_chunk() = withTempDir { dir ->
        val vmk = ByteArray(32) { (it * 3).toByte() }
        val transport = RecordingTransport()
        val engine = CloudBackupEngine(BackupApiClient("https://api.test", transport), "sess", vmk, 2, dir)
        val source = File(dir, "audio.m4a")
        val content = ByteArray(300_000) { (it * 7).toByte() }
        source.writeBytes(content)

        val uploaded = engine.uploadFile("f", source, sha256(content))

        assertEquals(sha256(content), uploaded.sha256)
        assertEquals(5, uploaded.chunks.size)
        val cipher = transport.uploaded.single().second
        val plain = ByteArrayOutputStream()
        SrbStreamReader(ByteArrayInputStream(cipher), vmk).copyTo(plain)
        assertTrue(content.contentEquals(plain.toByteArray()))
    }

    @Test
    fun uploadFile_con_impronta_diversa_non_carica_nulla() = withTempDir { dir ->
        val vmk = ByteArray(32)
        val transport = RecordingTransport()
        val engine = CloudBackupEngine(BackupApiClient("https://api.test", transport), "sess", vmk, 1, dir)
        val source = File(dir, "audio.m4a")
        source.writeBytes("contenuto vero".toByteArray())

        try {
            engine.uploadFile("f", source, "00".repeat(32))
            fail("atteso errore di impronta")
        } catch (error: CloudBackupException) {
            assertTrue(error.message!!.contains("impronta"))
        }
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun il_file_chiave_si_apre_con_o_senza_trattini() {
        val vmk = BackupKeyFile.newVmk()
        val sealed = BackupKeyFile.seal(vmk, "ABCD-EFGH-IJKL".toCharArray(), epoch = 1)

        val opened = BackupKeyFile.open(sealed, "abcdefghijkl".toCharArray())

        assertTrue(vmk.contentEquals(opened))
    }

    @Test
    fun uploadRaw_lascia_il_file_chiave_scaricabile_senza_vmk() = withTempDir { dir ->
        val transport = RecordingTransport()
        val engine = CloudBackupEngine(
            BackupApiClient("https://api.test", transport),
            "sess",
            ByteArray(32),
            1,
            dir,
        )
        val keyFile = ByteArray(98) { (it * 11).toByte() }

        val uploaded = engine.uploadRaw("k", keyFile)

        assertEquals(2, transport.requests.size)
        assertEquals("PUT", transport.requests[1].method)
        assertTrue(uploaded.id.startsWith("k-"))
        assertEquals(sha256(keyFile), uploaded.sha256)
        assertTrue(uploaded.chunks.isEmpty())
        assertTrue(keyFile.contentEquals(transport.bodies.last().second))
    }

    @Test
    fun select_salta_gia_caricati_duplicati_e_vuoti() {
        val candidates = listOf(
            CloudCandidate("audio/a", "audio", "/tmp/a", 10, "aa"),
            CloudCandidate("audio/b", "audio", "/tmp/b", 10, "aa"),
            CloudCandidate("audio/c", "audio", "/tmp/c", 0, "bb"),
            CloudCandidate("audio/d", "audio", "/tmp/d", 5, "cc"),
        )

        val selected = CloudBackupPlan.select(candidates, setOf("cc"))

        assertEquals(listOf("audio/a"), selected.map { it.path })
    }

    @Test
    fun indice_ricalca_le_voci_senza_perdere_il_contatto() {
        val entry = CloudIndexEntry(
            id = "f-abc",
            path = "audio/chiamata.m4a",
            kind = "audio",
            sizeBytes = 42,
            sha256 = "ab",
            chunks = listOf("c1", "c2"),
            startedAtEpochMs = 1_000,
            contactName = "Mario",
            phoneNumber = "+39333",
            labels = listOf("cantiere"),
        )

        val parsed = CloudIndex.parse(CloudIndex.toJson(listOf(entry)))

        assertEquals(1, parsed.size)
        assertEquals(entry, parsed.single())
        val snapshot = CloudIndex.snapshot(parsed, listOf(), 1, "dev", 5_000, "snap-1")
        assertEquals("audio/chiamata.m4a", snapshot.files.single().path)
        assertEquals("Mario", snapshot.files.single().contactName)
        assertNull(CloudIndex.parse("non json").firstOrNull())
    }
}
