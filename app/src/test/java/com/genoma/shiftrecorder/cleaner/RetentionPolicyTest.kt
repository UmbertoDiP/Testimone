package com.genoma.shiftrecorder.cleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetentionPolicyTest {

    @Test
    fun `does not clean when free space is at or above 20 percent`() {
        val records = listOf(
            RetentionPolicy.CleanableRecord(1L, "/a.m4a", 50_000_000L, 1_000L, backupVerified = true, exported = false),
        )
        val storage = RetentionPolicy.StorageSnapshot(totalBytes = 1_000_000_000L, freeBytes = 250_000_000L)

        val decision = RetentionPolicy.decide(records, storage)
        assertFalse(decision.shouldClean)
        assertTrue(decision.toDelete.isEmpty())
        assertEquals(1, decision.toKeep.size)
    }

    @Test
    fun `never deletes an unbacked and unexported sole copy even when space is critical`() {
        val records = listOf(
            RetentionPolicy.CleanableRecord(1L, "/sole.m4a", 200_000_000L, 1_000L, backupVerified = false, exported = false),
            RetentionPolicy.CleanableRecord(2L, "/sole2.m4a", 200_000_000L, 2_000L, backupVerified = false, exported = false),
        )
        val storage = RetentionPolicy.StorageSnapshot(totalBytes = 1_000_000_000L, freeBytes = 50_000_000L)

        val decision = RetentionPolicy.decide(records, storage)
        assertFalse(decision.shouldClean)
        assertTrue(decision.toDelete.isEmpty())
        assertEquals(2, decision.skippedUnsafeCount)
        assertEquals(2, decision.toKeep.size)
    }

    @Test
    fun `deletes oldest first only among backed up or exported records`() {
        val records = listOf(
            RetentionPolicy.CleanableRecord(1L, "/oldest_unsafe.m4a", 100_000_000L, 1_000L, backupVerified = false, exported = false),
            RetentionPolicy.CleanableRecord(2L, "/old_backed.m4a", 80_000_000L, 2_000L, backupVerified = true, exported = false),
            RetentionPolicy.CleanableRecord(3L, "/mid_exported.m4a", 80_000_000L, 3_000L, backupVerified = false, exported = true),
            RetentionPolicy.CleanableRecord(4L, "/new_backed.m4a", 80_000_000L, 4_000L, backupVerified = true, exported = false),
        )
        // 15% free (150MB / 1GB) -> target 25% (250MB) -> needs 100MB -> deletes #2 (80MB) + #3 (80MB) = 160MB; keeps #1 (unsafe) and #4 (newest).
        val storage = RetentionPolicy.StorageSnapshot(totalBytes = 1_000_000_000L, freeBytes = 150_000_000L)

        val decision = RetentionPolicy.decide(records, storage)
        assertTrue(decision.shouldClean)
        assertEquals(listOf(2L, 3L), decision.toDelete.map { it.id })
        assertEquals(1, decision.skippedUnsafeCount)
        assertTrue(decision.toKeep.any { it.id == 1L })
        assertTrue(decision.toKeep.any { it.id == 4L })
    }
}

