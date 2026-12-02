package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSessionGrouperTest {

    private fun row(
        id: Long,
        group: String?,
        title: String?,
        start: Long,
        end: Long,
        bytes: Long = 100,
    ) = RecordingEntity(
        id = id,
        sessionId = "s$id",
        shiftId = "manual",
        startedAtEpochMs = start,
        endedAtEpochMs = end,
        durationMs = end - start,
        phoneNumber = null,
        contactName = title,
        contactSource = "live",
        engine = "STANDALONE",
        source = "AMBIENT",
        filePath = "/tmp/$id.wav",
        fileSizeBytes = bytes,
        sha256 = "hash$id",
        segmentIndex = 0,
        interrupted = false,
        notes = null,
        createdAtEpochMs = start,
        liveGroupId = group,
        liveTitle = title,
    )

    @Test
    fun lePartiDellaStessaSessioneDiventanoUnaSolaVoce() {
        val sessions = LiveSessionGrouper.group(
            listOf(
                row(1, "g1", "Colloquio con il capo", 1_000, 61_000),
                row(2, "g1", "Colloquio con il capo", 61_000, 121_000),
                row(3, "g2", "Riunione", 2_000, 32_000),
            ),
        )
        assertEquals(2, sessions.size)
        val first = sessions.first { it.groupId == "g1" }
        assertEquals(2, first.parts)
        assertEquals(120_000, first.durationMs)
        assertEquals("Colloquio con il capo", first.title)
        assertEquals(1_000, first.startedAtEpochMs)
        assertEquals(121_000, first.endedAtEpochMs)
    }

    @Test
    fun leChiamateNormaliRestanoFuori() {
        val sessions = LiveSessionGrouper.group(
            listOf(
                row(1, null, null, 1_000, 2_000),
                row(2, "", null, 3_000, 4_000),
            ),
        )
        assertTrue(sessions.isEmpty())
    }

    @Test
    fun leSessioniSonoOrdinateDallaPiuRecente() {
        val sessions = LiveSessionGrouper.group(
            listOf(
                row(1, "vecchia", "Vecchia", 1_000, 2_000),
                row(2, "nuova", "Nuova", 9_000, 10_000),
            ),
        )
        assertEquals(listOf("nuova", "vecchia"), sessions.map { it.groupId })
    }

    @Test
    fun senzaTitoloUsaIlNomeDelContatto() {
        val sessions = LiveSessionGrouper.group(
            listOf(row(1, "g1", null, 1_000, 2_000).copy(contactName = "Sessione libera")),
        )
        assertEquals("Sessione libera", sessions.single().title)
    }
}
