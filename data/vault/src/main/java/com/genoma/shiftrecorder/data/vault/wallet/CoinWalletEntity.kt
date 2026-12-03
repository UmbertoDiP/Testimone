package com.genoma.shiftrecorder.data.vault.wallet

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Stato corrente del portafoglio monete associato a un proprietario locale.
 */
@Entity(tableName = "coin_wallet")
data class CoinWalletEntity(
    @PrimaryKey
    @ColumnInfo(name = "ownerKey")
    val ownerKey: String,
    @ColumnInfo(name = "balance")
    val balance: Int = 0,
    @ColumnInfo(name = "unlimited")
    val unlimited: Boolean = false,
    @ColumnInfo(name = "updatedAtEpochMs")
    val updatedAtEpochMs: Long,
)
