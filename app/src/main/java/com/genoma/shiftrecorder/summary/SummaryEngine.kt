package com.genoma.shiftrecorder.summary

import com.genoma.shiftrecorder.data.backup.HttpTransport
import com.genoma.shiftrecorder.data.backup.UrlConnectionTransport
import com.genoma.shiftrecorder.data.vault.SummaryBullets
import com.genoma.shiftrecorder.data.vault.TranscriptSummarySource

/**
 * Unico punto che decide chi scrive il riassunto: il modello di testo se la chiave c'e' e la
 * chiamata riesce, altrimenti la selezione deterministica sul telefono. La fonte viaggia con
 * il risultato, cosi' la UI puo' dire "riassunto AI" o "riassunto locale" senza indovinare.
 */
object SummaryEngine {

    const val ENDPOINT = "https://api.deepseek.com/chat/completions"

    /** Modello di testo: costa la meta' di quello di ragionamento e qui serve solo scrivere. */
    const val MODEL = "deepseek-chat"
    const val TEMPERATURE = 0.2
    const val MAX_TOKENS = 300

    sealed interface Outcome {
        /** Riassunto pronto: [source] dice chi l'ha scritto. */
        data class Ready(val bullets: List<String>, val source: String) : Outcome

        /** Nessun testo da riassumere: non e' un errore, e' una trascrizione vuota. */
        data object EmptyText : Outcome

        /** La chiave c'e' ma il servizio non ha risposto: vale la pena ritentare. */
        data class Failed(val reason: String) : Outcome
    }

    /** Riassunto locale: nessuna rete, nessuna chiave, nessuna attesa. */
    fun local(text: String): List<String> = ExtractiveSummarizer.summarize(text)

    fun attempt(
        text: String,
        apiKey: String,
        transport: HttpTransport = UrlConnectionTransport(timeoutMs = 20_000),
    ): Outcome {
        val clean = text.trim()
        if (clean.isEmpty()) return Outcome.EmptyText
        if (apiKey.isBlank()) {
            val bullets = local(clean)
            return if (bullets.isEmpty()) Outcome.EmptyText else Outcome.Ready(bullets, TranscriptSummarySource.LOCAL)
        }
        return try {
            val bullets = DeepSeekSummaryClient(apiKey, transport).summarize(clean)
            Outcome.Ready(SummaryBullets.parse(SummaryBullets.render(bullets)), TranscriptSummarySource.DEEPSEEK)
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (t: Throwable) {
            // Rete assente, throttling, risposta rotta: si dice cosa e' successo, decide il worker.
            Outcome.Failed(t.message.orEmpty().ifBlank { t::class.java.simpleName })
        }
    }

    /** Ripiego per l'ultimo tentativo: il riassunto locale c'e' sempre. */
    fun localOutcome(text: String): Outcome {
        val bullets = local(text)
        return if (bullets.isEmpty()) Outcome.EmptyText else Outcome.Ready(bullets, TranscriptSummarySource.LOCAL)
    }
}
