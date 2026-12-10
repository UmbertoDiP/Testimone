package com.genoma.shiftrecorder.data.vault

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Chiave di raggruppamento per persona: il numero se c'e', altrimenti il nome.
 * Un contatto senza numero e senza nome finisce nello stesso gruppo "sconosciuti".
 */
data class ContactKey(
    val number: String?,
    val nameKey: String?,
) {
    val isUnknown: Boolean get() = number == null && nameKey == null
}

/** Tutte le registrazioni di una persona, ordinate dalla piu' recente. */
data class ContactGroup(
    val key: ContactKey,
    val displayName: String?,
    val number: String?,
    val recordings: List<RecordingEntity>,
) {
    val count: Int get() = recordings.size
    val totalDurationMs: Long get() = recordings.sumOf { it.durationMs }
    val lastAtEpochMs: Long get() = recordings.maxOfOrNull { it.startedAtEpochMs } ?: 0L
}

/** Un giorno del calendario con i suoi contatti. */
data class DayGroup(
    val epochDay: Long,
    val date: LocalDate,
    val recordings: List<RecordingEntity>,
    val contacts: List<ContactGroup>,
) {
    val count: Int get() = recordings.size
    val totalDurationMs: Long get() = recordings.sumOf { it.durationMs }
    val contactCount: Int get() = contacts.size
}

/**
 * Raggruppamenti puri (zero Android, zero Room) usati dal calendario, dalla giornata
 * e dal dettaglio contatto. Testati su JVM: la logica dei totali non deve dipendere
 * dalla UI per essere verificabile.
 */
object RecordingGrouping {

    fun dayKey(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate().toEpochDay()

    fun dayKeyOf(record: RecordingEntity, zone: ZoneId = ZoneId.systemDefault()): Long =
        dayKey(record.startedAtEpochMs, zone)

    /** Registrazioni di un solo giorno, dalla piu' recente. */
    fun forDay(
        records: List<RecordingEntity>,
        epochDay: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<RecordingEntity> = records
        .filter { dayKeyOf(it, zone) == epochDay }
        .sortedByDescending { it.startedAtEpochMs }

    /** Mappa giorno -> numero di registrazioni, per i pallini del calendario. */
    fun countsByDay(
        records: List<RecordingEntity>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Map<Long, Int> = records.groupingBy { dayKeyOf(it, zone) }.eachCount()

    /** Tutti i giorni con audio, dal piu' recente. */
    fun days(
        records: List<RecordingEntity>,
        zone: ZoneId = ZoneId.systemDefault(),
        unknownLabel: String = "Sconosciuti",
    ): List<DayGroup> = records
        .groupBy { dayKeyOf(it, zone) }
        .map { (epochDay, items) ->
            val ordered = items.sortedByDescending { it.startedAtEpochMs }
            DayGroup(
                epochDay = epochDay,
                date = LocalDate.ofEpochDay(epochDay),
                recordings = ordered,
                contacts = byContact(ordered, unknownLabel),
            )
        }
        .sortedByDescending { it.epochDay }

    /**
     * Raggruppa per persona. Il numero vince sul nome (stessa persona con nomi diversi
     * resta una sola voce); il nome vince solo quando il numero manca.
     */
    fun byContact(
        records: List<RecordingEntity>,
        unknownLabel: String = "Sconosciuti",
    ): List<ContactGroup> = records
        .groupBy { keyOf(it) }
        .map { (key, items) ->
            val ordered = items.sortedByDescending { it.startedAtEpochMs }
            ContactGroup(
                key = key,
                displayName = preferredName(ordered) ?: key.number ?: if (key.isUnknown) unknownLabel else null,
                number = key.number,
                recordings = ordered,
            )
        }
        // Prima i contatti nominati, poi per ultima attivita': l'ordine deve essere stabile.
        .sortedWith(
            compareBy<ContactGroup> { it.key.isUnknown }
                .thenByDescending { it.lastAtEpochMs },
        )

    fun keyOf(record: RecordingEntity): ContactKey {
        val number = normalizeNumber(record.phoneNumber)
        // Con il numero la persona e' identificata dal numero: il nome puo' cambiare
        // tra una registrazione e l'altra (rubrica modificata) senza spezzare lo storico.
        if (number != null) return ContactKey(number = number, nameKey = null)
        // Un'etichetta generica ("WhatsApp", "Chiamata") non identifica nessuno.
        val nameKey = record.contactName?.trim()
            ?.takeIf { it.isNotEmpty() && !ContactLabels.isGeneric(it) }
            ?.lowercase(Locale.ROOT)
        return ContactKey(number = null, nameKey = nameKey)
    }

    /** Il nome piu' frequente (tie-break: il piu' recente), non l'ultimo scritto a caso. */
    private fun preferredName(ordered: List<RecordingEntity>): String? {
        val names = ordered.mapNotNull { it.contactName?.trim()?.takeIf(String::isNotBlank) }
            .filter { !ContactLabels.isGeneric(it) }
        if (names.isEmpty()) return null
        val counts = names.groupingBy { it }.eachCount()
        return names
            .sortedWith(
                compareByDescending<String> { counts[it] ?: 0 }
                    // a pari frequenza vince il nome piu' completo ("Mario Rossi" su "Mario R.")
                    .thenByDescending { it.length }
                    .thenBy { names.indexOf(it) },
            )
            .first()
    }

    /**
     * Solo cifre, con il prefisso internazionale riportato a "+" quando c'e'.
     * "+39 333 123 45 67" e "3331234567" sono la stessa persona solo se il prefisso
     * e' presente in entrambi: qui NON si inventa un prefisso mancante.
     */
    fun normalizeNumber(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val digits = trimmed.filter(Char::isDigit)
        if (digits.isEmpty()) return null
        return if (trimmed.startsWith("+")) "+$digits" else digits
    }

    fun totalDuration(records: List<RecordingEntity>): Long = records.sumOf { it.durationMs }

    fun selectByIds(records: List<RecordingEntity>, ids: Set<Long>): List<RecordingEntity> =
        records.filter { it.id in ids }

    fun search(records: List<RecordingEntity>, query: String): List<RecordingEntity> {
        val q = query.trim()
        if (q.isEmpty()) return records
        val lower = q.lowercase(Locale.ROOT)
        val digits = q.filter(Char::isDigit)
        return records.filter { record ->
            record.contactName?.lowercase(Locale.ROOT)?.contains(lower) == true ||
                (digits.isNotEmpty() && record.phoneNumber?.filter(Char::isDigit)?.contains(digits) == true)
        }
    }
}

/**
 * Nomi degli archivi: leggibili, senza caratteri vietati su Windows/macOS,
 * e sempre distinguibili per target (giorno, contatto, selezione).
 */
object ArchiveNaming {

    private val forbidden = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")
    private val spaces = Regex("\\s+")
    private val dayFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

    fun sanitize(raw: String, fallback: String = "testimone"): String {
        val cleaned = raw
            .replace(forbidden, "-")
            .replace(spaces, "-")
            .trim('-', '.', ' ')
            .take(60)
        return cleaned.ifBlank { fallback }
    }

    fun dayLabel(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dayFormat)

    fun forDay(epochDay: Long): String = "testimone-giorno-${dayLabel(epochDay)}"

    fun forContact(displayName: String?): String =
        "testimone-contatto-${sanitize(displayName ?: "sconosciuti")}"

    fun forSelection(count: Int, stamp: String): String =
        "testimone-selezione-$count-${sanitize(stamp)}"

    fun forMonth(year: Int, month: Int): String =
        "testimone-mese-%04d-%02d".format(Locale.US, year, month)
}
