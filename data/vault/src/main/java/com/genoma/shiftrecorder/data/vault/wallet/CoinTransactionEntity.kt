package com.genoma.shiftrecorder.data.vault.wallet

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Voce immutabile del registro contabile (ledger) delle operazioni sul wallet.
 * L'indice univoco su (ownerKey, idempotencyKey) garantisce l'idempotenza di accrediti e addebiti.
 */
@Entity(
    tableName = "coin_transactions",
    indices = [
        Index(value = ["ownerKey", "idempotencyKey"], unique = true),
    ],
)
data class CoinTransactionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "ownerKey")
    val ownerKey: String,
    @ColumnInfo(name = "amount")
    val amount: Int,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "idempotencyKey")
    val idempotencyKey: String,
    @ColumnInfo(name = "importSha256")
    val importSha256: String? = null,
    @ColumnInfo(name = "createdAtEpochMs")
    val createdAtEpochMs: Long,
)
