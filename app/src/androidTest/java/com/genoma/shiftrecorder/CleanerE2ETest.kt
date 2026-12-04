package com.genoma.shiftrecorder

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.genoma.shiftrecorder.cleaner.RetentionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class CleanerE2ETest {

    @Test
    fun cleanerRemovesOnlyOldBackedUpFilesAndPreservesSoleCopies() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "cleaner-e2e-${System.currentTimeMillis()}").apply { mkdirs() }
        val oldBacked = File(dir, "old-backed.m4a").apply { writeBytes(ByteArray(4096) { 1 }) }
        val oldUnsafe = File(dir, "old-unsafe.m4a").apply { writeBytes(ByteArray(4096) { 2 }) }
        val newBacked = File(dir, "new-backed.m4a").apply { writeBytes(ByteArray(4096) { 3 }) }

        val records = listOf(
            RetentionPolicy.CleanableRecord(1L, oldUnsafe.absolutePath, oldUnsafe.length(), 1_000L, backupVerified = false, exported = false),
            RetentionPolicy.CleanableRecord(2L, oldBacked.absolutePath, oldBacked.length(), 2_000L, backupVerified = true, exported = false),
            RetentionPolicy.CleanableRecord(3L, newBacked.absolutePath, newBacked.length(), 9_000L, backupVerified = true, exported = false),
        )
        // Spazio libero 10% su 100 KB -> target 25% -> servono 15 KB, ma qui oldBacked (4KB) + newBacked (4KB)
        val decision = RetentionPolicy.decide(
            records = records,
            storage = RetentionPolicy.StorageSnapshot(totalBytes = 100_000L, freeBytes = 10_000L),
            thresholdPct = 0.20f,
            targetPct = 0.14f,
        )

        assertTrue(decision.shouldClean)
        assertEquals(listOf(2L), decision.toDelete.map { it.id })
        decision.toDelete.forEach { File(it.filePath).delete() }

        assertFalse(oldBacked.exists())
        assertTrue(oldUnsafe.exists())
        assertTrue(newBacked.exists())
        dir.deleteRecursively()
    }
}

