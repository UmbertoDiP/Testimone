package com.genoma.shiftrecorder.data.backup

import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Richiesta HTTP gia' costruita: il trasporto non decide nulla. */
data class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
)

data class HttpResponse(val code: Int, val body: ByteArray, val headers: Map<String, String> = emptyMap()) {
    fun text(): String = body.toString(Charsets.UTF_8)
}

/** Trasporto sostituibile: nei test si usa un finto, in produzione HttpURLConnection. */
interface HttpTransport {
    fun execute(request: HttpRequest): HttpResponse

    /** Upload in streaming da file: solo il trasporto reale lo implementa. */
    fun executeFile(request: HttpRequest, file: File): HttpResponse =
        throw UnsupportedOperationException("upload da file non supportato")

}

/** Zero dipendenze: solo la JDK. Timeout espliciti, niente connessioni appese. */
class UrlConnectionTransport(private val timeoutMs: Int = 20_000) : HttpTransport {

    override fun execute(request: HttpRequest): HttpResponse {
        val connection = open(request)
        try {
            if (request.body != null) {
                connection.outputStream.use { it.write(request.body) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            val headers = connection.headerFields
                .filterKeys { it != null }
                .mapValues { (_, values) -> values?.firstOrNull().orEmpty() }
            return HttpResponse(code, bytes, headers)
        } finally {
            connection.disconnect()
        }
    }

    override fun executeFile(request: HttpRequest, file: File): HttpResponse {
        val connection = open(request)
        connection.setFixedLengthStreamingMode(file.length())
        try {
            file.inputStream().buffered().use { input ->
                connection.outputStream.use { output -> input.copyTo(output) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            return HttpResponse(code, bytes)
        } finally {
            connection.disconnect()
        }
    }

    private fun open(request: HttpRequest): HttpURLConnection =
        (URL(request.url).openConnection() as HttpURLConnection).apply {
            requestMethod = request.method
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = false
            useCaches = false
            request.headers.forEach { (key, value) -> setRequestProperty(key, value) }
            doOutput = request.body != null || request.method == "PUT" || request.method == "POST"
        }
}

/** Errore del cloud: codice del worker + stato HTTP, cosi' la UI puo' dire cosa fare. */
class BackupApiException(
    val code: String,
    val status: Int,
    message: String,
) : Exception(message)

data class CloudSession(
    val token: String,
    val role: String,
    val expiresAt: String?,
    val emailMasked: String?,
) {
    val isAdmin: Boolean get() = role == "admin"
}

data class CloudDay(val day: String, val count: Int, val bytes: Long)

/**
 * Client del worker dei backup. Non conosce la crittografia: riceve byte gia' cifrati.
 * Ogni errore e' un'eccezione con codice, mai un "ok" dedotto da un corpo vuoto.
 */
class BackupApiClient(
    baseUrl: String,
    private val transport: HttpTransport = UrlConnectionTransport(),
) {
    private val base = baseUrl.trimEnd('/')

    /** Scambia l'ID token Google con una sessione del prodotto (HMAC, 7 giorni). */
    fun loginWithIdToken(idToken: String): CloudSession {
        val response = postJson(
            "/api/auth/google",
            """{"id_token":"${escape(idToken)}"}""",
            token = null,
        )
        val json = MiniJsonParser.parseObject(response)
        val session = json["session"] as? String
            ?: throw BackupApiException("missing_session", 200, "risposta senza sessione")
        return CloudSession(
            token = session,
            role = (json["role"] as? String) ?: "user",
            expiresAt = json["expires_at"] as? String,
            emailMasked = json["email_masked"] as? String,
        )
    }

    /** Registra lo snapshot (solo metadati). Idempotente: stesso id, stesso proprietario. */
    fun createBackup(
        session: String,
        id: String,
        bytes: Long,
        sha256: String?,
        cipher: String = "AES-256-GCM",
    ) {
        val body = buildString {
            append("{\"id\":\"").append(escape(id)).append("\",")
            append("\"bytes\":").append(bytes).append(',')
            append("\"cipher\":\"").append(escape(cipher)).append("\",")
            append("\"sha256\":\"").append(escape(sha256.orEmpty())).append("\"}")
        }
        postJson("/api/backups", body, token = session)
    }

    /** Carica il ciphertext. Il server verifica l'hash dichiarato e marca il backup come verificato. */
    fun putBlob(session: String, id: String, payload: ByteArray, sha256: String) {
        val response = transport.execute(
            HttpRequest(
                method = "PUT",
                url = "$base/api/backups/${encode(id)}/blob",
                headers = mapOf(
                    "authorization" to "Bearer $session",
                    "x-backup-sha256" to sha256,
                    "content-type" to "application/octet-stream",
                ),
                body = payload,
            ),
        )
        expectOk(response)
    }

    /**
     * Variante a streaming per i file grandi: un'ora di audio non deve passare
     * interamente dalla RAM del telefono.
     */
    fun putBlobFile(session: String, id: String, file: File, sha256: String) {
        val response = transport.executeFile(
            HttpRequest(
                method = "PUT",
                url = "$base/api/backups/${encode(id)}/blob",
                headers = mapOf(
                    "authorization" to "Bearer $session",
                    "x-backup-sha256" to sha256,
                    "content-type" to "application/octet-stream",
                ),
            ),
            file,
        )
        expectOk(response)
    }

    /** Scarica il ciphertext (Range opzionale, per ripristini interrotti). */
    fun getBlob(session: String, id: String, range: String? = null): ByteArray {
        val headers = mutableMapOf("authorization" to "Bearer $session")
        if (range != null) headers["range"] = range
        val response = transport.execute(
            HttpRequest("GET", "$base/api/backups/${encode(id)}/blob", headers),
        )
        if (response.code !in 200..299) throw errorFrom(response)
        return response.body
    }

    /** Giorni con backup disponibili (per il calendario e il pannello). */
    fun days(session: String): List<CloudDay> {
        val response = transport.execute(
            HttpRequest("GET", "$base/api/days", mapOf("authorization" to "Bearer $session")),
        )
        if (response.code !in 200..299) throw errorFrom(response)
        val json = MiniJsonParser.parseObject(response.text())
        val days = json["days"] as? List<*> ?: return emptyList()
        return days.mapNotNull { item ->
            val row = item as? Map<*, *> ?: return@mapNotNull null
            val day = row["day"] as? String ?: return@mapNotNull null
            CloudDay(
                day = day,
                count = (row["count"] as? Number)?.toInt() ?: 0,
                bytes = (row["bytes"] as? Number)?.toLong() ?: 0L,
            )
        }
    }

    /** I miei blob (chiave, manifest, file): serve al ripristino su un telefono nuovo. */
    fun myBackups(session: String): List<CloudBlobRow> {
        val response = transport.execute(
            HttpRequest("GET", "$base/api/my/backups?limit=2000", mapOf("authorization" to "Bearer $session")),
        )
        if (response.code !in 200..299) throw errorFrom(response)
        val json = MiniJsonParser.parseObject(response.text())
        val rows = json["rows"] as? List<*> ?: return emptyList()
        return rows.mapNotNull { item ->
            val row = item as? Map<*, *> ?: return@mapNotNull null
            val id = row["id"] as? String ?: return@mapNotNull null
            CloudBlobRow(
                id = id,
                bytes = (row["bytes"] as? Number)?.toLong() ?: 0L,
                createdAt = (row["creato"] as? String) ?: "",
            )
        }
    }

    private fun postJson(path: String, body: String, token: String?): String {
        val headers = mutableMapOf("content-type" to "application/json")
        if (token != null) headers["authorization"] = "Bearer $token"
        val response = transport.execute(
            HttpRequest("POST", base + path, headers, body.toByteArray(Charsets.UTF_8)),
        )
        expectOk(response)
        return response.text()
    }

    private fun expectOk(response: HttpResponse) {
        if (response.code !in 200..299) throw errorFrom(response)
    }

    private fun errorFrom(response: HttpResponse): BackupApiException {
        val text = response.text()
        val json = try {
            MiniJsonParser.parseObject(text)
        } catch (_: Exception) {
            null
        }
        val code = (json?.get("code") as? String) ?: "http_${response.code}"
        val reason = (json?.get("reason") as? String) ?: text.take(180).ifBlank { "richiesta fallita" }
        return BackupApiException(code, response.code, reason)
    }

    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun escape(value: String): String {
        val out = StringBuilder(value.length + 8)
        for (char in value) {
            when (char) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (char < ' ') {
                    out.append("\\u").append(char.code.toString(16).padStart(4, '0'))
                } else {
                    out.append(char)
                }
            }
        }
        return out.toString()
    }
}
