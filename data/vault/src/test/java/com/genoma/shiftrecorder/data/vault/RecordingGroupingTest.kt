package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class RecordingGroupingTest {

    private val zone = ZoneId.of("Europe/Rome")

    private fun record(
        id: Long,
        at: String,
        durationMs: Long = 60_000,
        number: String? = null,
        name: String? = null,
        session: String = "s$id",
    ) = RecordingEntity(
        id = id,
        sessionId = session,
        shiftId = "shift",
        startedAtEpochMs = java.time.LocalDateTime.parse(at).atZone(zone).toInstant().toEpochMilli(),
        endedAtEpochMs = java.time.LocalDateTime.parse(at).atZone(zone).toInstant().toEpochMilli() + durationMs,
        durationMs = durationMs,
        phoneNumber = number,
        contactName = name,
        contactSource = null,
        engine = "STANDALONE",
        source = "AMBIENT",
        filePath = "/tmp/$session.m4a",
        fileSizeBytes = 1024,
        sha256 = "hash",
        segmentIndex = 0,
        interrupted = false,
        notes = null,
        createdAtEpochMs = 0,
    )

    @Test
    fun `giorno nel fuso locale, non in UTC`() {
        // 00:30 a Roma e' ancora il giorno prima in UTC: la chiave deve seguire il telefono.
        val lateNight = record(1, "2026-12-09T00:30:00")
        assertEquals(LocalDate.of(2026, 12, 9).toEpochDay(), RecordingGrouping.dayKeyOf(lateNight, zone))
    }

    @Test
    fun `conteggi per giorno ignorano le altre date`() {
        val records = listOf(
            record(1, "2026-12-09T09:12:00"),
            record(2, "2026-12-09T11:40:00"),
            record(3, "2026-12-08T18:20:00"),
        )
        val counts = RecordingGrouping.countsByDay(records, zone)
        assertEquals(2, counts[LocalDate.of(2026, 12, 9).toEpochDay()])
        assertEquals(1, counts[LocalDate.of(2026, 12, 8).toEpochDay()])
    }

    @Test
    fun `forDay restituisce solo quel giorno dal piu recente`() {
        val day = LocalDate.of(2026, 12, 9).toEpochDay()
        val records = listOf(
            record(1, "2026-12-09T09:12:00"),
            record(2, "2026-12-09T11:40:00"),
            record(3, "2026-12-08T18:20:00"),
        )
        val result = RecordingGrouping.forDay(records, day, zone)
        assertEquals(listOf(2L, 1L), result.map { it.id })
    }

    @Test
    fun `il numero vince sul nome e unisce la stessa persona`() {
        val records = listOf(
            record(1, "2026-12-09T09:12:00", number = "+39 333 123 4567", name = "Mario Rossi"),
            record(2, "2026-12-09T11:40:00", number = "+393331234567", name = "Mario R."),
        )
        val groups = RecordingGrouping.byContact(records)
        assertEquals(1, groups.size)
        assertEquals(2, groups.first().count)
        assertEquals("Mario Rossi", groups.first().displayName)
    }

    @Test
    fun `senza numero raggruppa per nome`() {
        val records = listOf(
            record(1, "2026-12-09T09:12:00", name = "Anna Bianchi"),
            record(2, "2026-12-09T11:40:00", name = "anna bianchi"),
            record(3, "2026-12-09T12:00:00", name = "Carlo"),
        )
        val groups = RecordingGrouping.byContact(records)
        assertEquals(2, groups.size)
        val anna = groups.first { it.displayName?.equals("Anna Bianchi", ignoreCase = true) == true }
        assertEquals(2, anna.count)
    }

    @Test
    fun `sconosciuti in fondo e con etichetta`() {
        val records = listOf(
            record(1, "2026-12-09T09:12:00"),
            record(2, "2026-12-09T10:00:00", name = "Anna"),
        )
        val groups = RecordingGrouping.byContact(records, unknownLabel = "Sconosciuti")
        assertEquals("Sconosciuti", groups.last().displayName)
        assertTrue(groups.last().key.isUnknown)
        assertEquals("Anna", groups.first().displayName)
    }

    @Test
    fun `totali coerenti su giorno e contatto`() {
        val records = listOf(
            record(1, "2026-12-09T09:12:00", durationMs = 151_000, name = "Mario"),
            record(2, "2026-12-09T11:40:00", durationMs = 303_000, name = "Mario"),
            record(3, "2026-12-09T14:20:00", durationMs = 60_000, name = "Anna"),
        )
        val day = RecordingGrouping.days(records, zone).single()
        assertEquals(3, day.count)
        assertEquals(514_000, day.totalDurationMs)
        assertEquals(2, day.contactCount)
        assertEquals(454_000, day.contacts.first { it.displayName == "Mario" }.totalDurationMs)
    }

    @Test
    fun `giorni ordinati dal piu recente`() {
        val records = listOf(
            record(1, "2026-12-08T09:00:00"),
            record(2, "2026-12-10T09:00:00"),
            record(3, "2026-12-09T09:00:00"),
        )
        val days = RecordingGrouping.days(records, zone).map { it.date }
        assertEquals(
            listOf(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 8)),
            days,
        )
    }

    @Test
    fun `normalizzazione numeri non inventa prefissi`() {
        assertEquals("+393331234567", RecordingGrouping.normalizeNumber("+39 333 123 4567"))
        assertEquals("3331234567", RecordingGrouping.normalizeNumber("333 123 4567"))
        assertNull(RecordingGrouping.normalizeNumber("   "))
        assertNull(RecordingGrouping.normalizeNumber("abc"))
        val keyA = RecordingGrouping.normalizeNumber("3331234567")
        val keyB = RecordingGrouping.normalizeNumber("+393331234567")
        assertTrue("senza prefisso non deve coincidere", keyA != keyB)
    }

    @Test
    fun `selezione per id e ricerca per nome o numero`() {
        val records = listOf(
            record(1, "2026-12-09T09:12:00", number = "+393331234567", name = "Mario Rossi"),
            record(2, "2026-12-09T11:40:00", number = "+393339999999", name = "Anna Bianchi"),
        )
        assertEquals(listOf(2L), RecordingGrouping.selectByIds(records, setOf(2L)).map { it.id })
        assertEquals(listOf(1L), RecordingGrouping.search(records, "mario").map { it.id })
        assertEquals(listOf(1L), RecordingGrouping.search(records, "333 123").map { it.id })
        assertEquals(2, RecordingGrouping.search(records, "  ").size)
    }

    @Test
    fun `nomi archivio senza caratteri vietati e distinguibili`() {
        val day = LocalDate.of(2026, 12, 9).toEpochDay()
        assertEquals("testimone-giorno-2026-12-09", ArchiveNaming.forDay(day))
        assertEquals("testimone-contatto-Mario-Rossi", ArchiveNaming.forContact("Mario Rossi"))
        assertEquals("testimone-contatto-sconosciuti", ArchiveNaming.forContact(null))
        assertEquals("testimone-contatto-a-b-c-d", ArchiveNaming.forContact("a/b:c*d"))
        assertEquals("testimone-selezione-3-20261209-101500", ArchiveNaming.forSelection(3, "20261209-101500"))
        assertEquals("testimone-mese-2026-12", ArchiveNaming.forMonth(2026, 12))
        assertTrue(ArchiveNaming.sanitize("   ") == "testimone")
        assertTrue("nome troppo lungo va tagliato", ArchiveNaming.sanitize("x".repeat(200)).length <= 60)
    }
}
