package com.genoma.shiftrecorder.data.vault

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Fascicoli: si leggono per nome, si creano a mano e si assegnano dal contatto.
 * Il fascicolo predefinito non si cancella mai, cosi' nessuna voce resta senza casa.
 */
@Dao
interface FolderDao {

    @Query("SELECT * FROM folder WHERE archived = 0 ORDER BY createdAtEpochMs ASC")
    fun observeActive(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folder ORDER BY archived ASC, createdAtEpochMs ASC")
    suspend fun all(): List<FolderEntity>

    @Query("SELECT * FROM folder WHERE id = :id")
    suspend fun byId(id: String): FolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: FolderEntity)

    @Query("UPDATE folder SET name = :name, colorIndex = :colorIndex, reserved = :reserved, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun rename(id: String, name: String, colorIndex: Int, reserved: Boolean, now: Long)

    @Query("UPDATE folder SET archived = 1, updatedAtEpochMs = :now WHERE id = :id AND id != :defaultId")
    suspend fun archive(id: String, now: Long, defaultId: String = DEFAULT_FOLDER_ID)

    @Query("SELECT * FROM folder_contact WHERE contactKey = :contactKey AND contactKind = :contactKind LIMIT 1")
    suspend fun contactLink(contactKey: String, contactKind: String): FolderContactEntity?

    @Query("SELECT * FROM folder_contact WHERE folderId = :folderId")
    fun observeContacts(folderId: String): Flow<List<FolderContactEntity>>

    @Query("SELECT * FROM folder_contact")
    suspend fun allContacts(): List<FolderContactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun linkContact(link: FolderContactEntity)

    @Query("DELETE FROM folder_contact WHERE contactKey = :contactKey AND contactKind = :contactKind")
    suspend fun unlinkContact(contactKey: String, contactKind: String)

    @Query("SELECT COUNT(*) FROM folder WHERE archived = 1")
    suspend fun archivedCount(): Int

    companion object {
        const val DEFAULT_FOLDER_ID = "folder_default_main"
    }
}
