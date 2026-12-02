package com.genoma.shiftrecorder.ui

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Periodi di scarico offerti nel calendario. */
enum class CalendarExportPreset(val slug: String) {
    DAY("giorno"),
    WEEK("settimana"),
    MONTH("mese"),
    YEAR("anno"),
    CUSTOM("intervallo"),
}

/** Intervallo calcolato dal calendario, con la sua etichetta leggibile. */
data class CalendarRangeBounds(
    val fromMs: Long,
    val toMs: Long,
    val humanLabel: String,
    val isValid: Boolean,
    val exceedsFiveYears: Boolean,
)

/** Riepilogo del contenuto di un intervallo, calcolato prima di creare lo ZIP. */
data class RangeExportPreview(
    val recordingCount: Int,
    val messageCount: Int,
    val mediaCount: Int,
    val estimatedBytes: Long,
) {
    val isEmpty: Boolean get() = recordingCount == 0 && messageCount == 0
}

/**
 * Calcola l'intervallo [fromMs, toMs] di un periodo.
 *
 * Puro e testabile: nessun accesso al database, nessun accesso al contesto. Il giorno finale e'
 * incluso per intero (fino all'ultimo millisecondo prima della mezzanotte successiva).
 */
fun computeCalendarRange(
    preset: CalendarExportPreset,
    selectedDate: LocalDate,
    visibleMonth: YearMonth,
    firstDayOfWeek: DayOfWeek,
    customStart: YearMonth,
    customEnd: YearMonth,
    zone: ZoneId,
    today: LocalDate = LocalDate.now(zone),
    locale: Locale = Locale.getDefault(),
): CalendarRangeBounds {
    val (startDate, endDateInclusive, label) = when (preset) {
        CalendarExportPreset.DAY -> Triple(
            selectedDate,
            selectedDate,
            formatDayLabel(selectedDate, locale),
        )
        CalendarExportPreset.WEEK -> {
            val start = selectedDate.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
            val end = start.plusDays(6)
            Triple(start, end, "${formatDayLabel(start, locale)} - ${formatDayLabel(end, locale)}")
        }
        CalendarExportPreset.MONTH -> {
            val start = visibleMonth.atDay(1)
            val end = visibleMonth.atEndOfMonth()
            Triple(start, end, "${formatMonthLabel(visibleMonth, locale)} (${formatDayLabel(start, locale)} - ${formatDayLabel(end, locale)})")
        }
        CalendarExportPreset.YEAR -> {
            val year = visibleMonth.year
            val start = LocalDate.of(year, 1, 1)
            val end = LocalDate.of(year, 12, 31)
            Triple(start, end, "$year (01/01/$year - 31/12/$year)")
        }
        CalendarExportPreset.CUSTOM -> {
            val start = customStart.atDay(1)
            val end = customEnd.atEndOfMonth()
            Triple(start, end, "${formatMonthLabel(customStart, locale)} - ${formatMonthLabel(customEnd, locale)}")
        }
    }

    if (endDateInclusive.isBefore(startDate)) {
        return CalendarRangeBounds(
            fromMs = 0L,
            toMs = -1L,
            humanLabel = label,
            isValid = false,
            exceedsFiveYears = false,
        )
    }

    val fromMs = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
    val toMs = endDateInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
    val exceedsFiveYears = endDateInclusive.isAfter(startDate.plusYears(5).minusDays(1))
    return CalendarRangeBounds(
        fromMs = fromMs,
        toMs = toMs,
        humanLabel = label,
        isValid = true,
        exceedsFiveYears = exceedsFiveYears,
    )
}

private fun formatMonthLabel(month: YearMonth, locale: Locale): String {
    val name = month.month.getDisplayName(TextStyle.FULL, locale)
        .replaceFirstChar { it.uppercase(locale) }
    return "$name ${month.year}"
}

private fun formatDayLabel(date: LocalDate, locale: Locale): String =
    date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", locale))
