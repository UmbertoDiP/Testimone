package com.genoma.shiftrecorder.data.vault.groups

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GroupDao {

    @Query("SELECT * FROM groups WHERE deletedAtEpochMs IS NULL AND rejected = 0 ORDER BY confirmed DESC, updatedAtEpochMs DESC")
    fun observeActive(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM groups WHERE deletedAtEpochMs IS NULL AND confirmed = 1 AND rejected = 0 ORDER BY name ASC")
    fun observeConfirmed(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM groups WHERE deletedAtEpochMs IS NULL AND confirmed = 0 AND rejected = 0 ORDER BY confidence DESC")
    fun observePendingSuggestions(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM groups WHERE deletedAtEpochMs IS NULL ORDER BY updatedAtEpochMs DESC")
    suspend fun allNonDeleted(): List<GroupEntity>

    @Query("SELECT * FROM groups ORDER BY updatedAtEpochMs DESC")
    suspend fun allIncludingDeleted(): List<GroupEntity>

    @Query("SELECT * FROM groups WHERE id = :id LIMIT 1")
    suspend fun byId(id: String): GroupEntity?

    @Query("SELECT * FROM groups WHERE fingerprint = :fingerprint LIMIT 1")
    suspend fun byFingerprint(fingerprint: String): GroupEntity?

    @Query("SELECT fingerprint FROM groups WHERE rejected = 1")
    suspend fun rejectedFingerprints(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroup(group: GroupEntity)

    @Query("UPDATE groups SET name = :name, updatedAtEpochMs = :now WHERE id = :id AND deletedAtEpochMs IS NULL")
    suspend fun rename(id: String, name: String, now: Long)

    @Query("UPDATE groups SET confirmed = 1, rejected = 0, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun confirm(id: String, now: Long)

    @Query("UPDATE groups SET rejected = 1, confirmed = 0, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun rejectPermanently(id: String, now: Long)

    @Query("UPDATE groups SET deletedAtEpochMs = :now, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMembers(members: List<GroupMemberEntity>)

    @Query("SELECT * FROM group_members WHERE groupId = :groupId AND deletedAtEpochMs IS NULL")
    fun observeMembers(groupId: String): Flow<List<GroupMemberEntity>>

    @Query("SELECT * FROM group_members WHERE deletedAtEpochMs IS NULL")
    suspend fun allActiveMembers(): List<GroupMemberEntity>

    @Query("UPDATE group_members SET confirmed = 1, updatedAtEpochMs = :now WHERE groupId = :groupId AND deletedAtEpochMs IS NULL")
    suspend fun confirmMembers(groupId: String, now: Long)

    @Query("UPDATE group_members SET deletedAtEpochMs = :now, updatedAtEpochMs = :now WHERE groupId = :groupId")
    suspend fun softDeleteMembers(groupId: String, now: Long)

    @Insert
    suspend fun insertCleanerJournal(entry: CleanerJournalEntity): Long

    @Query("SELECT * FROM cleaner_journal ORDER BY ranAtEpochMs DESC LIMIT :limit")
    suspend fun recentCleanerRuns(limit: Int = 50): List<CleanerJournalEntity>
}

