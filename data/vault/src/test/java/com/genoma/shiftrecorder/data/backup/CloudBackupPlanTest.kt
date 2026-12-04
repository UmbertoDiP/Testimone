package com.genoma.shiftrecorder.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** L'id del manifest deve essere il suo chunkId: senza, il pannello non puo' decifrarlo. */
class CloudBackupPlanTest {

    @Test
    fun manifestIdIsTheChunkIdItself() {
        val chunkId = "AbCdEfGh1234_-xyz9876543210ABCDEFGHIJKLMNOPQ"
        val id = CloudBackupPlan.manifestId(chunkId)
        assertEquals("m-$chunkId", id)
        assertEquals(chunkId, id.removePrefix("m-"))
        assertTrue("id troppo lungo per il worker", id.length <= 64)
    }

    @Test
    fun manifestIdRejectsShortOrEmpty() {
        for (bad in listOf("", "short", "abc-def")) {
            try {
                CloudBackupPlan.manifestId(bad)
                fail("atteso errore per chunkId '$bad'")
            } catch (expected: IllegalArgumentException) {
                // atteso
            }
        }
    }

    @Test
    fun remoteIdStillHexAndTruncated() {
        val sha = "a".repeat(64)
        val id = CloudBackupPlan.remoteId("f", sha)
        assertTrue(id.length <= 64)
        assertTrue(id.startsWith("f-"))
    }
}
