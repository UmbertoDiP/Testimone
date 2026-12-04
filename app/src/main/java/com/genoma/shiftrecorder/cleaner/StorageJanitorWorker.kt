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
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.data.vault.groups.CleanerJournalEntity
import com.genoma.shiftrecorder.service.shift.ShiftRuntime
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Worker periodico del cleaner locale:
 * - controlla lo spazio libero sul dispositivo;
 * - se < 20%, seleziona oldest-first SOLO registrazioni gia' backuppate o esportate;
 * - invia notifica preventiva prima di rimuovere i file locali;
 * - scrive sempre nel journal locale (`cleaner_journal`).
 */
class StorageJanitorWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = VaultDatabase.get(applicationContext)
        val records = db.recordingDao().all()
        if (records.isEmpty()) return Result.success()

        val stat = runCatching { StatFs(applicationContext.filesDir.absolutePath) }.getOrNull()
            ?: return Result.success()
        val storage = RetentionPolicy.StorageSnapshot(
            totalBytes = stat.totalBytes,
            freeBytes = stat.availableBytes,
        )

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
                ranAtEpochMs = System.currentTimeMillis(),
                freeSpacePctBefore = storage.freePct,
                deletedRecordings = deletedCount,
                freedBytes = freedBytes,
                reason = decision.reason,
                detailsJson = details.toString(),
            ),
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

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<StorageJanitorWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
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
    }
}

