package com.genoma.shiftrecorder.service.shift

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La rotazione dell'ambient e' quello che impedisce il ritorno del difetto del 2026-12-11:
 * un unico file da 44 MB, OutOfMemory in cifratura e chunk mai indicizzato.
 */
class AmbientChunkingTest {

    @Test
    fun `ruota solo dopo la durata della parte`() {
        assertFalse(AmbientChunking.shouldRotate(ActiveKind.AMBIENT, null, 29L * 60L * 1000L))
        assertTrue(AmbientChunking.shouldRotate(ActiveKind.AMBIENT, null, 30L * 60L * 1000L))
        assertTrue(AmbientChunking.shouldRotate(ActiveKind.AMBIENT, null, 31L * 60L * 1000L))
    }

    @Test
    fun `non tocca le chiamate`() {
        assertFalse(AmbientChunking.shouldRotate(ActiveKind.SIM, null, 2L * 60L * 60L * 1000L))
        assertFalse(AmbientChunking.shouldRotate(ActiveKind.VOIP, null, 2L * 60L * 60L * 1000L))
        assertFalse(AmbientChunking.shouldRotate(null, null, 2L * 60L * 60L * 1000L))
    }

    @Test
    fun `la sessione libera ha gia' le sue parti`() {
        assertFalse(
            AmbientChunking.shouldRotate(
                kind = ActiveKind.AMBIENT,
                liveGroupId = "gruppo-1",
                elapsedMs = 3L * 60L * 60L * 1000L,
            ),
        )
    }
}