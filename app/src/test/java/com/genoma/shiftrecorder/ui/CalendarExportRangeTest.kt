package com.genoma.shiftrecorder.ui

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarExportRangeTest {

    private val zone: ZoneId = ZoneId.of("Europe/Rome")
    private val locale = Locale.ITALIAN

    private fun bounds(
        preset: CalendarExportPreset,
        selected: LocalDate = LocalDate.of(2026, 12, 2),
        visible: YearMonth = YearMonth.of(2026, 12),
        customStart: YearMonth = YearMonth.of(2026, 12),
        customEnd: YearMonth = YearMonth.of(2026, 12),
    ) = computeCalendarRange(
        preset = preset,
        selectedDate = selected,
        visibleMonth = visible,
        firstDayOfWeek = DayOfWeek.MONDAY,
        customStart = customStart,
        customEnd = customEnd,
        zone = zone,
        locale = locale,
    )

    @Test
    fun `giorno copre dalle 00 alle 23 59 59 999`() {
        val b = bounds(CalendarExportPreset.DAY)
        assertTrue(b.isValid)
        val start = java.time.Instant.ofEpochMilli(b.fromMs).atZone(zone)
        val end = java.time.Instant.ofEpochMilli(b.toMs).atZone(zone)
        assertEquals(LocalTime.MIDNIGHT, start.toLocalTime())
        assertEquals(LocalDate.of(2026, 12, 2), start.toLocalDate())
        assertEquals(LocalDate.of(2026, 12, 2), end.toLocalDate())
        assertEquals(LocalTime.of(23, 59, 59, 999_000_000), end.toLocalTime())
    }

    @Test
    fun `settimana a cavallo di anno parte dal lunedi e finisce la domenica`() {
        val b = bounds(
            preset = CalendarExportPreset.WEEK,
            selected = LocalDate.of(2026, 12, 30),
        )
        val start = java.time.Instant.ofEpochMilli(b.fromMs).atZone(zone).toLocalDate()
        val end = java.time.Instant.ofEpochMilli(b.toMs).atZone(zone).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 28), start)
        assertEquals(LocalDate.of(2027, 1, 3), end)
        assertTrue(b.humanLabel.contains("2026"))
    }

    @Test
    fun `mese bisestile chiude il 29 febbraio`() {
        val b = bounds(
            preset = CalendarExportPreset.MONTH,
            visible = YearMonth.of(2024, 2),
        )
        val end = java.time.Instant.ofEpochMilli(b.toMs).atZone(zone).toLocalDate()
        assertEquals(LocalDate.of(2024, 2, 29), end)
    }

    @Test
    fun `anno copre il primo gennaio e l ultimo dicembre`() {
        val b = bounds(
            preset = CalendarExportPreset.YEAR,
            visible = YearMonth.of(2026, 6),
        )
        val start = java.time.Instant.ofEpochMilli(b.fromMs).atZone(zone).toLocalDate()
        val end = java.time.Instant.ofEpochMilli(b.toMs).atZone(zone).toLocalDate()
        assertEquals(LocalDate.of(2026, 1, 1), start)
        assertEquals(LocalDate.of(2026, 12, 31), end)
        assertFalse(b.exceedsFiveYears)
    }

    @Test
    fun `intervallo invertito non e valido e non tocca il database`() {
        val b = bounds(
            preset = CalendarExportPreset.CUSTOM,
            customStart = YearMonth.of(2026, 5),
            customEnd = YearMonth.of(2026, 1),
        )
        assertFalse(b.isValid)
        assertEquals(0L, b.fromMs)
        assertEquals(-1L, b.toMs)
    }

    @Test
    fun `intervallo personalizzato valido include il mese finale`() {
        val b = bounds(
            preset = CalendarExportPreset.CUSTOM,
            customStart = YearMonth.of(2026, 10),
            customEnd = YearMonth.of(2026, 12),
        )
        val end = java.time.Instant.ofEpochMilli(b.toMs).atZone(zone).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 31), end)
        assertTrue(b.isValid)
    }

    @Test
    fun `oltre cinque anni richiede conferma`() {
        val b = bounds(
            preset = CalendarExportPreset.CUSTOM,
            customStart = YearMonth.of(2020, 1),
            customEnd = YearMonth.of(2026, 12),
        )
        assertTrue(b.exceedsFiveYears)
    }

    @Test
    fun `cinque anni esatti non richiedono conferma`() {
        val b = bounds(
            preset = CalendarExportPreset.CUSTOM,
            customStart = YearMonth.of(2021, 1),
            customEnd = YearMonth.of(2025, 12),
        )
        assertFalse(b.exceedsFiveYears)
    }

    @Test
    fun `cambio ora legale non sposta la mezzanotte`() {
        val b = bounds(
            preset = CalendarExportPreset.DAY,
            selected = LocalDate.of(2026, 3, 29),
        )
        val start = java.time.Instant.ofEpochMilli(b.fromMs).atZone(zone)
        val end = java.time.Instant.ofEpochMilli(b.toMs).atZone(zone)
        assertEquals(LocalTime.MIDNIGHT, start.toLocalTime())
        assertEquals(LocalDate.of(2026, 3, 29), end.toLocalDate())
        assertEquals(LocalTime.of(23, 59, 59, 999_000_000), end.toLocalTime())
    }
}
