package com.genoma.shiftrecorder.cloud

import com.genoma.shiftrecorder.data.backup.SyncApiClient
import com.genoma.shiftrecorder.data.backup.SyncOpWire
import com.genoma.shiftrecorder.data.vault.SyncCursorEntity
import com.genoma.shiftrecorder.data.vault.SyncDao
import com.genoma.shiftrecorder.data.vault.SyncEntityState
import com.genoma.shiftrecorder.data.vault.SyncMergeEngine
import com.genoma.shiftrecorder.data.vault.SyncOutboxEntity

data class SyncReport(
    val pushed: Int,
    val pulled: Int,
    val appliedRemote: Int,
    val lastSeq: Long,
)

/**
 * Coordinatore sync bidirezionale metadati:
 * 1. Push idempotente dell'outbox locale.
 * 2. Pull incrementale (paginato su `hasMore`) con merge LWW e tombstone irreversibili.
 */
class CloudSyncCoordinator(
    private val syncDao: SyncDao,
    private val deviceId: String,
) {
    suspend fun enqueueLocalChange(
        opId: String,
        entity: String,
        entityId: String,
        op: String,
        version: Int,
        payloadSha256: String? = null,
        backupId: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        require(SyncMergeEngine.isEntityAllowed(entity)) {
            "contenuto immutabile: $entity non puo entrare nell outbox"
        }
        syncDao.enqueue(
            SyncOutboxEntity(
                opId = opId,
                entity = entity,
                entityId = entityId,
                op = op,
                version = version,
                payloadSha256 = payloadSha256,
                backupId = backupId,
                createdAtEpochMs = nowMs,
            ),
        )
    }

    suspend fun syncNow(client: SyncApiClient, appVersion: String? = null): SyncReport {
        val pending = syncDao.pendingOutbox()
        var pushed = 0
        if (pending.isNotEmpty()) {
            val wire = pending.map {
                SyncOpWire(
                    id = it.opId,
                    deviceId = deviceId,
                    entity = it.entity,
                    entityId = it.entityId,
                    op = it.op,
                    version = it.version,
                    payloadSha256 = it.payloadSha256,
                    backupId = it.backupId,
                )
            }
            val res = client.push(deviceId, wire, appVersion)
            val doneIds = (res.appliedIds + res.conflictIds).distinct()
            if (doneIds.isNotEmpty()) {
                syncDao.markSent(doneIds)
                pushed = res.appliedIds.size
            }
        }

        var since = syncDao.cursor()?.lastPulledSeq ?: 0L
        var pulled = 0
        var appliedRemote = 0
        var hasMore = true
        while (hasMore) {
            val page = client.pull(since = since, deviceId = deviceId)
            pulled += page.ops.size
            for (op in page.ops) {
                if (!SyncMergeEngine.isEntityAllowed(op.entity)) continue
                val existing = syncDao.entityState(op.entity, op.entityId)
                val incoming = SyncEntityState(
                    entity = op.entity,
                    entityId = op.entityId,
                    op = op.op,
                    version = op.version,
                    deviceId = op.deviceId,
                    serverSeq = op.serverSeq,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
                if (SyncMergeEngine.shouldApply(existing, incoming)) {
                    syncDao.upsertEntityState(incoming)
                    appliedRemote++
                }
            }
            since = maxOf(since, page.serverSeq)
            syncDao.saveCursor(SyncCursorEntity(id = "default", lastPulledSeq = since, updatedAtEpochMs = System.currentTimeMillis()))
            hasMore = page.hasMore && page.ops.isNotEmpty()
        }
        return SyncReport(pushed = pushed, pulled = pulled, appliedRemote = appliedRemote, lastSeq = since)
    }
}

