package com.genoma.shiftrecorder.data.vault

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordingTargetDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<RecordingTargetEntity>): List<Long>

    @Query(
        "SELECT * FROM recording_targets " +
            "ORDER BY (displayName IS NULL), displayName COLLATE NOCASE, normalizedNumber",
    )
    fun observeAll(): Flow<List<RecordingTargetEntity>>

    @Query("SELECT * FROM recording_targets")
    suspend fun all(): List<RecordingTargetEntity>

    @Query("SELECT normalizedNumber FROM recording_targets")
    suspend fun numbers(): List<String>

    @Query("SELECT COUNT(*) FROM recording_targets")
    suspend fun count(): Int

    @Query("DELETE FROM recording_targets WHERE normalizedNumber = :normalizedNumber")
    suspend fun deleteByNumber(normalizedNumber: String)

    @Query("DELETE FROM recording_targets WHERE id = :id")
    suspend fun deleteById(id: Long)
}
