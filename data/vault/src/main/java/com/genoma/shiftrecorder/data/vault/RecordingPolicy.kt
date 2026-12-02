package com.genoma.shiftrecorder.data.vault

object NumberMatcher {

    /** Solo cifre: il confronto ignora spazi, prefissi "+" e separatori. */
    fun normalize(raw: String?): String = raw?.filter(Char::isDigit).orEmpty()

    /**
     * Confronto per suffisso: "+39 333 123 4567" e "3331234567" sono lo stesso soggetto.
     * Sotto le 8 cifre non si confronta (troppo ambiguo).
     */
    fun matches(first: String?, second: String?): Boolean {
        val a = normalize(first)
        val b = normalize(second)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        val shared = minOf(a.length, b.length)
        if (shared < 8) return false
        return a.takeLast(shared) == b.takeLast(shared)
    }
}

enum class RecordingPolicy {
    SELECTED_ONLY,
    SELECTED_PLUS_UNKNOWN,
    ALL,
    ;

    companion object {
        fun fromKey(key: String?): RecordingPolicy =
            entries.firstOrNull { it.name == key } ?: SELECTED_PLUS_UNKNOWN

        val DEFAULT: RecordingPolicy = SELECTED_PLUS_UNKNOWN
    }
}

/**
 * Decisione unica "registro o no questa chiamata".
 *
 * Le chiamate senza numero sono "sconosciute": con "Solo selezionati" NON passano (altrimenti la
 * scelta dell'utente non sarebbe applicata), con "Selezionati + sconosciuti" e "Tutti" passano.
 */
object RecordingGate {

    fun shouldRecord(
        policy: RecordingPolicy,
        number: String?,
        selectedNumbers: Collection<String>,
        isInAddressBook: Boolean,
    ): Boolean {
        if (policy == RecordingPolicy.ALL) return true
        if (number.isNullOrBlank()) return policy == RecordingPolicy.SELECTED_PLUS_UNKNOWN
        if (selectedNumbers.any { NumberMatcher.matches(it, number) }) return true
        return policy == RecordingPolicy.SELECTED_PLUS_UNKNOWN && !isInAddressBook
    }
}
