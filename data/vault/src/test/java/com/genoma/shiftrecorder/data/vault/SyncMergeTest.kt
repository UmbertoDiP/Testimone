package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMergeTest {

    private fun state(
        entity: String = "group",
        entityId: String = "g-1",
        op: String = "upsert",
        version: Int = 1,
        deviceId: String = "dev-a",
        seq: Long = 1L,
    ) = SyncEntityState(entity, entityId, op, version, deviceId, seq, 1000L)

    @Test
    fun lwwVersionAndLexicographicTieBreak() {
        assertTrue(SyncMergeEngine.shouldApply(null, state(version = 1)))
        assertTrue(SyncMergeEngine.shouldApply(state(version = 1), state(version = 2)))
        assertFalse(SyncMergeEngine.shouldApply(state(version = 2), state(version = 1, deviceId = "dev-z")))
        assertTrue(SyncMergeEngine.shouldApply(state(version = 2, deviceId = "dev-a"), state(version = 2, deviceId = "dev-b")))
        assertFalse(SyncMergeEngine.shouldApply(state(version = 2, deviceId = "dev-b"), state(version = 2, deviceId = "dev-a")))
    }

    @Test
    fun tombstoneNeverResurrects() {
        val deleted = state(op = "delete", version = 2, deviceId = "dev-a")
        val revive = state(op = "upsert", version = 99, deviceId = "dev-z")
        assertFalse(SyncMergeEngine.shouldApply(deleted, revive))
    }

    @Test(expected = IllegalArgumentException::class)
    fun immutableContentEntityIsRejected() {
        SyncMergeEngine.shouldApply(null, state(entity = "audio_content"))
    }
}

