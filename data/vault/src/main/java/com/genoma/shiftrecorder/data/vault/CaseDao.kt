package com.genoma.shiftrecorder.data.vault

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * DAO append-only per segnalazioni (`cases`) e materiale allegato (`case_items`).
 *
 * INVARIANTE DI IMMUTABILITA':
 * - Nessun `@Delete` o `DELETE FROM` su `cases` o `case_items`.
 * - Nessun `@Update` su `CaseItemEntity` e nessuna query `UPDATE` che tocchi
 *   `sha256`, `mime`, `sourceRef`, `bytes`, `kind`, `origin`, `addedAtEpochMs` o `caseId`.
 * - L'unica mutazione consentita sugli item riguarda i metadati organizzativi (`label`, `notes`).
 */
@Dao
interface CaseDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCase(entity: CaseEntity)

    @Query("SELECT * FROM cases ORDER BY updatedAtEpochMs DESC, createdAtEpochMs DESC")
    fun observeCases(): Flow<List<CaseEntity>>

    /** Conteggio degli elementi per caso: una sola query, nessun N+1 nella lista. */
    @Query("SELECT caseId, COUNT(*) AS count FROM case_items GROUP BY caseId")
    fun observeItemCounts(): Flow<List<CaseItemCount>>

    @Query("SELECT COUNT(*) FROM case_items WHERE caseId = :caseId")
    suspend fun itemCount(caseId: String): Int

    @Query("SELECT * FROM cases ORDER BY updatedAtEpochMs DESC, createdAtEpochMs DESC")
    suspend fun listCases(): List<CaseEntity>

    @Query("SELECT * FROM cases WHERE id = :caseId LIMIT 1")
    suspend fun caseById(caseId: String): CaseEntity?

    @Query(
        "UPDATE cases SET title = :title, target = :target, status = :status, " +
            "contactKey = :contactKey, groupId = :groupId, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE id = :caseId",
    )
    suspend fun updateCaseMetadata(
        caseId: String,
        title: String,
        target: String,
        status: String,
        contactKey: String?,
        groupId: String?,
        updatedAtEpochMs: Long,
    ): Int

    @Query("UPDATE cases SET updatedAtEpochMs = :updatedAtEpochMs WHERE id = :caseId")
    suspend fun touchCase(caseId: String, updatedAtEpochMs: Long): Int

    /**
     * Inserimento append-only: in caso di duplicato `(caseId, sha256)` Room restituisce `-1L`
     * senza sovrascrivere ne' alterare la riga originale.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItem(item: CaseItemEntity): Long

    @Query("SELECT * FROM case_items WHERE id = :itemId LIMIT 1")
    suspend fun itemById(itemId: Long): CaseItemEntity?

    @Query("SELECT * FROM case_items WHERE caseId = :caseId AND sha256 = :sha256 LIMIT 1")
    suspend fun itemByHash(caseId: String, sha256: String): CaseItemEntity?

    @Query("SELECT * FROM case_items WHERE caseId = :caseId ORDER BY addedAtEpochMs ASC, id ASC")
    suspend fun itemsForCase(caseId: String): List<CaseItemEntity>

    @Query("SELECT * FROM case_items WHERE caseId = :caseId ORDER BY addedAtEpochMs ASC, id ASC")
    fun observeItemsForCase(caseId: String): Flow<List<CaseItemEntity>>

    /**
     * Unico UPDATE consentito su `case_items`: aggiorna esclusivamente i metadati
     * organizzativi (`label` e `notes`), lasciando intatti hash, mime, bytes, origin, kind,
     * addedAtEpochMs e sourceRef.
     */
    @Query("UPDATE case_items SET label = :label, notes = :notes WHERE id = :itemId")
    suspend fun updateOrganizational(itemId: Long, label: String?, notes: String?): Int
}

/** Riga di conteggio per la lista delle segnalazioni. */
data class CaseItemCount(
    val caseId: String,
    val count: Int,
)
