package com.genoma.shiftrecorder.data.vault.groups

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Gruppo locale (Lavoro, Famiglia, Amici o libero) con supporto a:
 * - rinomina libera da parte dell'utente in ogni momento;
 * - conferma una tantum (`confirmed = true`);
 * - rifiuto permanente (`rejected = true`): il classificatore non lo ripropone mai piu';
 * - tombstone (`deletedAtEpochMs != null`) per la sincronizzazione dei soli metadati.
 */
@Entity(
    tableName = "groups",
    indices = [
        Index("kind"),
        Index("confirmed"),
        Index("rejected"),
        Index("deletedAtEpochMs"),
        Index(value = ["fingerprint"], unique = true),
    ],
)
data class GroupEntity(
    @PrimaryKey val id: String,
    val fingerprint: String,
    val name: String,
    /** work | family | friends | custom */
    val kind: String,
    val confidence: Float = 0f,
    val confirmed: Boolean = false,
    val rejected: Boolean = false,
    val autoApproved: Boolean = false,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long? = null,
)

/**
 * Assegnazione di un thread/chat locale a un gruppo.
 * Verso il cloud viaggiano solo etichette/id di gruppo + aggregati, mai PII o nomi chat in chiaro.
 */
@Entity(
    tableName = "group_members",
    primaryKeys = ["groupId", "threadKey"],
    indices = [
        Index("threadKey"),
        Index("deletedAtEpochMs"),
    ],
)
data class GroupMemberEntity(
    val groupId: String,
    val threadKey: String,
    val confidence: Float = 0f,
    val confirmed: Boolean = false,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long? = null,
)

/**
 * Registro (journal) locale delle esecuzioni del cleaner telefono.
 * Permette audit trasparente di ogni file liberato e verifica che nessuna copia unica sia mai toccata.
 */
@Entity(
    tableName = "cleaner_journal",
    indices = [Index("ranAtEpochMs")],
)
data class CleanerJournalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ranAtEpochMs: Long,
    val freeSpacePctBefore: Float,
    val deletedRecordings: Int,
    val freedBytes: Long,
    val reason: String,
    val detailsJson: String = "[]",
)

