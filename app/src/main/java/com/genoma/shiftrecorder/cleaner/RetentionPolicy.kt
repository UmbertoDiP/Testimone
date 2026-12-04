package com.genoma.shiftrecorder.cleaner

/**
 * Policy pura del cleaner locale sul telefono.
 *
 * Regole vincolanti (decisioni owner 2026-12-03):
 * - Interviene SOLO quando lo spazio libero scende sotto il 20% (`FREE_SPACE_THRESHOLD_PCT`).
 * - Cancella SOLO registrazioni gia' esportate o backuppate (`backupVerified || exported`).
 * - MAI cancellare l'unica copia: un record non esportato e non backuppato resta sempre in `keep`.
 * - Ordine di pulizia: oldest-first (`startedAtEpochMs` crescente) finche' non si torna sopra la soglia target.
 */
object RetentionPolicy {

    const val FREE_SPACE_THRESHOLD_PCT = 0.20f
    const val TARGET_FREE_SPACE_PCT = 0.25f
    const val CADENCE_HOURS = 6L

    data class CleanableRecord(
        val id: Long,
        val filePath: String,
        val fileSizeBytes: Long,
        val startedAtEpochMs: Long,
        val backupVerified: Boolean,
        val exported: Boolean,
    ) {
        /** Un record e' eleggibile solo se esiste almeno un'altra copia sicura. */
        val hasSafeCopy: Boolean get() = backupVerified || exported
    }

    data class StorageSnapshot(
        val totalBytes: Long,
        val freeBytes: Long,
    ) {
        val freePct: Float
            get() = if (totalBytes <= 0L) 1f else (freeBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)

        val usedBytes: Long
            get() = (totalBytes - freeBytes).coerceAtLeast(0L)

        val usedPct: Float
            get() = if (totalBytes <= 0L) 0f else (1f - freePct).coerceIn(0f, 1f)

        val isBelowFreeThreshold: Boolean
            get() = totalBytes > 0L && freePct < FREE_SPACE_THRESHOLD_PCT
    }

    data class Decision(
        val shouldClean: Boolean,
        val toDelete: List<CleanableRecord>,
        val toKeep: List<CleanableRecord>,
        val skippedUnsafeCount: Int,
        val estimatedFreedBytes: Long,
        val reason: String,
    )

    data class CleanerRunSummary(
        val ranAtEpochMs: Long,
        val freeSpacePctBefore: Float,
        val deletedRecordings: Int,
        val freedBytes: Long,
        val reason: String,
        val status: String,
        val nextRunAtEpochMs: Long?,
    )

    data class CleanerStatusSnapshot(
        val thresholdFreePct: Float,
        val targetFreePct: Float,
        val cadenceHours: Long,
        val totalBytes: Long?,
        val freeBytes: Long?,
        val freePct: Float?,
        val usedPct: Float?,
        val belowThreshold: Boolean?,
        val eligibleSafeCount: Int,
        val protectedSingleCopyCount: Int,
        val nextScheduledAtEpochMs: Long?,
        val lastRun: CleanerRunSummary?,
    )

    fun buildStatusSnapshot(
        records: List<CleanableRecord>,
        storage: StorageSnapshot?,
        lastRun: CleanerRunSummary?,
        nextScheduledAtEpochMs: Long?,
        thresholdPct: Float = FREE_SPACE_THRESHOLD_PCT,
        targetPct: Float = TARGET_FREE_SPACE_PCT,
        cadenceHours: Long = CADENCE_HOURS,
    ): CleanerStatusSnapshot {
        val eligibleSafeCount = records.count { it.hasSafeCopy }
        val protectedSingleCopyCount = records.count { !it.hasSafeCopy }
        return CleanerStatusSnapshot(
            thresholdFreePct = thresholdPct,
            targetFreePct = targetPct,
            cadenceHours = cadenceHours,
            totalBytes = storage?.totalBytes?.takeIf { it > 0L },
            freeBytes = storage?.freeBytes?.takeIf { storage.totalBytes > 0L },
            freePct = storage?.takeIf { it.totalBytes > 0L }?.freePct,
            usedPct = storage?.takeIf { it.totalBytes > 0L }?.usedPct,
            belowThreshold = storage?.takeIf { it.totalBytes > 0L }?.let { it.freePct < thresholdPct },
            eligibleSafeCount = eligibleSafeCount,
            protectedSingleCopyCount = protectedSingleCopyCount,
            nextScheduledAtEpochMs = nextScheduledAtEpochMs,
            lastRun = lastRun,
        )
    }

    fun decide(
        records: List<CleanableRecord>,
        storage: StorageSnapshot,
        thresholdPct: Float = FREE_SPACE_THRESHOLD_PCT,
        targetPct: Float = TARGET_FREE_SPACE_PCT,
    ): Decision {
        if (storage.totalBytes <= 0L || storage.freePct >= thresholdPct) {
            return Decision(
                shouldClean = false,
                toDelete = emptyList(),
                toKeep = records,
                skippedUnsafeCount = 0,
                estimatedFreedBytes = 0L,
                reason = "spazio libero sufficiente (${(storage.freePct * 100).toInt()}%)",
            )
        }

        val targetFreeBytes = (storage.totalBytes * targetPct.toDouble()).toLong()
        val bytesNeeded = (targetFreeBytes - storage.freeBytes).coerceAtLeast(1L)

        val sorted = records.sortedBy { it.startedAtEpochMs }
        val toDelete = mutableListOf<CleanableRecord>()
        val toKeep = mutableListOf<CleanableRecord>()
        var skippedUnsafe = 0
        var freed = 0L

        for (rec in sorted) {
            if (!rec.hasSafeCopy) {
                skippedUnsafe++
                toKeep.add(rec)
                continue
            }
            if (freed < bytesNeeded) {
                toDelete.add(rec)
                freed += rec.fileSizeBytes.coerceAtLeast(0L)
            } else {
                toKeep.add(rec)
            }
        }

        val reason = if (toDelete.isEmpty()) {
            "spazio sotto soglia (${(storage.freePct * 100).toInt()}%), nessuna copia sicura eleggibile"
        } else {
            "spazio sotto soglia (${(storage.freePct * 100).toInt()}%): ${toDelete.size} registrazioni gia' salvate selezionate"
        }

        return Decision(
            shouldClean = toDelete.isNotEmpty(),
            toDelete = toDelete,
            toKeep = toKeep,
            skippedUnsafeCount = skippedUnsafe,
            estimatedFreedBytes = freed,
            reason = reason,
        )
    }
}
