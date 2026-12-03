package com.genoma.shiftrecorder.data.vault.wallet

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

/**
 * Data Access Object per la gestione transazionale e idempotente del portafoglio monete
 * e del relativo registro delle transazioni.
 */
@Dao
abstract class CoinWalletDao {

    @Query("SELECT * FROM coin_wallet WHERE ownerKey = :ownerKey LIMIT 1")
    abstract fun get(ownerKey: String): CoinWalletEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract fun insertWallet(wallet: CoinWalletEntity): Long

    @Query("SELECT balance FROM coin_wallet WHERE ownerKey = :ownerKey")
    abstract fun balance(ownerKey: String): Int?

    @Query("SELECT COUNT(*) FROM coin_transactions WHERE ownerKey = :ownerKey AND idempotencyKey = :key")
    protected abstract fun countLedgerKey(ownerKey: String, key: String): Int

    @Query(
        "UPDATE coin_wallet " +
            "SET balance = balance + :amount, updatedAtEpochMs = :now " +
            "WHERE ownerKey = :ownerKey AND balance + :amount >= 0",
    )
    protected abstract fun applyGrantDelta(ownerKey: String, amount: Int, now: Long): Int

    @Query(
        "UPDATE coin_wallet " +
            "SET balance = balance - :amount, updatedAtEpochMs = :now " +
            "WHERE ownerKey = :ownerKey AND balance >= :amount",
    )
    protected abstract fun applySpendDelta(ownerKey: String, amount: Int, now: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertTransactionEntity(tx: CoinTransactionEntity): Long

    private fun ledgerKeyExists(ownerKey: String, key: String): Boolean =
        countLedgerKey(ownerKey, key) > 0

    private fun insertTransaction(
        ownerKey: String,
        amount: Int,
        reason: String,
        idempotencyKey: String,
        importSha256: String?,
        createdAtEpochMs: Long,
    ): Long = insertTransactionEntity(
        CoinTransactionEntity(
            ownerKey = ownerKey,
            amount = amount,
            reason = reason,
            idempotencyKey = idempotencyKey,
            importSha256 = importSha256,
            createdAtEpochMs = createdAtEpochMs,
        ),
    )

    /**
     * Accredita (o rettifica) [amount] monete sul wallet di [ownerKey] in modo idempotente.
     *
     * @return il nuovo saldo aggiornato, oppure -1 se [key] e' gia' presente nel ledger,
     *         se il wallet non esiste o se l'operazione porterebbe il saldo sotto zero.
     */
    @Transaction
    open fun grant(
        ownerKey: String,
        amount: Int,
        key: String,
        reason: String,
        sha: String? = null,
        now: Long = System.currentTimeMillis(),
    ): Int {
        if (ledgerKeyExists(ownerKey, key)) {
            return -1
        }
        val updatedRows = applyGrantDelta(ownerKey, amount, now)
        if (updatedRows == 0) {
            return -1
        }
        insertTransaction(
            ownerKey = ownerKey,
            amount = amount,
            reason = reason,
            idempotencyKey = key,
            importSha256 = sha,
            createdAtEpochMs = now,
        )
        return balance(ownerKey) ?: -1
    }

    /**
     * Addebita [amount] monete dal wallet di [ownerKey] in modo atomico e idempotente.
     *
     * @return il nuovo saldo dopo la spesa, [CoinLedger.UNLIMITED_SENTINEL] per profili illimitati,
     *         -2 se [key] e' gia' presente nel ledger (duplicato),
     *         -1 se [amount] <= 0, se il wallet non esiste o se il saldo e' insufficiente.
     */
    @Transaction
    open fun spend(
        ownerKey: String,
        amount: Int,
        key: String,
        sha: String? = null,
        now: Long = System.currentTimeMillis(),
    ): Int {
        if (amount <= 0) {
            return -1
        }
        if (ledgerKeyExists(ownerKey, key)) {
            return -2
        }
        val wallet = get(ownerKey) ?: return -1
        if (wallet.unlimited) {
            insertTransaction(
                ownerKey = ownerKey,
                amount = 0,
                reason = "admin_grant",
                idempotencyKey = key,
                importSha256 = sha,
                createdAtEpochMs = now,
            )
            return CoinLedger.UNLIMITED_SENTINEL
        }
        val updatedRows = applySpendDelta(ownerKey, amount, now)
        if (updatedRows == 0) {
            return -1
        }
        insertTransaction(
            ownerKey = ownerKey,
            amount = -amount,
            reason = "spend",
            idempotencyKey = key,
            importSha256 = sha,
            createdAtEpochMs = now,
        )
        return balance(ownerKey) ?: -1
    }
}
