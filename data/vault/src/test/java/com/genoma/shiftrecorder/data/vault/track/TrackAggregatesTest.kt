package com.genoma.shiftrecorder.data.vault.track

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackAggregatesTest {

    @Test
    fun emptyInputsProduceZeroGrandTotalsAndEmptyDays() {
        val result = TrackAggregates.totals(emptyList(), emptyList())
        assertTrue(result.days.isEmpty())
        assertEquals(0, result.totals.calls)
        assertEquals(0, result.totals.callsSeconds)
        assertEquals(0, result.totals.messages)
        assertEquals(0, result.totals.media)
        assertEquals(0L, result.totals.lastEventMs)
    }

    @Test
    fun sameUtcDayAggregatesCallsMessagesAndMedia() {
        // 2026-04-10T10:00:00Z and 2026-04-10T22:30:00Z
        val t1 = 1775815200000L
        val t2 = 1775860200000L

        val result = TrackAggregates.totals(
            recordings = listOf(
                RecordRow(timestampMs = t1, durationMs = 65_000L),
                RecordRow(timestampMs = t2, durationMs = 120_000L)
            ),
            messages = listOf(
                MessageRow(timestampMs = t1 + 5000L, mediaCount = 2),
                MessageRow(timestampMs = t2 + 9000L, mediaCount = 1)
            )
        )

        assertEquals(1, result.days.size)
        val day = result.days.first()
        assertEquals("2026-04-10", day.day)
        assertEquals(2, day.calls)
        assertEquals(185, day.callsSeconds)
        assertEquals(2, day.messages)
        assertEquals(3, day.media)
        assertEquals(t2 + 9000L, day.lastEventMs)
        assertEquals(day.calls, result.totals.calls)
        assertEquals(day.callsSeconds, result.totals.callsSeconds)
        assertEquals(day.messages, result.totals.messages)
        assertEquals(day.media, result.totals.media)
    }

    @Test
    fun multipleDaysAreSortedDescendingAndSummedInTotals() {
        val day1 = 1775815200000L // 2026-04-10
        val day2 = 1775901600000L // 2026-04-11

        val result = TrackAggregates.totals(
            recordings = listOf(RecordRow(timestampMs = day1, durationMs = 30_000L)),
            messages = listOf(MessageRow(timestampMs = day2, mediaCount = 4))
        )

        assertEquals(2, result.days.size)
        assertEquals("2026-04-11", result.days[0].day)
        assertEquals("2026-04-10", result.days[1].day)
        assertEquals(1, result.totals.calls)
        assertEquals(30, result.totals.callsSeconds)
        assertEquals(1, result.totals.messages)
        assertEquals(4, result.totals.media)
        assertEquals(day2, result.totals.lastEventMs)
    }

    @Test
    fun negativeValuesAreClampedToZero() {
        val result = TrackAggregates.totals(
            recordings = listOf(RecordRow(timestampMs = -500L, durationMs = -10_000L)),
            messages = listOf(MessageRow(timestampMs = -100L, mediaCount = -3))
        )

        assertEquals(1, result.days.size)
        val day = result.days.first()
        assertEquals("1970-01-01", day.day)
        assertEquals(1, day.calls)
        assertEquals(0, day.callsSeconds)
        assertEquals(1, day.messages)
        assertEquals(0, day.media)
        assertEquals(0L, day.lastEventMs)
    }
}
