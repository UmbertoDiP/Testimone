package com.genoma.shiftrecorder.summary

import com.genoma.shiftrecorder.data.backup.HttpRequest
import com.genoma.shiftrecorder.data.backup.HttpResponse
import com.genoma.shiftrecorder.data.backup.HttpTransport
import com.genoma.shiftrecorder.data.backup.MiniJsonParser
import com.genoma.shiftrecorder.data.vault.TranscriptSummarySource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La richiesta al modello di testo e il ripiego: qui si verifica che esca solo testo, che la
 * chiave mancante non produca nessuna chiamata e che un errore di rete non lasci la card vuota.
 */
class SummaryEngineTest {

    private val transcript = "Devo chiamare il cantiere entro lunedi alle 9 e confermare il preventivo."

    private class FakeTransport(
        private val code: Int = 200,
        private val body: String = "",
        private val error: Throwable? = null,
    ) : HttpTransport {
        var lastRequest: HttpRequest? = null
        var calls = 0

        override fun execute(request: HttpRequest): HttpResponse {
            calls++
            lastRequest = request
            error?.let { throw it }
            return HttpResponse(code, body.toByteArray(Charsets.UTF_8))
        }
    }

    private fun answer(content: String): String =
        "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"$content\"}}]}"

    @Test
    fun senzaChiaveUsaIlRiassuntoLocaleSenzaChiamareLaRete() {
        val transport = FakeTransport()
        val outcome = SummaryEngine.attempt(transcript, apiKey = "", transport = transport)
        assertTrue(outcome is SummaryEngine.Outcome.Ready)
        val ready = outcome as SummaryEngine.Outcome.Ready
        assertEquals(TranscriptSummarySource.LOCAL, ready.source)
        assertEquals(0, transport.calls)
        assertTrue(ready.bullets.any { it.contains("cantiere") })
    }

    @Test
    fun conLaChiaveUsaLaRispostaDelModello() {
        val transport = FakeTransport(body = answer("- chiamare il cantiere entro lunedi\\n- confermare il preventivo"))
        val outcome = SummaryEngine.attempt(transcript, apiKey = "chiave-di-prova", transport = transport)
        val ready = outcome as SummaryEngine.Outcome.Ready
        assertEquals(TranscriptSummarySource.DEEPSEEK, ready.source)
        assertEquals(
            listOf("chiamare il cantiere entro lunedi", "confermare il preventivo"),
            ready.bullets,
        )
        assertEquals(1, transport.calls)
    }

    @Test
    fun laRichiestaVaAlModelloDiTestoConISuoiLimiti() {
        val transport = FakeTransport(body = answer("- un fatto"))
        SummaryEngine.attempt(transcript, apiKey = "chiave-di-prova", transport = transport)
        val request = requireNotNull(transport.lastRequest)
        assertEquals("POST", request.method)
        assertEquals("https://api.deepseek.com/chat/completions", request.url)
        assertEquals("Bearer chiave-di-prova", request.headers["Authorization"])
        val body = request.body?.toString(Charsets.UTF_8).orEmpty()
        assertTrue(body.contains("\"model\":\"${SummaryEngine.MODEL}\""))
        assertTrue(body.contains("\"temperature\":0.2"))
        assertTrue(body.contains("\"max_tokens\":300"))
        assertTrue("il testo trascritto deve essere nella richiesta", body.contains("cantiere"))
    }

    @Test
    fun laRichiestaContieneSoloTesto() {
        val transport = FakeTransport(body = answer("- un fatto"))
        SummaryEngine.attempt(transcript, apiKey = "chiave-di-prova", transport = transport)
        val body = requireNotNull(transport.lastRequest).body?.toString(Charsets.UTF_8).orEmpty()
        // Nessun campo oltre a modello, messaggi, temperatura e token: l'audio non esiste proprio.
        val parsed = MiniJsonParser.parseObject(body)
        assertEquals(
            setOf("model", "messages", "temperature", "max_tokens", "stream"),
            parsed.keys,
        )
        assertFalse(body.contains("audio"))
        assertFalse(body.contains("recordingId"))
        assertFalse(body.contains("filePath"))
    }

    @Test
    fun unaRispostaDiErroreNonInventaIlRiassunto() {
        val transport = FakeTransport(code = 429, body = "{\"error\":{\"message\":\"rate limit\"}}")
        val outcome = SummaryEngine.attempt(transcript, apiKey = "chiave-di-prova", transport = transport)
        assertTrue(outcome is SummaryEngine.Outcome.Failed)
        assertTrue((outcome as SummaryEngine.Outcome.Failed).reason.contains("429"))
    }

    @Test
    fun unaRispostaSenzaPuntiEUnFallimento() {
        val transport = FakeTransport(body = answer("   "))
        val outcome = SummaryEngine.attempt(transcript, apiKey = "chiave-di-prova", transport = transport)
        assertTrue(outcome is SummaryEngine.Outcome.Failed)
    }

    @Test
    fun unaEccezioneDiReteDiventaUnFallimentoNonUnCrash() {
        val transport = FakeTransport(error = java.io.IOException("rete assente"))
        val outcome = SummaryEngine.attempt(transcript, apiKey = "chiave-di-prova", transport = transport)
        assertTrue(outcome is SummaryEngine.Outcome.Failed)
        assertEquals("rete assente", (outcome as SummaryEngine.Outcome.Failed).reason)
    }

    @Test
    fun unTestoVuotoNonChiamaNessuno() {
        val transport = FakeTransport()
        assertEquals(SummaryEngine.Outcome.EmptyText, SummaryEngine.attempt("   ", "chiave-di-prova", transport))
        assertEquals(0, transport.calls)
    }

    @Test
    fun ilRipiegoLocaleCeSempre() {
        val outcome = SummaryEngine.localOutcome(transcript)
        val ready = outcome as SummaryEngine.Outcome.Ready
        assertEquals(TranscriptSummarySource.LOCAL, ready.source)
        assertTrue(ready.bullets.isNotEmpty())
    }
}
