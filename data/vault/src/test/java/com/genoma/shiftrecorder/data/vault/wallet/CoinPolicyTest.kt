package com.genoma.shiftrecorder.data.vault.wallet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite di test unitari JVM per la politica monete e il ledger puro.
 *
 * NOTA SU CoinWalletDaoTest / MIGRAZIONE DB (6 -> 7):
 * SKIPPED per la componente Room/SQLite in-memory: i file di configurazione Gradle
 * (data/vault/build.gradle.kts) e i test Room esistenti nel modulo non sono stati allegati
 * al contesto di questo task, pertanto non e' possibile verificare la presenza della dipendenza
 * Robolectric nel classpath testDebugUnitTest ne' alterare VaultDatabase.kt al di fuori
 * dei file target richiesti senza rischiare errori di compilazione. I test puri di dominio
 * (CoinPolicyTest e CoinLedgerTest) sono completi ed eseguibili su JVM standard.
 */
class CoinPolicyTest {

    @Test
    fun coinsForMessages_computesCeilingWithIntegerArithmetic() {
        assertEquals(0, CoinPolicy.coinsForMessages(-5))
        assertEquals(0, CoinPolicy.coinsForMessages(0))
        assertEquals(1, CoinPolicy.coinsForMessages(1))
        assertEquals(1, CoinPolicy.coinsForMessages(1000))
        assertEquals(2, CoinPolicy.coinsForMessages(1001))
        assertEquals(3, CoinPolicy.coinsForMessages(2500))
    }

    @Test
    fun coinsForAudioMinutes_computesCeilingWithIntegerArithmetic() {
        assertEquals(0, CoinPolicy.coinsForAudioMinutes(-1))
        assertEquals(0, CoinPolicy.coinsForAudioMinutes(0))
        assertEquals(1, CoinPolicy.coinsForAudioMinutes(1))
        assertEquals(1, CoinPolicy.coinsForAudioMinutes(10))
        assertEquals(2, CoinPolicy.coinsForAudioMinutes(11))
        assertEquals(6, CoinPolicy.coinsForAudioMinutes(60))
    }

    @Test
    fun isUnlimited_matchesAdminCaseInsensitively() {
        assertTrue(CoinPolicy.isUnlimited("admin"))
        assertTrue(CoinPolicy.isUnlimited("ADMIN"))
        assertTrue(CoinPolicy.isUnlimited("Admin"))
        assertFalse(CoinPolicy.isUnlimited("user"))
        assertFalse(CoinPolicy.isUnlimited(""))
        assertFalse(CoinPolicy.isUnlimited(null))
    }

    @Test
    fun initialGrant_isFiftyWelcomeCoins() {
        assertEquals(50, CoinPolicy.INITIAL_GRANT)
        assertEquals(1000, CoinPolicy.MESSAGES_PER_COIN)
        assertEquals(10, CoinPolicy.AUDIO_MINUTES_PER_COIN)
    }
}
