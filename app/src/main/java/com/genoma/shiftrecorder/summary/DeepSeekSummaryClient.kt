package com.genoma.shiftrecorder.summary

import com.genoma.shiftrecorder.data.backup.HttpRequest
import com.genoma.shiftrecorder.data.backup.HttpTransport
import com.genoma.shiftrecorder.data.backup.MiniJsonParser
import com.genoma.shiftrecorder.data.backup.UrlConnectionTransport
import com.genoma.shiftrecorder.data.vault.SummaryBullets
import java.util.Locale

/**
 * Chiamata al modello di testo. Esce solo il testo della trascrizione: audio, nomi di file e
 * identificativi della registrazione non lasciano il telefono. Il trasporto e' iniettabile,
 * cosi' i test provano richiesta e risposta senza rete.
 */
class DeepSeekSummaryClient(
    private val apiKey: String,
    private val transport: HttpTransport = UrlConnectionTransport(timeoutMs = 20_000),
) {

    /** Restituisce i pallini; lancia se la risposta non e' utilizzabile. */
    fun summarize(transcript: String): List<String> {
        val request = HttpRequest(
            method = "POST",
            url = SummaryEngine.ENDPOINT,
            headers = mapOf(
                "Authorization" to "Bearer ${apiKey.trim()}",
                "Content-Type" to "application/json; charset=utf-8",
                "Accept" to "application/json",
            ),
            body = requestBody(transcript).toByteArray(Charsets.UTF_8),
        )
        val response = transport.execute(request)
        if (response.code !in 200..299) {
            throw IllegalStateException("risposta ${response.code} dal servizio di riassunto")
        }
        val bullets = SummaryBullets.parse(contentOf(response.text()))
        if (bullets.isEmpty()) throw IllegalStateException("riassunto vuoto nella risposta")
        return bullets
    }

    /** Corpo della richiesta: modello di testo, temperatura bassa, tetto ai token di uscita. */
    fun requestBody(transcript: String): String =
        "{" +
            "\"model\":\"${SummaryEngine.MODEL}\"," +
            "\"messages\":[" +
            "{\"role\":\"system\",\"content\":\"${escape(SummaryPrompt.SYSTEM)}\"}," +
            "{\"role\":\"user\",\"content\":\"${escape(SummaryPrompt.build(transcript))}\"}" +
            "]," +
            "\"temperature\":${formatTemperature(SummaryEngine.TEMPERATURE)}," +
            "\"max_tokens\":${SummaryEngine.MAX_TOKENS}," +
            "\"stream\":false" +
            "}"

    /** Estrae `choices[0].message.content` dalla risposta: niente parsing a indovinare. */
    private fun contentOf(body: String): String {
        val root = MiniJsonParser.parseObject(body)
        val choices = root["choices"] as? List<*> ?: throw IllegalStateException("risposta senza choices")
        val first = choices.firstOrNull() as? Map<*, *> ?: throw IllegalStateException("risposta senza scelte")
        val message = first["message"] as? Map<*, *> ?: throw IllegalStateException("risposta senza message")
        return message["content"] as? String ?: throw IllegalStateException("risposta senza contenuto")
    }

    private fun formatTemperature(value: Double): String =
        String.format(Locale.US, "%.1f", value)

    private fun escape(value: String): String {
        val out = StringBuilder(value.length + 16)
        value.forEach { char ->
            when (char) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (char < ' ') out.append(String.format(Locale.US, "\\u%04x", char.code)) else out.append(char)
            }
        }
        return out.toString()
    }
}
