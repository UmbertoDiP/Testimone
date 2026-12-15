package com.genoma.shiftrecorder.data.vault.testing

import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase
import com.genoma.shiftrecorder.data.vault.CaseEntity
import com.genoma.shiftrecorder.data.vault.CaseItemEntity
import com.genoma.shiftrecorder.data.vault.FolderContactEntity
import com.genoma.shiftrecorder.data.vault.FolderEntity
import com.genoma.shiftrecorder.data.vault.ImportBatchEntity
import com.genoma.shiftrecorder.data.vault.MessageEntity
import com.genoma.shiftrecorder.data.vault.RecordingDao
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.RecordingTargetEntity
import com.genoma.shiftrecorder.data.vault.SyncCursorEntity
import com.genoma.shiftrecorder.data.vault.SyncEntityState
import com.genoma.shiftrecorder.data.vault.SyncOutboxEntity
import com.genoma.shiftrecorder.data.vault.groups.CleanerJournalEntity
import com.genoma.shiftrecorder.data.vault.groups.GroupEntity
import com.genoma.shiftrecorder.data.vault.groups.GroupMemberEntity
import com.genoma.shiftrecorder.data.vault.wallet.CoinTransactionEntity
import com.genoma.shiftrecorder.data.vault.wallet.CoinWalletEntity

/**
 * La tabella `transcripts` com'era alla v15, prima del riassunto. Non si riusa
 * [com.genoma.shiftrecorder.data.vault.TranscriptEntity] perche' quella entita' ha gia' le
 * colonne nuove: il test 15 -> 16 deve partire da uno schema vecchio vero, altrimenti
 * verificherebbe una tabella che il riassunto ce l'ha gia' e non proverebbe la migrazione.
 */
@Entity(
    tableName = "transcripts",
    indices = [Index(value = ["recordingId"], unique = true)],
)
data class TranscriptEntityV15(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordingId: Long,
    val text: String,
    val engine: String,
    val modelVersion: String,
    val meanConfidence: Double,
    val durationMs: Long,
    val createdAtEpochMs: Long,
    val status: String,
    val reason: String,
)

/**
 * Schema v15 reale, ricostruito da Room nel variant debug: apre un database "vecchio"
 * esattamente come lo ha l'utente prima del riassunto, cosi' la migrazione 15 -> 16
 * viene provata sul percorso vero dell'aggiornamento. Vive fuori dal main per non
 * finire nella release.
 */
@Database(
    entities = [
        RecordingEntity::class,
        RecordingTargetEntity::class,
        MessageEntity::class,
        ImportBatchEntity::class,
        FolderEntity::class,
        FolderContactEntity::class,
        CoinWalletEntity::class,
        CoinTransactionEntity::class,
        GroupEntity::class,
        GroupMemberEntity::class,
        CleanerJournalEntity::class,
        CaseEntity::class,
        CaseItemEntity::class,
        SyncOutboxEntity::class,
        SyncEntityState::class,
        SyncCursorEntity::class,
        TranscriptEntityV15::class,
    ],
    version = 15,
    exportSchema = false,
)
abstract class VaultDatabaseV15 : RoomDatabase() {
    abstract fun recordingDao(): RecordingDao
}
