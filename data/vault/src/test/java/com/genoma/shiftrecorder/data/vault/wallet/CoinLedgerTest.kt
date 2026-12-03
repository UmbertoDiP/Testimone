package com.genoma.shiftrecorder.data.vault.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoinLedgerTest {

    private val baseOwner = "local_user"
    private val nowMs = 1_700_000_000_000L

    @Test
    fun spend_succeedsAndDeductsBalanceWhenFundsSufficient() {
        val wallet = CoinWalletEntity(
            ownerKey = baseOwner,
            balance = CoinPolicy.INITIAL_GRANT,
            unlimited = false,
            updatedAtEpochMs = nowMs,
        )

        val result = CoinLedger.spend(
            wallet = wallet,
            amount = 10,
            key = "import:msg:batch-1",
            seenKeys = emptySet(),
        )

        assertEquals(CoinLedger.SpendResult.Ok(40), result)
    }

    @Test
    fun spend_returnsInsufficientWhenBalanceTooLowOrWalletMissing() {
        val wallet = CoinWalletEntity(
            ownerKey = baseOwner,
            balance = 40,
            unlimited = false,
            updatedAtEpochMs = nowMs,
        )

        val tooHigh = CoinLedger.spend(
            wallet = wallet,
            amount = 100,
            key = "import:msg:batch-2",
            seenKeys = emptySet(),
        )
        assertEquals(CoinLedger.SpendResult.Insufficient, tooHigh)

        val missingWallet = CoinLedger.spend(
            wallet = null,
            amount = 1,
            key = "import:msg:batch-3",
            seenKeys = emptySet(),
        )
        assertEquals(CoinLedger.SpendResult.Insufficient, missingWallet)

        val nonPositiveAmount = CoinLedger.spend(
            wallet = wallet,
            amount = 0,
            key = "import:msg:batch-4",
            seenKeys = emptySet(),
        )
        assertEquals(CoinLedger.SpendResult.Insufficient, nonPositiveAmount)
    }

    @Test
    fun spend_returnsDuplicateWhenKeyAlreadySeenOrSameShaReimported() {
        val wallet = CoinWalletEntity(
            ownerKey = baseOwner,
            balance = CoinPolicy.INITIAL_GRANT,
            unlimited = false,
            updatedAtEpochMs = nowMs,
        )
        val sha256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        val idempotencyKey = "import:sha256:$sha256"

        val firstAttempt = CoinLedger.spend(
            wallet = wallet,
            amount = 5,
            key = idempotencyKey,
            seenKeys = emptySet(),
        )
        assertEquals(CoinLedger.SpendResult.Ok(45), firstAttempt)

        val updatedWallet = wallet.copy(balance = 45)
        val seenKeys = setOf(idempotencyKey)

        val secondAttemptSameSha = CoinLedger.spend(
            wallet = updatedWallet,
            amount = 5,
            key = idempotencyKey,
            seenKeys = seenKeys,
        )
        assertEquals(CoinLedger.SpendResult.Duplicate, secondAttemptSameSha)
    }

    @Test
    fun spend_returnsUnlimitedForAdminWalletRegardlessOfBalance() {
        val adminWallet = CoinWalletEntity(
            ownerKey = "admin_user",
            balance = 0,
            unlimited = CoinPolicy.isUnlimited("ADMIN"),
            updatedAtEpochMs = nowMs,
        )

        val result = CoinLedger.spend(
            wallet = adminWallet,
            amount = 999,
            key = "import:audio:session-1",
            seenKeys = emptySet(),
        )

        assertEquals(CoinLedger.SpendResult.Unlimited, result)
    }

    @Test
    fun helperDelegations_matchCoinPolicy() {
        assertEquals(2, CoinLedger.coinsForMessages(1500))
        assertEquals(3, CoinLedger.coinsForAudioMinutes(25))
    }
}

