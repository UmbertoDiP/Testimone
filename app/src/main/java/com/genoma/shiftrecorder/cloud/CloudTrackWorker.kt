package com.genoma.shiftrecorder.cloud

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.genoma.shiftrecorder.BuildConfig
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.data.vault.track.DayTotals
import com.genoma.shiftrecorder.data.vault.track.TrackAggregates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.TimeUnit

class CloudTrackWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = CloudPrefs(applicationContext)
        if (!prefs.enabled || !prefs.consentAcknowledged) {
            return@withContext Result.success()
        }

        val token = prefs.sessionToken.orEmpty()
        val baseUrl = BuildConfig.API_BASE_URL.trimEnd('/')
        if (token.isBlank() || baseUrl.isBlank() || isSessionExpired(prefs.expiresAt)) {
            return@withContext Result.success()
        }

        val ownerHash = sha256Hex(prefs.deviceId).take(16)
        val todayUtc = TrackAggregates.dayUtc(System.currentTimeMillis())
        val windowStartMs = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)

        val dayRows = queryAggregatedDays(applicationContext, windowStartMs)
        if (dayRows.isEmpty()) {
            return@withContext Result.success()
        }

        var hadTransientFailure = false
        for (row in dayRows) {
            if (row.day > todayUtc) continue
            val idemKey = "track:$ownerHash:${row.day}:${row.calls}-${row.messages}"
            val ok = postDayTotals(
                endpointUrl = "$baseUrl/api/track",
                bearerToken = token,
                dayTotals = row,
                idempotencyKey = idemKey
            )
            if (!ok) {
                hadTransientFailure = true
            }
        }

        if (hadTransientFailure) Result.retry() else Result.success()
    }

    private fun queryAggregatedDays(context: Context, sinceMs: Long): List<DayTotals> {
        val db = VaultDatabase.get(context).openHelper.readableDatabase
        val byDay = linkedMapOf<String, IntArray>()
        val lastMsByDay = linkedMapOf<String, Long>()

        // Index 0: calls, 1: callsSeconds, 2: messages, 3: media
        db.query(
            """
            SELECT strftime('%Y-%m-%d', startedAtEpochMs / 1000, 'unixepoch') AS day,
                   COUNT(*) AS cnt,
                   COALESCE(SUM(MAX(0, durationMs) / 1000), 0) AS sec,
                   COALESCE(MAX(startedAtEpochMs), 0) AS last_ms
            FROM recordings
            WHERE startedAtEpochMs >= ?
            GROUP BY day
            """.trimIndent(),
            arrayOf(sinceMs)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val day = cursor.getString(0) ?: continue
                val calls = cursor.getInt(1).coerceAtLeast(0)
                val sec = cursor.getInt(2).coerceAtLeast(0)
                val lastMs = cursor.getLong(3).coerceAtLeast(0L)
                val arr = byDay.getOrPut(day) { IntArray(4) }
                arr[0] = calls
                arr[1] = sec
                lastMsByDay[day] = maxOf(lastMsByDay[day] ?: 0L, lastMs)
            }
        }

        db.query(
            """
            SELECT strftime('%Y-%m-%d', sentAtEpochMs / 1000, 'unixepoch') AS day,
                   COUNT(*) AS cnt,
                   COALESCE(SUM(CASE WHEN media != 0 THEN 1 ELSE 0 END), 0) AS media_cnt,
                   COALESCE(MAX(sentAtEpochMs), 0) AS last_ms
            FROM messages
            WHERE sentAtEpochMs >= ?
            GROUP BY day
            """.trimIndent(),
            arrayOf(sinceMs)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val day = cursor.getString(0) ?: continue
                val msgs = cursor.getInt(1).coerceAtLeast(0)
                val media = cursor.getInt(2).coerceAtLeast(0)
                val lastMs = cursor.getLong(3).coerceAtLeast(0L)
                val arr = byDay.getOrPut(day) { IntArray(4) }
                arr[2] = msgs
                arr[3] = media
                lastMsByDay[day] = maxOf(lastMsByDay[day] ?: 0L, lastMs)
            }
        }

        return byDay.entries
            .sortedBy { it.key }
            .map { (day, arr) ->
                DayTotals(
                    day = day,
                    calls = arr[0],
                    callsSeconds = arr[1],
                    messages = arr[2],
                    media = arr[3],
                    lastEventMs = lastMsByDay[day] ?: 0L
                )
            }
    }

    private fun postDayTotals(
        endpointUrl: String,
        bearerToken: String,
        dayTotals: DayTotals,
        idempotencyKey: String
    ): Boolean {
        val payload = JSONObject().apply {
            put("day", dayTotals.day)
            put("calls", dayTotals.calls)
            put("callsSeconds", dayTotals.callsSeconds)
            put("messages", dayTotals.messages)
            put("media", dayTotals.media)
            put("lastEventMs", dayTotals.lastEventMs)
            put("idempotencyKey", idempotencyKey)
        }.toString()

        val conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $bearerToken")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }

        return try {
            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(payload)
            }
            val code = conn.responseCode
            code in 200..299 || code == 400
        } catch (_: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }

    private fun isSessionExpired(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return runCatching { Instant.parse(text).isBefore(Instant.now()) }.getOrDefault(false)
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "cloud_track_daily"

        fun schedule(context: Context) {
            val prefs = CloudPrefs(context)
            if (!prefs.enabled || !prefs.consentAcknowledged) {
                cancel(context)
                return
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<CloudTrackWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
