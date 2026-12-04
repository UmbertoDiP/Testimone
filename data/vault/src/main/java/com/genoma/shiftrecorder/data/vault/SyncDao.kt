package com.genoma.shiftrecorder.data.vault

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * Outbox locale per il sync bidirezionale dei soli metadati.
 * Idempotente su `opId`: un secondo enqueue con lo stesso id viene ignorato.
 */
@Entity(
    tableName = "sync_outbox",
    indices = [Index(value = ["sent", "createdAtEpochMs"])],
)
data class SyncOutboxEntity(
    @PrimaryKey val opId: String,
    val entity: String,
    val entityId: String,
    val op: String, // "upsert" | "delete"
    val version: Int,
    val payloadSha256: String? = null,
    val backupId: String? = null,
    val createdAtEpochMs: Long,
    val sent: Boolean = false,
    val attempts: Int = 0,
)

/** Stato LWW locale per ogni entita' sincronizzata (inclusi i tombstone). */
@Entity(
    tableName = "sync_entity_state",
    primaryKeys = ["entity", "entityId"],
)
data class SyncEntityState(
    val entity: String,
    val entityId: String,
    val op: String, // "upsert" | "delete"
    val version: Int,
    val deviceId: String,
    val serverSeq: Long,
    val updatedAtEpochMs: Long,
)

/** Cursore di sync (ultimo `serverSeq` applicato in pull). */
@Entity(tableName = "sync_cursor")
data class SyncCursorEntity(
    @PrimaryKey val id: String = "default",
    val lastPulledSeq: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
)

/**
 * Regola LWW pura condivisa tra app e test JVM:
 * - Contenuti immutabili (audio/messaggi/trascrizioni) non sono ammessi.
 * - Tombstone (`delete`) non risorge mai.
 * - Vince `version` piu' alta; a parita' vince `deviceId` lessicograficamente maggiore.
 */
object SyncMergeEngine {

    val ALLOWED_ENTITIES: Set<String> = setOf(
        "group",
        "group_member",
        "folder",
        "assignment",
        "recording_meta",
        "message_meta",
    )

    fun isEntityAllowed(entity: String): Boolean = entity in ALLOWED_ENTITIES

    fun shouldApply(existing: SyncEntityState?, incoming: SyncEntityState): Boolean {
        require(isEntityAllowed(incoming.entity)) {
            "contenuto immutabile non sincronizzabile: ${incoming.entity}"
        }
        if (existing == null) return true
        if (existing.op == "delete") return false
        if (incoming.op == "delete") return incoming.version >= existing.version
        if (incoming.version > existing.version) return true
        if (incoming.version < existing.version) return false
        return incoming.deviceId > existing.deviceId
    }
}

@Dao
interface SyncDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueue(op: SyncOutboxEntity): Long

    @Query("SELECT * FROM sync_outbox WHERE sent = 0 ORDER BY createdAtEpochMs ASC LIMIT :limit")
    suspend fun pendingOutbox(limit: Int = 100): List<SyncOutboxEntity>

    @Query("UPDATE sync_outbox SET sent = 1 WHERE opId IN (:opIds)")
    suspend fun markSent(opIds: List<String>)

    @Query("UPDATE sync_outbox SET attempts = attempts + 1 WHERE opId = :opId")
    suspend fun incrementAttempt(opId: String)

    @Query("SELECT * FROM sync_entity_state WHERE entity = :entity AND entityId = :entityId LIMIT 1")
    suspend fun entityState(entity: String, entityId: String): SyncEntityState?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntityState(state: SyncEntityState)

    @Query("SELECT * FROM sync_cursor WHERE id = 'default' LIMIT 1")
    suspend fun cursor(): SyncCursorEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCursor(cursor: SyncCursorEntity)
}

