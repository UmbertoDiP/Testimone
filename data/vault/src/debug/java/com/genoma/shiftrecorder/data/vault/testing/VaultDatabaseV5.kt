package com.genoma.shiftrecorder.data.vault.testing

import androidx.room.Database
import androidx.room.RoomDatabase
import com.genoma.shiftrecorder.data.vault.ImportBatchEntity
import com.genoma.shiftrecorder.data.vault.MessageEntity
import com.genoma.shiftrecorder.data.vault.RecordingDao
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.RecordingTargetEntity

/**
 * Schema v5 reale, ricostruito da Room nel variant debug: serve solo ai test di migrazione
 * per aprire un database "vecchio" esattamente come lo aveva l'utente prima dei fascicoli.
 * Vive fuori dal main per non finire nella release.
 */
@Database(
    entities = [
        RecordingEntity::class,
        RecordingTargetEntity::class,
        MessageEntity::class,
        ImportBatchEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class VaultDatabaseV5 : RoomDatabase() {
    abstract fun recordingDao(): RecordingDao
}
