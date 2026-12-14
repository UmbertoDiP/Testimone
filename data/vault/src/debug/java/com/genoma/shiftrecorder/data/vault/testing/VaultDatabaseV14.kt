package com.genoma.shiftrecorder.data.vault.testing

import androidx.room.Database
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
 * Schema v14 reale, ricostruito da Room nel variant debug: apre un database "vecchio"
 * esattamente come lo ha l'utente prima delle trascrizioni, cosi' la migrazione 14 -> 15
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
    ],
    version = 14,
    exportSchema = false,
)
abstract class VaultDatabaseV14 : RoomDatabase() {
    abstract fun recordingDao(): RecordingDao
}
