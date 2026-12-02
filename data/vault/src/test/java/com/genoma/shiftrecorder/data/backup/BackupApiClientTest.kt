package com.genoma.shiftrecorder.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Client del worker: si verifica la richiesta costruita e la lettura della risposta,
 * senza rete (il trasporto e' un finto che registra le chiamate).
 */
class BackupApiClientTest {

    private class FakeTransport(
        private val answers: MutableList<HttpResponse> = mutableListOf(),
    ) : HttpTransport {
        val requests = mutableListOf<HttpRequest>()

        fun reply(code: Int, body: String) {
            answers += HttpResponse(code, body.toByteArray())
        }

        fun replyBytes(code: Int, body: ByteArray) {
            answers += HttpResponse(code, body)
        }

        override fun execute(request: HttpRequest): HttpResponse {
            requests += request
            return answers.removeFirstOrNull() ?: throw IllegalStateException("nessuna risposta preparata")
        }
    }

    private fun client(transport: FakeTransport) = BackupApiClient("https://api.test/", transport)

    @Test
    fun login_legge_sessione_ruolo_e_email_mascherata() {
        val transport = FakeTransport()
        transport.reply(200, """{"ok":true,"session":"s1.s2","role":"admin","expires_at":"2026-12-09T10:00:00Z","email_masked":"t***@e***.test"}""")
        val session = client(transport).loginWithIdToken("id.token.here")

        assertEquals("s1.s2", session.token)
        assertEquals("admin", session.role)
        assertTrue(session.isAdmin)
        assertEquals("t***@e***.test", session.emailMasked)
        assertEquals("/api/auth/google", java.net.URI(transport.requests[0].url).path)
        assertEquals("POST", transport.requests[0].method)
        assertEquals("application/json", transport.requests[0].headers["content-type"])
        val body = transport.requests[0].body!!.toString(Charsets.UTF_8)
        assertEquals("""{"id_token":"id.token.here"}""", body)
    }

    @Test
    fun login_senza_sessione_esplode_con_codice() {
        val transport = FakeTransport()
        transport.reply(200, """{"ok":true}""")
        try {
            client(transport).loginWithIdToken("x")
            fail("atteso errore")
        } catch (error: BackupApiException) {
            assertEquals("missing_session", error.code)
        }
    }

    @Test
    fun create_backup_manda_metadati_e_token() {
        val transport = FakeTransport()
        transport.reply(201, """{"ok":true,"id":"snap-1","created":true}""")
        client(transport).createBackup("sess", "snap-1", 4096, "ab".repeat(32))

        val request = transport.requests[0]
        assertEquals("POST", request.method)
        assertEquals("https://api.test/api/backups", request.url)
        assertEquals("Bearer sess", request.headers["authorization"])
        val body = request.body!!.toString(Charsets.UTF_8)
        assertTrue(body.contains("\"id\":\"snap-1\""))
        assertTrue(body.contains("\"bytes\":4096"))
        assertTrue(body.contains("\"sha256\":\"${"ab".repeat(32)}\""))
    }

    @Test
    fun create_backup_su_conflitto_riporta_il_codice_del_worker() {
        val transport = FakeTransport()
        transport.reply(409, """{"ok":false,"code":"backup_exists","reason":"id gia usato da un altro account"}""")
        try {
            client(transport).createBackup("sess", "snap-1", 10, null)
            fail("atteso errore")
        } catch (error: BackupApiException) {
            assertEquals("backup_exists", error.code)
            assertEquals(409, error.status)
        }
    }

    @Test
    fun put_blob_manda_hash_e_body_cifrato() {
        val transport = FakeTransport()
        transport.reply(200, """{"ok":true,"bytes":3}""")
        val payload = byteArrayOf(1, 2, 3)
        client(transport).putBlob("sess", "snap-1", payload, "ff".repeat(32))

        val request = transport.requests[0]
        assertEquals("PUT", request.method)
        assertEquals("https://api.test/api/backups/snap-1/blob", request.url)
        assertEquals("Bearer sess", request.headers["authorization"])
        assertEquals("ff".repeat(32), request.headers["x-backup-sha256"])
        assertArrayEquals(payload, request.body)
    }

    @Test
    fun put_blob_senza_permesso_riporta_not_owner() {
        val transport = FakeTransport()
        transport.reply(403, """{"ok":false,"code":"not_owner","reason":"backup di un altro account"}""")
        try {
            client(transport).putBlob("sess", "snap-2", byteArrayOf(1), "aa")
            fail("atteso errore")
        } catch (error: BackupApiException) {
            assertEquals("not_owner", error.code)
            assertEquals(403, error.status)
        }
    }

    @Test
    fun get_blob_passa_il_range_e_restituisce_i_byte() {
        val transport = FakeTransport()
        transport.replyBytes(206, byteArrayOf(7, 8, 9))
        val bytes = client(transport).getBlob("sess", "snap-1", "bytes=7-9")
        assertArrayEquals(byteArrayOf(7, 8, 9), bytes)
        assertEquals("bytes=7-9", transport.requests[0].headers["range"])
    }

    @Test
    fun days_legge_giorni_conteggi_e_byte() {
        val transport = FakeTransport()
        transport.reply(200, """{"ok":true,"days":[{"day":"2026-12-02","count":2,"bytes":2048},{"day":"2026-12-01","count":1,"bytes":10}]}""")
        val days = client(transport).days("sess")
        assertEquals(2, days.size)
        assertEquals("2026-12-02", days[0].day)
        assertEquals(2, days[0].count)
        assertEquals(2048L, days[0].bytes)
    }

    @Test
    fun days_senza_token_espone_missing_token() {
        val transport = FakeTransport()
        transport.reply(401, """{"ok":false,"code":"missing_token","reason":"serve un token"}""")
        try {
            client(transport).days("")
            fail("atteso errore")
        } catch (error: BackupApiException) {
            assertEquals("missing_token", error.code)
        }
    }

    @Test
    fun risposta_non_json_non_diventa_un_ok_muto() {
        val transport = FakeTransport()
        transport.reply(502, "<html>bad gateway</html>")
        try {
            client(transport).days("sess")
            fail("atteso errore")
        } catch (error: BackupApiException) {
            assertEquals("http_502", error.code)
        }
    }

    @Test
    fun il_parser_json_legge_escape_e_annidamenti() {
        val parsed = MiniJsonParser.parseObject(
            """{"a":"riga\ncon \"virgolette\"","b":[1,2,{"c":true}],"d":null,"e":-3.5}""",
        )
        assertEquals("riga\ncon \"virgolette\"", parsed["a"])
        val list = parsed["b"] as List<*>
        assertEquals(1L, list[0])
        assertEquals(true, (list[2] as Map<*, *>)["c"])
        assertNull(parsed["d"])
        assertEquals(-3.5, parsed["e"])
    }

    @Test
    fun il_parser_json_rifiuta_un_documento_troncato() {
        try {
            MiniJsonParser.parse("""{"a":1""")
            fail("atteso errore")
        } catch (error: MiniJsonParser.MiniJsonException) {
            assertTrue(error.message!!.contains("attesi"))
        }
    }
}
