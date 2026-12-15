package com.genoma.shiftrecorder.summary

import com.genoma.shiftrecorder.data.vault.SummaryBullets

/**
 * Il prompt del riassunto, in un posto solo e scritto per essere stretto: il modello deve
 * restituire fatti presenti nel testo, non una relazione. Ogni riga di istruzione qui sotto
 * esiste per impedire un difetto visto davvero: prosa, premesse, ripetizioni, invenzioni.
 */
object SummaryPrompt {

    const val MAX_POINTS = SummaryBullets.MAX

    /** Oltre questa soglia il testo si taglia: il prompt deve restare nei limiti del modello. */
    const val MAX_INPUT_CHARS = 12_000

    const val SYSTEM = "Riassumi trascrizioni di chiamate di lavoro. Rispondi solo in italiano."

    private val RULES = listOf(
        "Massimo $MAX_POINTS punti.",
        "Ogni punto e' una frase secca con un fatto concreto: chi, cosa, quando, numeri, decisioni, cose da fare.",
        "Niente prosa, niente premesse, niente ripetizioni.",
        "Se un'informazione non e' nel testo NON inventarla: meglio un punto in meno che un fatto falso.",
        "Rispondi SOLO con i punti, uno per riga, ognuno prefissato da \"- \".",
    )

    private val OUTPUT = "Formato della risposta:\n- primo punto\n- secondo punto"

    fun build(transcript: String): String =
        buildString {
            appendLine("Istruzioni:")
            RULES.forEach { appendLine("- $it") }
            appendLine()
            appendLine(OUTPUT)
            appendLine()
            appendLine("TESTO DA RIASSUMERE:")
            append(clip(transcript))
        }

    /** Il testo oltre il tetto si taglia su un confine di parola: nessuna frase mozzata a meta'. */
    private fun clip(text: String): String {
        val clean = text.trim()
        if (clean.length <= MAX_INPUT_CHARS) return clean
        val cut = clean.take(MAX_INPUT_CHARS)
        val lastSpace = cut.lastIndexOf(' ')
        return if (lastSpace > 0) cut.take(lastSpace) else cut
    }
}
