package com.genoma.shiftrecorder.summary

/**
 * Riassunto senza intelligenza artificiale, per quando la chiave del modello manca o la
 * chiamata non riesce: sceglie dal testo le frasi che contengono fatti verificabili
 * (numeri, orari, date, nomi, cose da fare) e le accorcia. Stesso testo, stesso risultato:
 * niente casualita', cosi' il riassunto locale e' ripetibile e verificabile nei test.
 */
object ExtractiveSummarizer {

    const val MAX_BULLETS = 6
    const val MAX_CHARS = 140

    /** Frasi che dicono cosa fare: sono le uniche che un riassunto operativo deve tenere. */
    private val ACTIONS = setOf(
        "devo", "dobbiamo", "dovete", "serve", "servono", "chiamare", "chiama", "richiamare",
        "richiama", "confermare", "confermo", "entro", "scadenza", "pagare", "pagamento",
        "appuntamento", "consegnare", "consegna", "inviare", "invia", "mandare", "mandami",
        "preventivo", "ordine", "fattura", "montaggio", "sopralluogo", "riunione", "contattare",
        "verificare", "decidere", "must", "need", "call", "confirm", "deadline", "by tomorrow",
    )

    /** Giorni e mesi: un "entro lunedi" vale quanto una data scritta. */
    private val CALENDAR = setOf(
        "lunedi", "martedi", "mercoledi", "giovedi", "venerdi", "sabato", "domenica",
        "gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno", "luglio", "agosto",
        "settembre", "ottobre", "novembre", "dicembre", "domani", "dopodomani", "oggi",
        "stasera", "stamattina", "monday", "tuesday", "wednesday", "thursday", "friday",
    )

    private val SENTENCE_END = Regex("(?<=[.!?…])\\s+")
    private val NAME = Regex("^[A-ZÀ-Ý][a-zà-ÿ'’]{2,}$")

    fun summarize(text: String): List<String> {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return emptyList()

        val sentences = splitSentences(clean)
        val scored = sentences.mapIndexed { index, sentence -> index to score(sentence) }
        val candidates = scored.filter { it.second > 0 }
        val chosen = if (candidates.isEmpty()) {
            // Nessun fatto riconoscibile: si tengono le prime frasi, non si inventa nulla.
            sentences.take(MAX_BULLETS)
        } else {
            candidates
                .sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { it.first })
                .take(MAX_BULLETS)
                .map { sentences[it.first] }
        }
        // L'ordine finale e' quello del testo: un riassunto che salta avanti e indietro non si legge.
        return chosen
            .distinct()
            .sortedBy { sentences.indexOf(it) }
            .map(::shorten)
            .filter { it.isNotEmpty() }
    }

    private fun splitSentences(text: String): List<String> {
        val byPunctuation = text.split(SENTENCE_END)
            .flatMap { it.split(Regex("\\s{2,}")) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (byPunctuation.size > 1) return byPunctuation
        // Le trascrizioni automatiche spesso non hanno punteggiatura: si spezza a numero di parole.
        return chunkByWords(text, MAX_CHARS)
    }

    private fun chunkByWords(text: String, maxChars: Int): List<String> {
        val words = text.split(' ')
        val chunks = mutableListOf<String>()
        var current = StringBuilder()
        words.forEach { word ->
            if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= maxChars) {
                current.append(' ').append(word)
            } else {
                chunks += current.toString()
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) chunks += current.toString()
        return chunks
    }

    private fun score(sentence: String): Int {
        val tokens = sentence.lowercase().split(Regex("[^a-zà-ÿ0-9:./']+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return 0
        var score = 0
        val numbers = sentence.count { it.isDigit() }
        if (numbers > 0) score += 3
        // Un orario o una data valgono doppio: sono gli appuntamenti che si dimenticano.
        if (Regex("\\d{1,2}[:.]\\d{2}").containsMatchIn(sentence)) score += 2
        if (Regex("\\d{1,2}[/.-]\\d{1,2}").containsMatchIn(sentence)) score += 2
        if (tokens.any { it in ACTIONS }) score += 2
        if (tokens.any { it in CALENDAR }) score += 1
        // Nomi propri veri: maiuscola in mezzo alla frase, non il primo token (quello e' la maiuscola iniziale).
        if (properNames(sentence).isNotEmpty()) score += 1
        if (sentence.length in 20..220) score += 1
        return score
    }

    private fun properNames(sentence: String): List<String> =
        sentence.split(Regex("[^A-Za-zÀ-ÿ]+"))
            .drop(1)
            .filter { NAME.matches(it) && it.lowercase() !in CALENDAR }

    private fun shorten(sentence: String): String {
        val clean = sentence.trim()
        if (clean.length <= MAX_CHARS) return clean
        val cut = clean.take(MAX_CHARS)
        val lastSpace = cut.lastIndexOf(' ')
        val body = if (lastSpace > MAX_CHARS / 2) cut.take(lastSpace) else cut
        return body.trimEnd().trimEnd(',', ';', ':', '.') + "…"
    }
}
