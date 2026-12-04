package com.genoma.shiftrecorder.data.vault.groups

/**
 * Mappa dichiarativa delle euristiche locali per la classificazione dei gruppi.
 *
 * Tutto gira esclusivamente sul dispositivo: nessun contatto, numero o messaggio
 * viene mai inviato a terze parti o al server in chiaro.
 */
object GroupRules {

    const val KIND_WORK = "work"
    const val KIND_FAMILY = "family"
    const val KIND_FRIENDS = "friends"
    const val KIND_CUSTOM = "custom"

    /** Tetto massimo di suggerimenti proposti per singolo giro agli utenti normali. */
    const val MAX_SUGGESTIONS_PER_ROUND = 3

    /** Soglia minima di confidenza per proporre un gruppo. */
    const val MIN_CONFIDENCE = 0.45f

    /** Lunghezza massima del nome di un gruppo rinominabile dall'utente. */
    const val MAX_NAME_LENGTH = 48

    data class KindSpec(
        val kind: String,
        val baseLabel: String,
        val keywords: Set<String>,
        val contactNoteKeywords: Set<String>,
    )

    val SPECS: List<KindSpec> = listOf(
        KindSpec(
            kind = KIND_WORK,
            baseLabel = "Lavoro",
            keywords = setOf(
                "lavoro", "ufficio", "turno", "turni", "team", "azienda", "cantiere",
                "clienti", "cliente", "progetto", "colleghi", "capo", "responsabile",
                "amministrazione", "hr", "reparto", "magazzino", "consegne", "spedizioni",
                "studio", "ditta", "srl", "spa", "commerciale", "fatture", "preventivi",
                "work", "office", "shift", "staff", "manager",
            ),
            contactNoteKeywords = setOf(
                "collega", "capo", "azienda", "ufficio", "lavoro", "cliente", "fornitore",
                "ditta", "studio", "avvocato", "commercialista", "dottore",
            ),
        ),
        KindSpec(
            kind = KIND_FAMILY,
            baseLabel = "Famiglia",
            keywords = setOf(
                "famiglia", "casa", "mamma", "papa", "papà", "babbo", "madre", "padre",
                "fratello", "sorella", "moglie", "marito", "figlio", "figlia", "nonna",
                "nonno", "zio", "zia", "cugino", "cugina", "suocera", "suocero",
                "parenti", "genitori", "amore", "tesoro", "family", "home",
            ),
            contactNoteKeywords = setOf(
                "mamma", "papa", "papà", "famiglia", "moglie", "marito", "fratello",
                "sorella", "figlio", "figlia", "nonno", "nonna", "zio", "zia",
            ),
        ),
        KindSpec(
            kind = KIND_FRIENDS,
            baseLabel = "Amici",
            keywords = setOf(
                "amici", "calcetto", "padel", "cena", "birra", "aperitivo", "vacanza",
                "vacanze", "mare", "montagna", "festa", "compleanno", "gruppo", "ragazzi",
                "compagnia", "palestra", "sport", "weekend", "viaggio", "pizza",
                "friends", "party", "squad",
            ),
            contactNoteKeywords = setOf(
                "amico", "amica", "calcetto", "palestra", "compagno", "compagna",
            ),
        ),
    )

    val SPEC_BY_KIND: Map<String, KindSpec> = SPECS.associateBy { it.kind }

    fun baseLabelFor(kind: String): String =
        SPEC_BY_KIND[kind]?.baseLabel ?: "Gruppo"
}
