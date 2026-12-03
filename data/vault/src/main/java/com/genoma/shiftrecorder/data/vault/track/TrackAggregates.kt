package com.genoma.shiftrecorder.data.vault.track

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class RecordRow(
    val timestampMs: Long,
    val durationMs: Long
)

data class MessageRow(
    val timestampMs: Long,
    val mediaCount: Int
)

data class DayTotals(
    val day: String,
    val calls: Int,
    val callsSeconds: Int,
    val messages: Int,
    val media: Int,
    val lastEventMs: Long
)

data class TrackSummary(
    val days: List<DayTotals>,
    val totals: DayTotals
)

object TrackAggregates {

    private val DAY_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC)

    fun dayUtc(epochMs: Long): String {
        val safeMs = epochMs.coerceAtLeast(0L)
        return DAY_FORMATTER.format(Instant.ofEpochMilli(safeMs))
    }

    fun totals(
        recordings: List<RecordRow>,
        messages: List<MessageRow>
    ): TrackSummary {
        class MutableAcc {
            var calls: Int = 0
            var callsSeconds: Int = 0
            var messages: Int = 0
            var media: Int = 0
            var lastEventMs: Long = 0L
        }

        val byDay = linkedMapOf<String, MutableAcc>()

        for (rec in recordings) {
            val safeTs = rec.timestampMs.coerceAtLeast(0L)
            val safeDurationSec = (rec.durationMs.coerceAtLeast(0L) / 1000L)
                .coerceAtMost(Int.MAX_VALUE.toLong())
                .toInt()
            val day = dayUtc(safeTs)
            val acc = byDay.getOrPut(day) { MutableAcc() }
            acc.calls += 1
            acc.callsSeconds += safeDurationSec
            if (safeTs > acc.lastEventMs) {
                acc.lastEventMs = safeTs
            }
        }

        for (msg in messages) {
            val safeTs = msg.timestampMs.coerceAtLeast(0L)
            val safeMedia = msg.mediaCount.coerceAtLeast(0)
            val day = dayUtc(safeTs)
            val acc = byDay.getOrPut(day) { MutableAcc() }
            acc.messages += 1
            acc.media += safeMedia
            if (safeTs > acc.lastEventMs) {
                acc.lastEventMs = safeTs
            }
        }

        val sortedDays = byDay.keys.sortedDescending()
        var grandCalls = 0
        var grandCallsSeconds = 0
        var grandMessages = 0
        var grandMedia = 0
        var grandLastEventMs = 0L

        val dayList = sortedDays.map { day ->
            val acc = byDay.getValue(day)
            grandCalls += acc.calls
            grandCallsSeconds += acc.callsSeconds
            grandMessages += acc.messages
            grandMedia += acc.media
            if (acc.lastEventMs > grandLastEventMs) {
                grandLastEventMs = acc.lastEventMs
            }
            DayTotals(
                day = day,
                calls = acc.calls.coerceAtLeast(0),
                callsSeconds = acc.callsSeconds.coerceAtLeast(0),
                messages = acc.messages.coerceAtLeast(0),
                media = acc.media.coerceAtLeast(0),
                lastEventMs = acc.lastEventMs.coerceAtLeast(0L)
            )
        }

        val grandTotals = DayTotals(
            day = "ALL",
            calls = grandCalls.coerceAtLeast(0),
            callsSeconds = grandCallsSeconds.coerceAtLeast(0),
            messages = grandMessages.coerceAtLeast(0),
            media = grandMedia.coerceAtLeast(0),
            lastEventMs = grandLastEventMs.coerceAtLeast(0L)
        )

        return TrackSummary(
            days = dayList,
            totals = grandTotals
        )
    }
}
