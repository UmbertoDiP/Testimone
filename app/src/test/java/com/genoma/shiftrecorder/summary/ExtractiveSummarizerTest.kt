package com.genoma.shiftrecorder.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Il riassunto locale e' il ripiego che deve funzionare sempre: senza chiave, senza rete,
 * su un testo trascritto male. Questi test fissano cosa sceglie e cosa non deve mai fare.
 */
class ExtractiveSummarizerTest {

    private val riunione = """
        Buongiorno a tutti, allora dicevo che il tempo oggi e bello e la strada era libera.
        Devo chiamare il cantiere entro lunedi alle 9 per confermare il preventivo.
        Il cliente ha detto che il montaggio deve essere fatto entro il 12/05.
        Poi c'erano altre cose di cui abbiamo parlato senza decidere niente di preciso.
        Sara si occupa della fattura da 1250 euro.
        Alla fine ci siamo salutati e abbiamo chiuso la chiamata.
        Nessuno ha chiesto altro e la riunione e finita li.
        Ci siamo ripromessi di parlare ancora con calma.
    """.trimIndent()

    @Test
    fun tieneIFattiConNumeriDateEAzioni() {
        val bullets = ExtractiveSummarizer.summarize(riunione)
        assertTrue("almeno un punto", bullets.isNotEmpty())
        assertTrue(bullets.size <= ExtractiveSummarizer.MAX_BULLETS)
        assertTrue(
            "il preventivo con l'orario deve restare",
            bullets.any { it.contains("cantiere") && it.contains("9") },
        )
        assertTrue("la data di consegna deve restare", bullets.any { it.contains("12/05") })
        assertTrue("la cifra deve restare", bullets.any { it.contains("1250") })
    }

    @Test
    fun preferisceIFattiAlChiacchiericcio() {
        val bullets = ExtractiveSummarizer.summarize(riunione)
        assertEquals(ExtractiveSummarizer.MAX_BULLETS, bullets.size)
        assertEquals("nessun punto doppio", bullets.size, bullets.distinct().size)
        assertTrue(
            "le frasi senza fatti restano fuori quando i fatti bastano",
            bullets.none { it.contains("Ci siamo ripromessi") },
        )
    }

    @Test
    fun ordineDelTestoRispettato() {
        val bullets = ExtractiveSummarizer.summarize(riunione)
        val positions = bullets.map { riunione.indexOf(it.take(20).trimEnd('…')) }
        assertEquals(positions.sorted(), positions)
    }

    @Test
    fun unTestoVuotoNonProducePunti() {
        assertTrue(ExtractiveSummarizer.summarize("").isEmpty())
        assertTrue(ExtractiveSummarizer.summarize("    \n\t ").isEmpty())
    }

    @Test
    fun unTestoLunghissimoRestaNeiLimiti() {
        val lungo = buildString {
            repeat(400) { index ->
                append("devo richiamare il fornitore $index entro venerdi e confermare l'ordine $index. ")
            }
        }
        val bullets = ExtractiveSummarizer.summarize(lungo)
        assertTrue(bullets.isNotEmpty())
        assertTrue(bullets.size <= ExtractiveSummarizer.MAX_BULLETS)
        bullets.forEach { bullet ->
            assertTrue("punto troppo lungo: ${bullet.length}", bullet.length <= ExtractiveSummarizer.MAX_CHARS + 1)
        }
    }

    @Test
    fun unTestoSenzaPunteggiaturaVieneSpezzatoPerParole() {
        val senzaPunti = (1..400).joinToString(" ") { "parola$it" }
        val bullets = ExtractiveSummarizer.summarize(senzaPunti)
        assertTrue(bullets.isNotEmpty())
        assertTrue(bullets.size <= ExtractiveSummarizer.MAX_BULLETS)
        bullets.forEach { assertTrue(it.length <= ExtractiveSummarizer.MAX_CHARS + 1) }
    }

    @Test
    fun ilRisultatoERipetibile() {
        assertEquals(
            ExtractiveSummarizer.summarize(riunione),
            ExtractiveSummarizer.summarize(riunione),
        )
    }

    @Test
    fun senzaFattiRiconoscibiliRestanoLePrimeFrasi() {
        // Frasi senza numeri, date, nomi o cose da fare: nessun punteggio, quindi si tiene
        // l'inizio del testo invece di restituire zero punti.
        val prosa = listOf("Ok va bene", "Ciao a dopo", "Si certo").joinToString(". ")
        val bullets = ExtractiveSummarizer.summarize(prosa)
        assertTrue(bullets.isNotEmpty())
        assertTrue(bullets.first().contains("Ok va bene"))
    }
}
