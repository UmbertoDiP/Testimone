package com.genoma.shiftrecorder.data.vault

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.genoma.shiftrecorder.data.vault.groups.CleanerJournalEntity
import com.genoma.shiftrecorder.data.vault.groups.GroupDao
import com.genoma.shiftrecorder.data.vault.groups.GroupEntity
import com.genoma.shiftrecorder.data.vault.groups.GroupMemberEntity
import com.genoma.shiftrecorder.data.vault.wallet.CoinTransactionEntity
import com.genoma.shiftrecorder.data.vault.wallet.CoinWalletDao
import com.genoma.shiftrecorder.data.vault.wallet.CoinWalletEntity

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
        TranscriptEntity::class,
    ],
    version = 16,
    exportSchema = false,
)
abstract class VaultDatabase : RoomDatabase() {

    abstract fun recordingDao(): RecordingDao

    abstract fun recordingTargetDao(): RecordingTargetDao

    abstract fun messageDao(): MessageDao

    abstract fun folderDao(): FolderDao

    abstract fun coinWalletDao(): CoinWalletDao

    abstract fun groupDao(): GroupDao

    abstract fun caseDao(): CaseDao

    abstract fun syncDao(): SyncDao

    abstract fun transcriptDao(): TranscriptDao

    companion object {
        private const val DB_NAME = "shift-vault.db"

        /** Aggiunge la tabella dei soggetti da registrare senza perdere le registrazioni esistenti. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `recording_targets` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`normalizedNumber` TEXT NOT NULL, " +
                        "`displayName` TEXT, " +
                        "`source` TEXT NOT NULL, " +
                        "`createdAtEpochMs` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_recording_targets_normalizedNumber` " +
                        "ON `recording_targets` (`normalizedNumber`)",
                )
            }
        }

        /**
         * Aggiunge le etichette alle registrazioni esistenti: colonna vuota, nessun dato
         * perso. Le etichette non decidono mai cosa cancellare, servono a ritrovare.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recordings` ADD COLUMN `labels` TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v4: metadati della chiamata e messaggi importati (WhatsApp/SMS), tutto additivo. */
        /** v5: registratore libero, gruppo e titolo della sessione. Tutto additivo. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recordings` ADD COLUMN `liveGroupId` TEXT")
                db.execSQL("ALTER TABLE `recordings` ADD COLUMN `liveTitle` TEXT")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recordings` ADD COLUMN `callType` TEXT NOT NULL DEFAULT 'UNKNOWN'")
                db.execSQL("ALTER TABLE `recordings` ADD COLUMN `simSlot` INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE `recordings` ADD COLUMN `phoneAccount` TEXT")
                db.execSQL("ALTER TABLE `recordings` ADD COLUMN `metadataJson` TEXT NOT NULL DEFAULT '{}'")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `messages` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`kind` TEXT NOT NULL, " +
                        "`threadKey` TEXT NOT NULL, " +
                        "`threadTitle` TEXT NOT NULL, " +
                        "`sender` TEXT, " +
                        "`outgoing` INTEGER NOT NULL, " +
                        "`body` TEXT NOT NULL, " +
                        "`media` INTEGER NOT NULL, " +
                        "`mediaName` TEXT, " +
                        "`mediaPath` TEXT, " +
                        "`mediaSha256` TEXT, " +
                        "`mediaBytes` INTEGER NOT NULL, " +
                        "`system` INTEGER NOT NULL, " +
                        "`sentAtEpochMs` INTEGER NOT NULL, " +
                        "`importId` INTEGER NOT NULL, " +
                        "`fingerprint` TEXT NOT NULL, " +
                        "`labels` TEXT NOT NULL, " +
                        "`createdAtEpochMs` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_sentAtEpochMs` ON `messages` (`sentAtEpochMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_threadKey` ON `messages` (`threadKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_importId` ON `messages` (`importId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_messages_kind` ON `messages` (`kind`)")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_messages_fingerprint` ON `messages` (`fingerprint`)",
                )

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `import_batches` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`kind` TEXT NOT NULL, " +
                        "`sourceName` TEXT NOT NULL, " +
                        "`sourceSha256` TEXT NOT NULL, " +
                        "`sourceBytes` INTEGER NOT NULL, " +
                        "`entryCount` INTEGER NOT NULL, " +
                        "`importedAtEpochMs` INTEGER NOT NULL)",
                )
            }
        }

        /**
         * v6: fascicoli per committente. Additiva: chi aggiorna ritrova tutto nel fascicolo
         * predefinito, che viene creato qui per non lasciare voci senza casa.
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `folder` (" +
                        "`id` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`colorIndex` INTEGER NOT NULL, " +
                        "`reserved` INTEGER NOT NULL, " +
                        "`archived` INTEGER NOT NULL, " +
                        "`createdAtEpochMs` INTEGER NOT NULL, " +
                        "`updatedAtEpochMs` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_folder_archived` ON `folder` (`archived`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_folder_name` ON `folder` (`name`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `folder_contact` (" +
                        "`folderId` TEXT NOT NULL, " +
                        "`contactKey` TEXT NOT NULL, " +
                        "`contactKind` TEXT NOT NULL, " +
                        "`createdAtEpochMs` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`folderId`, `contactKey`, `contactKind`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_folder_contact_contactKey` " +
                        "ON `folder_contact` (`contactKey`)",
                )
                val now = System.currentTimeMillis()
                db.execSQL(
                    "INSERT OR IGNORE INTO `folder` " +
                        "(`id`, `name`, `colorIndex`, `reserved`, `archived`, `createdAtEpochMs`, `updatedAtEpochMs`) " +
                        "VALUES ('folder_default_main', 'Lavoro principale', 1, 0, 0, $now, $now)",
                )
            }
        }

        /**
         * v7: wallet monete e registro transazioni idempotenti. Tutto additivo, nessuna
         * tabella esistente modificata.
         */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `coin_wallet` (" +
                        "`ownerKey` TEXT PRIMARY KEY NOT NULL, " +
                        "`balance` INTEGER NOT NULL DEFAULT 0, " +
                        "`unlimited` INTEGER NOT NULL DEFAULT 0, " +
                        "`updatedAtEpochMs` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `coin_transactions` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`ownerKey` TEXT NOT NULL, " +
                        "`amount` INTEGER NOT NULL, " +
                        "`reason` TEXT NOT NULL, " +
                        "`idempotencyKey` TEXT NOT NULL, " +
                        "`importSha256` TEXT, " +
                        "`createdAtEpochMs` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_coin_transactions_ownerKey_idempotencyKey` " +
                        "ON `coin_transactions` (`ownerKey`, `idempotencyKey`)",
                )
            }
        }

        /**
         * v8: gruppi locali (classificatore + conferma una tantum + rifiuto permanente)
         * e journal del cleaner telefono. Additiva, senza fallback distruttivo.
         */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `groups` (" +
                        "`id` TEXT NOT NULL, " +
                        "`fingerprint` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`kind` TEXT NOT NULL, " +
                        "`confidence` REAL NOT NULL, " +
                        "`confirmed` INTEGER NOT NULL, " +
                        "`rejected` INTEGER NOT NULL, " +
                        "`autoApproved` INTEGER NOT NULL, " +
                        "`createdAtEpochMs` INTEGER NOT NULL, " +
                        "`updatedAtEpochMs` INTEGER NOT NULL, " +
                        "`deletedAtEpochMs` INTEGER, " +
                        "PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_groups_kind` ON `groups` (`kind`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_groups_confirmed` ON `groups` (`confirmed`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_groups_rejected` ON `groups` (`rejected`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_groups_deletedAtEpochMs` ON `groups` (`deletedAtEpochMs`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_groups_fingerprint` ON `groups` (`fingerprint`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `group_members` (" +
                        "`groupId` TEXT NOT NULL, " +
                        "`threadKey` TEXT NOT NULL, " +
                        "`confidence` REAL NOT NULL, " +
                        "`confirmed` INTEGER NOT NULL, " +
                        "`updatedAtEpochMs` INTEGER NOT NULL, " +
                        "`deletedAtEpochMs` INTEGER, " +
                        "PRIMARY KEY(`groupId`, `threadKey`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_group_members_threadKey` ON `group_members` (`threadKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_group_members_deletedAtEpochMs` ON `group_members` (`deletedAtEpochMs`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cleaner_journal` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`ranAtEpochMs` INTEGER NOT NULL, " +
                        "`freeSpacePctBefore` REAL NOT NULL, " +
                        "`deletedRecordings` INTEGER NOT NULL, " +
                        "`freedBytes` INTEGER NOT NULL, " +
                        "`reason` TEXT NOT NULL, " +
                        "`detailsJson` TEXT NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cleaner_journal_ranAtEpochMs` ON `cleaner_journal` (`ranAtEpochMs`)")
            }
        }

        /**
         * v9: tipo e MIME originale del media (audio/video/image/document), additiva.
         * Le righe storiche restano valide con i nuovi campi null.
         */
        /**
         * `ALTER TABLE ... ADD COLUMN` idempotente. Perche' serve: esiste almeno un percorso reale
         * (database creato da una build con le entita' piu' nuove della sua `version`) in cui la
         * colonna c'e' gia'; senza questo controllo la migrazione muore con "duplicate column name"
         * e l'app non apre piu' il vault. Il controllo legge `PRAGMA table_info`, non tira a indovinare.
         */
        private fun SupportSQLiteDatabase.addColumnIfMissing(
            table: String,
            column: String,
            definition: String,
        ) {
            val present = query("PRAGMA table_info(`$table`)").use { cursor ->
                var found = false
                val nameIndex = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIndex >= 0 && cursor.getString(nameIndex) == column) {
                        found = true
                        break
                    }
                }
                found
            }
            if (!present) execSQL("ALTER TABLE `$table` ADD COLUMN `$column` $definition")
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.addColumnIfMissing("messages", "mediaKind", "TEXT")
                db.addColumnIfMissing("messages", "mediaMime", "TEXT")
            }
        }

        /**
         * v10: segnalazioni append-only (`cases` e `case_items`). Migrazione puramente additiva:
         * nessuna tabella esistente viene toccata o ricreata.
         */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cases` (" +
                        "`id` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`target` TEXT NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`contactKey` TEXT, " +
                        "`groupId` TEXT, " +
                        "`createdAtEpochMs` INTEGER NOT NULL, " +
                        "`updatedAtEpochMs` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cases_status` ON `cases` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cases_target` ON `cases` (`target`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cases_contactKey` ON `cases` (`contactKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cases_groupId` ON `cases` (`groupId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cases_updatedAtEpochMs` ON `cases` (`updatedAtEpochMs`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `case_items` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`caseId` TEXT NOT NULL, " +
                        "`origin` TEXT NOT NULL, " +
                        "`kind` TEXT NOT NULL, " +
                        "`mime` TEXT NOT NULL, " +
                        "`sha256` TEXT NOT NULL, " +
                        "`bytes` INTEGER NOT NULL, " +
                        "`addedAtEpochMs` INTEGER NOT NULL, " +
                        "`sourceRef` TEXT NOT NULL, " +
                        "`label` TEXT, " +
                        "`notes` TEXT, " +
                        "FOREIGN KEY(`caseId`) REFERENCES `cases`(`id`) ON UPDATE RESTRICT ON DELETE RESTRICT)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_case_items_caseId` ON `case_items` (`caseId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_case_items_addedAtEpochMs` ON `case_items` (`addedAtEpochMs`)")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_case_items_caseId_sha256` " +
                        "ON `case_items` (`caseId`, `sha256`)",
                )
            }
        }

        /**
         * v11: descrizione libera sul caso. Migrazione additiva (colonna con default vuoto),
         * nessun dato esistente viene riscritto.
         */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cases` ADD COLUMN `description` TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * v12: verdetto di qualita' misurato sul file appena chiuso (`quality`, byte/secondo).
         * Additiva: le righe storiche restano valide con stringa vuota e 0, cioe' "non misurato".
         */
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.addColumnIfMissing("recordings", "quality", "TEXT NOT NULL DEFAULT ''")
                db.addColumnIfMissing("recordings", "qualityBytesPerSecond", "INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v13: tabelle del sync dei METADATI (outbox idempotente, stato LWW, cursore di pull).
         * Additiva: tre tabelle nuove, nessuna riga esistente toccata. Le entita' erano gia'
         * dichiarate (`SyncDao.kt`) ma non registrate nel database: senza questa migrazione il
         * coordinatore di sync non aveva un DAO e il test strumentato non compilava.
         */
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sync_outbox` (" +
                        "`opId` TEXT NOT NULL, " +
                        "`entity` TEXT NOT NULL, " +
                        "`entityId` TEXT NOT NULL, " +
                        "`op` TEXT NOT NULL, " +
                        "`version` INTEGER NOT NULL, " +
                        "`payloadSha256` TEXT, " +
                        "`backupId` TEXT, " +
                        "`createdAtEpochMs` INTEGER NOT NULL, " +
                        "`sent` INTEGER NOT NULL, " +
                        "`attempts` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`opId`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sync_outbox_sent_createdAtEpochMs` " +
                        "ON `sync_outbox` (`sent`, `createdAtEpochMs`)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sync_entity_state` (" +
                        "`entity` TEXT NOT NULL, " +
                        "`entityId` TEXT NOT NULL, " +
                        "`op` TEXT NOT NULL, " +
                        "`version` INTEGER NOT NULL, " +
                        "`deviceId` TEXT NOT NULL, " +
                        "`serverSeq` INTEGER NOT NULL, " +
                        "`updatedAtEpochMs` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`entity`, `entityId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sync_cursor` (" +
                        "`id` TEXT NOT NULL, " +
                        "`lastPulledSeq` INTEGER NOT NULL, " +
                        "`updatedAtEpochMs` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
            }
        }

        /**
         * v14: stato di lettura dei messaggi (`readAtEpochMs`). Additiva: una colonna nullable,
         * nessuna riga esistente toccata; i messaggi gia' importati restano "non letti" finche'
         * l'utente non li apre, che e' l'unica cosa vera che possiamo dire di loro.
         */
        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `readAtEpochMs` INTEGER")
            }
        }

        /**
         * v15: trascrizioni on-device. Additiva: una tabella nuova con indice unico su
         * `recordingId`, nessuna riga esistente toccata. La DDL vive in [TranscriptSchema]
         * perche' lo stesso testo lo verifica il test JVM contro l'entita'.
         */
        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(TranscriptSchema.CREATE_TABLE)
                db.execSQL(TranscriptSchema.CREATE_INDEX)
            }
        }

        /**
         * v16: riassunto della trascrizione (pallini, fonte, data). Additiva e idempotente:
         * le righe esistenti restano valide con riassunto nullo, cioe' "non ancora generato".
         */
        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                TranscriptSchema.SUMMARY_COLUMNS.forEach { (column, type) ->
                    db.addColumnIfMissing(TranscriptSchema.TABLE, column, type)
                }
            }
        }

        /** Migrazioni in un unico punto: l'app e i test di migrazione usano le stesse. */
        fun migrations(): Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
        )

        @Volatile
        private var instance: VaultDatabase? = null

        fun get(context: Context): VaultDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    VaultDatabase::class.java,
                    DB_NAME,
                )
                    .addMigrations(*migrations())
                    .build()
                    .also { instance = it }
            }
    }
}
