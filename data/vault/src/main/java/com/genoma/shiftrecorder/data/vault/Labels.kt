package com.genoma.shiftrecorder.data.vault

/**
 * Etichette libere delle registrazioni ("turno", "riunione", testo personale).
 * Sono un modo per ritrovare e esportare, non una regola di cancellazione:
 * nessuna etichetta fa sparire nulla da sola.
 */
object Labels {

    const val SEPARATOR = "|"

    /** Nome leggibile e stabile: minuscolo, senza separatore, spazi compattati. */
    fun normalize(raw: String): String = raw.trim()
        .lowercase(java.util.Locale.ROOT)
        .replace(SEPARATOR, " ")
        .replace(Regex("\\s+"), " ")
        .take(40)

    /** Forma canonica "|a|b|" (mai ambigua nei LIKE del database). */
    fun canonical(labels: Collection<String>): String {
        val clean = labels.map(::normalize).filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return ""
        return clean.joinToString(separator = SEPARATOR, prefix = SEPARATOR, postfix = SEPARATOR)
    }

    fun parse(canonical: String): List<String> =
        canonical.split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }

    /** Etichette suggerite: si possono aggiungere le proprie, queste restano scorciatoie. */
    val SUGGESTED = listOf("turno", "riunione", "straordinario", "formazione")
}

/** Esito del controllo di integrita': un hash non tornare e' un guasto, non un dettaglio. */
data class IntegrityReport(
    val total: Int,
    val ok: Int,
    val missing: Int,
    val mismatch: Int,
) {
    val healthy: Boolean get() = total > 0 && missing == 0 && mismatch == 0
}
