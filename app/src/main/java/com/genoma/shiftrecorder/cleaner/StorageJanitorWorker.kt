package com.genoma.shiftrecorder.cleaner

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.data.vault.groups.CleanerJournalEntity
import com.genoma.shiftrecorder.service.shift.ShiftRuntime
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Worker periodico del cleaner locale:
 * - controlla lo spazio libero sul dispositivo;
 * - se < 20%, seleziona oldest-first SOLO registrazioni gia' backuppate o esportate;
 * - invia notifica preventiva prima di rimuovere i file locali;
 * - scrive sempre nel journal locale (`cleaner_journal`) e aggiorna lo stato leggibile.
 */
class StorageJanitorWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val nowMs = System.currentTimeMillis()
        val db = VaultDatabase.get(applicationContext)
        val records = db.recordingDao().all()
        val stat = runCatching { StatFs(applicationContext.filesDir.absolutePath) }.getOrNull()
        val storage = stat?.let {
            RetentionPolicy.StorageSnapshot(
                totalBytes = it.totalBytes,
                freeBytes = it.availableBytes,
            )
        }
        val nextRunMs = nowMs + TimeUnit.HOURS.toMillis(RetentionPolicy.CADENCE_HOURS)

        if (records.isEmpty() || storage == null) {
            val reason = if (storage == null) "spazio dispositivo non leggibile" else "nessuna registrazione locale"
            recordLastRunPrefs(
                context = applicationContext,
                ranAtEpochMs = nowMs,
                freeSpacePctBefore = storage?.freePct ?: -1f,
                deletedRecordings = 0,
                freedBytes = 0L,
                reason = reason,
                status = if (storage == null) "unknown" else "skipped",
                nextRunAtEpochMs = nextRunMs,
            )
            return Result.success()
        }

        val backupHashes = loadVerifiedBackupHashes(applicationContext)
        val exportedHashes = loadExportedHashes(applicationContext)

        val candidates = records.map { rec ->
            RetentionPolicy.CleanableRecord(
                id = rec.id,
                filePath = rec.filePath,
                fileSizeBytes = rec.fileSizeBytes,
                startedAtEpochMs = rec.startedAtEpochMs,
                backupVerified = rec.sha256 in backupHashes,
                exported = rec.sha256 in exportedHashes,
            )
        }

        val decision = RetentionPolicy.decide(candidates, storage)
        if (!decision.shouldClean) {
            recordLastRunPrefs(
                context = applicationContext,
                ranAtEpochMs = nowMs,
                freeSpacePctBefore = storage.freePct,
                deletedRecordings = 0,
                freedBytes = 0L,
                reason = decision.reason,
                status = "skipped",
                nextRunAtEpochMs = nextRunMs,
            )
            return Result.success()
        }

        notifyBeforeCleanup(
            context = applicationContext,
            count = decision.toDelete.size,
            estimatedBytes = decision.estimatedFreedBytes,
            freePct = storage.freePct,
        )

        val idsToDelete = decision.toDelete.map { it.id }
        val (deletedCount, freedBytes) = ShiftRuntime.vault.deleteRecords(idsToDelete)

        val details = JSONArray()
        decision.toDelete.forEach { rec ->
            details.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("bytes", rec.fileSizeBytes)
                    put("backupVerified", rec.backupVerified)
                    put("exported", rec.exported)
                },
            )
        }

        db.groupDao().insertCleanerJournal(
            CleanerJournalEntity(
                ranAtEpochMs = nowMs,
                freeSpacePctBefore = storage.freePct,
                deletedRecordings = deletedCount,
                freedBytes = freedBytes,
                reason = decision.reason,
                detailsJson = details.toString(),
            ),
        )

        recordLastRunPrefs(
            context = applicationContext,
            ranAtEpochMs = nowMs,
            freeSpacePctBefore = storage.freePct,
            deletedRecordings = deletedCount,
            freedBytes = freedBytes,
            reason = decision.reason,
            status = "cleaned",
            nextRunAtEpochMs = nextRunMs,
        )

        return Result.success()
    }

    private fun loadVerifiedBackupHashes(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_CLEANER, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_BACKUP_VERIFIED_SHAS, emptySet()).orEmpty()
    }

    private fun loadExportedHashes(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_CLEANER, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_EXPORTED_SHAS, emptySet()).orEmpty()
    }

    private fun notifyBeforeCleanup(
        context: Context,
        count: Int,
        estimatedBytes: Long,
        freePct: Float,
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Pulizia archivio locale",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            nm.createNotificationChannel(channel)
        }
        val mb = (estimatedBytes / (1024L * 1024L)).coerceAtLeast(1L)
        val pct = (freePct * 100).toInt()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_delete)
            .setContentTitle("Pulizia spazio Testimone ($pct% libero)")
            .setContentText("Rimozione di $count registrazioni gia' salvate (~$mb MB). Nessuna copia unica toccata.")
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, notification) }
    }

    companion object {
        const val WORK_NAME = "testimone_storage_janitor"
        const val CHANNEL_ID = "testimone_cleaner"
        const val NOTIFICATION_ID = 4103
        const val PREFS_CLEANER = "shift_cleaner_prefs"
        const val KEY_BACKUP_VERIFIED_SHAS = "backup_verified_shas"
        const val KEY_EXPORTED_SHAS = "exported_shas"
        const val KEY_LAST_RUN_AT = "last_run_at_ms"
        const val KEY_LAST_FREE_PCT = "last_free_pct"
        const val KEY_LAST_DELETED = "last_deleted_count"
        const val KEY_LAST_FREED_BYTES = "last_freed_bytes"
        const val KEY_LAST_REASON = "last_reason"
        const val KEY_LAST_STATUS = "last_status"
        const val KEY_NEXT_RUN_AT = "next_run_at_ms"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<StorageJanitorWorker>(RetentionPolicy.CADENCE_HOURS, TimeUnit.HOURS).build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
            val prefs = context.applicationContext.getSharedPreferences(PREFS_CLEANER, Context.MODE_PRIVATE)
            if (!prefs.contains(KEY_NEXT_RUN_AT)) {
                prefs.edit()
                    .putLong(KEY_NEXT_RUN_AT, System.currentTimeMillis() + TimeUnit.HOURS.toMillis(RetentionPolicy.CADENCE_HOURS))
                    .apply()
            }
        }

        fun markBackupVerified(context: Context, sha256: String) {
            val prefs = context.getSharedPreferences(PREFS_CLEANER, Context.MODE_PRIVATE)
            val next = prefs.getStringSet(KEY_BACKUP_VERIFIED_SHAS, emptySet()).orEmpty().toMutableSet()
            next.add(sha256)
            prefs.edit().putStringSet(KEY_BACKUP_VERIFIED_SHAS, next).apply()
        }

        fun markExported(context: Context, sha256s: Collection<String>) {
            val prefs = context.getSharedPreferences(PREFS_CLEANER, Context.MODE_PRIVATE)
            val next = prefs.getStringSet(KEY_EXPORTED_SHAS, emptySet()).orEmpty().toMutableSet()
            next.addAll(sha256s)
            prefs.edit().putStringSet(KEY_EXPORTED_SHAS, next).apply()
        }

        fun readLastRunSummary(context: Context): RetentionPolicy.CleanerRunSummary? {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_CLEANER, Context.MODE_PRIVATE)
            val ranAt = prefs.getLong(KEY_LAST_RUN_AT, 0L)
            if (ranAt <= 0L) return null
            val nextAt = prefs.getLong(KEY_NEXT_RUN_AT, 0L).takeIf { it > 0L }
            return RetentionPolicy.CleanerRunSummary(
                ranAtEpochMs = ranAt,
                freeSpacePctBefore = prefs.getFloat(KEY_LAST_FREE_PCT, -1f),
                deletedRecordings = prefs.getInt(KEY_LAST_DELETED, 0),
                freedBytes = prefs.getLong(KEY_LAST_FREED_BYTES, 0L),
                reason = prefs.getString(KEY_LAST_REASON, null) ?: "non dichiarato",
                status = prefs.getString(KEY_LAST_STATUS, null) ?: "unknown",
                nextRunAtEpochMs = nextAt,
            )
        }

        suspend fun readStatusSnapshot(context: Context): RetentionPolicy.CleanerStatusSnapshot {
            val appCtx = context.applicationContext
            val db = VaultDatabase.get(appCtx)
            val records = runCatching { db.recordingDao().all() }.getOrDefault(emptyList())
            val prefs = appCtx.getSharedPreferences(PREFS_CLEANER, Context.MODE_PRIVATE)
            val backupHashes = prefs.getStringSet(KEY_BACKUP_VERIFIED_SHAS, emptySet()).orEmpty()
            val exportedHashes = prefs.getStringSet(KEY_EXPORTED_SHAS, emptySet()).orEmpty()
            val cleanable = records.map { rec ->
                RetentionPolicy.CleanableRecord(
                    id = rec.id,
                    filePath = rec.filePath,
                    fileSizeBytes = rec.fileSizeBytes,
                    startedAtEpochMs = rec.startedAtEpochMs,
                    backupVerified = rec.sha256 in backupHashes,
                    exported = rec.sha256 in exportedHashes,
                )
            }
            val stat = runCatching { StatFs(appCtx.filesDir.absolutePath) }.getOrNull()
            val storage = stat?.let {
                RetentionPolicy.StorageSnapshot(totalBytes = it.totalBytes, freeBytes = it.availableBytes)
            }
            val wmNextMs = runCatching {
                val infos = WorkManager.getInstance(appCtx).getWorkInfosForUniqueWork(WORK_NAME).get()
                infos.firstOrNull { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }
                    ?.nextScheduleTimeMillis
                    ?.takeIf { it > 0L && it != Long.MAX_VALUE }
            }.getOrNull()
            val prefNextMs = prefs.getLong(KEY_NEXT_RUN_AT, 0L).takeIf { it > 0L }
            return RetentionPolicy.buildStatusSnapshot(
                records = cleanable,
                storage = storage,
                lastRun = readLastRunSummary(appCtx),
                nextScheduledAtEpochMs = wmNextMs ?: prefNextMs,
            )
        }

        private fun recordLastRunPrefs(
            context: Context,
            ranAtEpochMs: Long,
            freeSpacePctBefore: Float,
            deletedRecordings: Int,
            freedBytes: Long,
            reason: String,
            status: String,
            nextRunAtEpochMs: Long,
        ) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_CLEANER, Context.MODE_PRIVATE)
            prefs.edit()
                .putLong(KEY_LAST_RUN_AT, ranAtEpochMs)
                .putFloat(KEY_LAST_FREE_PCT, freeSpacePctBefore)
                .putInt(KEY_LAST_DELETED, deletedRecordings)
                .putLong(KEY_LAST_FREED_BYTES, freedBytes)
                .putString(KEY_LAST_REASON, reason)
                .putString(KEY_LAST_STATUS, status)
                .putLong(KEY_NEXT_RUN_AT, nextRunAtEpochMs)
                .apply()
        }
    }
}
