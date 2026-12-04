package com.genoma.shiftrecorder.data.backup

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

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
}

