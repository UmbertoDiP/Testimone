package com.genoma.shiftrecorder.data.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SyncOpWire(
    val id: String,
    val deviceId: String,
    val entity: String,
    val entityId: String,
    val op: String,
    val version: Int,
    val payloadSha256: String? = null,
    val backupId: String? = null,
    val serverSeq: Long = 0L,
)

data class SyncPushResult(
    val serverSeq: Long,
    val appliedIds: List<String>,
    val conflictIds: List<String>,
)

data class SyncPullResult(
    val serverSeq: Long,
    val hasMore: Boolean,
    val ops: List<SyncOpWire>,
)

data class DeviceWire(
    val id: String,
    val platform: String,
    val appVersion: String?,
    val lastSeenAt: String?,
    val revoked: Boolean,
    val current: Boolean,
)

/**
 * Client HTTP minimale per `/api/sync/push` e `/api/sync/pull` (nessuna dipendenza esterna).
 */
class SyncApiClient(
    private val baseUrl: String,
    private val bearerToken: String,
) {
    fun push(deviceId: String, ops: List<SyncOpWire>, appVersion: String? = null): SyncPushResult {
        val body = JSONObject().apply {
            put("deviceId", deviceId)
            put("platform", "android")
            if (appVersion != null) put("appVersion", appVersion)
            val arr = JSONArray()
            for (o in ops) {
                arr.put(JSONObject().apply {
                    put("id", o.id)
                    put("entity", o.entity)
                    put("entityId", o.entityId)
                    put("op", o.op)
                    put("version", o.version)
                    if (o.payloadSha256 != null) put("payloadSha256", o.payloadSha256)
                    if (o.backupId != null) put("backupId", o.backupId)
                })
            }
            put("ops", arr)
        }
        val conn = (URL("${baseUrl.trimEnd('/')}/api/sync/push").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Authorization", "Bearer $bearerToken")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IllegalStateException("sync push HTTP $code: $text")
        val json = JSONObject(text)
        val applied = mutableListOf<String>()
        val appliedArr = json.optJSONArray("applied")
        if (appliedArr != null) {
            for (i in 0 until appliedArr.length()) {
                applied += appliedArr.getJSONObject(i).getString("id")
            }
        }
        val conflicts = mutableListOf<String>()
        val confArr = json.optJSONArray("conflicts")
        if (confArr != null) {
            for (i in 0 until confArr.length()) {
                conflicts += confArr.getJSONObject(i).getString("id")
            }
        }
        return SyncPushResult(json.optLong("serverSeq", 0L), applied, conflicts)
    }

    fun pull(since: Long, deviceId: String, limit: Int = 100): SyncPullResult {
        val url = "${baseUrl.trimEnd('/')}/api/sync/pull?since=$since&device=$deviceId&limit=$limit"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Authorization", "Bearer $bearerToken")
            setRequestProperty("Accept", "application/json")
        }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IllegalStateException("sync pull HTTP $code: $text")
        val json = JSONObject(text)
        val ops = mutableListOf<SyncOpWire>()
        val arr = json.optJSONArray("ops")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                ops += SyncOpWire(
                    id = o.getString("id"),
                    deviceId = o.getString("deviceId"),
                    entity = o.getString("entity"),
                    entityId = o.getString("entityId"),
                    op = o.getString("op"),
                    version = o.getInt("version"),
                    payloadSha256 = o.optString("payloadSha256").ifBlank { null },
                    backupId = o.optString("backupId").ifBlank { null },
                    serverSeq = o.optLong("serverSeq", 0L),
                )
            }
        }
        return SyncPullResult(
            serverSeq = json.optLong("serverSeq", since),
            hasMore = json.optBoolean("hasMore", false),
            ops = ops,
        )
    }

    /**
     * Scarica tutte le operazioni incrementali paginando fino a `hasMore == false`.
     * Serve al ripristino completo su telefono nuovo per ricostruire tutti i tombstone.
     */
    fun pullAll(since: Long = 0L, deviceId: String, pageSize: Int = 500): List<SyncOpWire> {
        val out = ArrayList<SyncOpWire>()
        var cursor = since
        var guard = 0
        while (guard < 200) {
            val page = pull(since = cursor, deviceId = deviceId, limit = pageSize)
            out += page.ops
            if (!page.hasMore || page.serverSeq <= cursor) break
            cursor = page.serverSeq
            guard += 1
        }
        return out
    }

    /** Dispositivi dell'account corrente: `current` marca quello di questa installazione. */
    suspend fun devices(currentDeviceId: String?): Result<List<DeviceWire>> = withContext(Dispatchers.IO) {
        runCatching {
            val device = currentDeviceId?.trim()?.takeIf { it.isNotEmpty() }
            val suffix = if (device == null) "" else "?device=" + encode(device)
            val conn = (URL("${baseUrl.trimEnd('/')}/api/my/devices$suffix").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Authorization", "Bearer $bearerToken")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 12_000
                readTimeout = 15_000
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(text)
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(errorCode(json, code) + ": " + errorReason(json))
            }
            val arr = json.optJSONArray("devices") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val row = arr.getJSONObject(i)
                    add(
                        DeviceWire(
                            id = row.getString("id"),
                            platform = row.optString("platform", "android"),
                            appVersion = row.optString("appVersion").ifBlank { null },
                            lastSeenAt = row.optString("lastSeenAt").ifBlank { null },
                            revoked = row.optBoolean("revoked", false),
                            current = row.optBoolean("current", false),
                        ),
                    )
                }
            }
        }
    }

    /** Revoca un dispositivo: da quel momento scrive in sola lettura. */
    suspend fun revokeDevice(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("${baseUrl.trimEnd('/')}/api/my/devices/${encode(deviceId)}/revoke").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Authorization", "Bearer $bearerToken")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 12_000
                readTimeout = 15_000
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(text)
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(errorCode(json, code) + ": " + errorReason(json))
            }
        }
    }

    /** Cancellazione account soft-delete: conferma scritta obbligatoria nel body. */
    suspend fun deleteAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("confirm", "DELETE").toString()
            val conn = (URL("${baseUrl.trimEnd('/')}/api/my/account").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                doOutput = true
                setRequestProperty("Authorization", "Bearer $bearerToken")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 12_000
                readTimeout = 15_000
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(text)
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                throw IllegalStateException(errorCode(json, code) + ": " + errorReason(json))
            }
        }
    }

    private fun errorCode(json: JSONObject, httpCode: Int): String =
        json.optString("code").ifBlank { "http_$httpCode" }

    private fun errorReason(json: JSONObject): String =
        json.optString("reason").ifBlank { "richiesta fallita" }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}

