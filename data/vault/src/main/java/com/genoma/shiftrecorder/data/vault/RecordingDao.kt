package com.genoma.shiftrecorder.data.vault

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Totali reali di un anno, calcolati dal database: niente conteggi a occhio. */
data class YearStat(
    val year: Int,
    val count: Int,
    val bytes: Long,
    val durationMs: Long,
)

@Dao
interface RecordingDao {

    @Insert
    suspend fun insert(entity: RecordingEntity): Long

    @Query("SELECT * FROM recordings ORDER BY startedAtEpochMs DESC")
    fun observeAll(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings ORDER BY startedAtEpochMs DESC")
    suspend fun all(): List<RecordingEntity>

    @Query("SELECT * FROM recordings WHERE startedAtEpochMs >= :fromMs AND startedAtEpochMs < :toMs ORDER BY startedAtEpochMs DESC")
    suspend fun between(fromMs: Long, toMs: Long): List<RecordingEntity>

    @Query("SELECT COUNT(*) FROM recordings WHERE startedAtEpochMs >= :fromMs AND startedAtEpochMs < :toMs")
    suspend fun countBetween(fromMs: Long, toMs: Long): Int

    @Query("SELECT * FROM recordings ORDER BY startedAtEpochMs DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<RecordingEntity>

    @Query("SELECT * FROM recordings WHERE sessionId = :sessionId ORDER BY segmentIndex ASC")
    suspend fun bySession(sessionId: String): List<RecordingEntity>

    @Query("SELECT COUNT(*) FROM recordings")
    suspend fun count(): Int

    @Query("SELECT COALESCE(SUM(durationMs), 0) FROM recordings WHERE shiftId = :shiftId")
    suspend fun totalDurationForShift(shiftId: String): Long

    @Query(
        "SELECT CAST(strftime('%Y', startedAtEpochMs / 1000, 'unixepoch', 'localtime') AS INTEGER) AS year, " +
            "COUNT(*) AS count, COALESCE(SUM(fileSizeBytes), 0) AS bytes, COALESCE(SUM(durationMs), 0) AS durationMs " +
            "FROM recordings GROUP BY year ORDER BY year DESC",
    )
    suspend fun statsByYear(): List<YearStat>

    @Query("SELECT * FROM recordings WHERE labels LIKE '%|' || :label || '|%' ORDER BY startedAtEpochMs DESC")
    suspend fun byLabel(label: String): List<RecordingEntity>

    @Query("UPDATE recordings SET labels = :labels WHERE id = :id")
    suspend fun updateLabels(id: Long, labels: String): Int

    @Query("UPDATE recordings SET contactName = :contactName, contactSource = :contactSource WHERE id = :id")
    suspend fun updateContact(id: Long, contactName: String?, contactSource: String?): Int

    @Query("UPDATE recordings SET filePath = :filePath WHERE id = :id")
    suspend fun updateFilePath(id: Long, filePath: String): Int

    @Query("DELETE FROM recordings WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>): Int

    @Query("SELECT COALESCE(SUM(fileSizeBytes), 0) FROM recordings")
    suspend fun totalBytes(): Long

    @Query("SELECT * FROM recordings WHERE id = :id")
    suspend fun byId(id: Long): RecordingEntity?

    @Query("DELETE FROM recordings WHERE id = :id")
    suspend fun deleteById(id: Long)
}
