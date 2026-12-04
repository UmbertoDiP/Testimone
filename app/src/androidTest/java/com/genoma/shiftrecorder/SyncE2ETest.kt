package com.genoma.shiftrecorder

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.genoma.shiftrecorder.data.vault.SyncCursorEntity
import com.genoma.shiftrecorder.data.vault.SyncEntityState
import com.genoma.shiftrecorder.data.vault.SyncMergeEngine
import com.genoma.shiftrecorder.data.vault.SyncOutboxEntity
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifica strumentata del sync metadati su Room in-memory:
 * - outbox idempotente per opId
 * - merge LWW + tombstone irreversibile
 * - salvataggio cursore su pull parziale
 */
@RunWith(AndroidJUnit4::class)
class SyncE2ETest {

    private lateinit var db: VaultDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            VaultDatabase::class.java,
        ).build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun outboxIdempotentAndMarkSent() = runBlocking {
        val dao = db.syncDao()
        val op = SyncOutboxEntity(
            opId = "op-e2e-1",
            entity = "group",
            entityId = "grp-work",
            op = "upsert",
            version = 1,
            createdAtEpochMs = 1_700_000_000_000L,
        )
        dao.enqueue(op)
        dao.enqueue(op) // duplicato ignorato
        val pending = dao.pendingOutbox()
        assertEquals(1, pending.size)
        assertEquals("op-e2e-1", pending[0].opId)

        dao.markSent(listOf("op-e2e-1"))
        assertTrue(dao.pendingOutbox().isEmpty())
    }

    @Test
    fun tombstoneAndPartialPullCursorPersist() = runBlocking {
        val dao = db.syncDao()
        val first = SyncEntityState("folder", "f-1", "upsert", 1, "dev-a", 10L, 1000L)
        assertTrue(SyncMergeEngine.shouldApply(null, first))
        dao.upsertEntityState(first)

        val tombstone = SyncEntityState("folder", "f-1", "delete", 2, "dev-b", 11L, 2000L)
        assertTrue(SyncMergeEngine.shouldApply(dao.entityState("folder", "f-1"), tombstone))
        dao.upsertEntityState(tombstone)

        // Tentativo di resurrezione rifiutato
        val revive = SyncEntityState("folder", "f-1", "upsert", 99, "dev-z", 12L, 3000L)
        assertFalse(SyncMergeEngine.shouldApply(dao.entityState("folder", "f-1"), revive))

        // Cursore pull parziale
        dao.saveCursor(SyncCursorEntity(id = "default", lastPulledSeq = 11L, updatedAtEpochMs = 2000L))
        val cur = dao.cursor()
        assertNotNull(cur)
        assertEquals(11L, cur!!.lastPulledSeq)
    }
}

