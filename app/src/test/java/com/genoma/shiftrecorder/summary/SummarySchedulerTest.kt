package com.genoma.shiftrecorder.summary

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Il contratto di accodamento: un nome unico per registrazione, il tag che il resto dell'app
 * cerca, il tetto di due minuti. Se cambiano, la card smette di vedere il lavoro in corso.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SummarySchedulerTest {

    @Test
    fun ilNomeDelLavoroEDedicatoAllaRegistrazione() {
        assertEquals("summary-42", SummaryScheduler.workName(42))
        assertEquals(SummaryScheduler.WORK_PREFIX + "7", SummaryScheduler.workName(7))
    }

    @Test
    fun ilTagELoStessoPerTuttiIRiassunti() {
        assertEquals("summary", SummaryScheduler.TAG)
    }

    @Test
    fun ilTettoDelLavoroEDueMinuti() {
        assertEquals(120_000L, SummaryScheduler.TIMEOUT_MS)
    }

    @Test
    fun unIdNonValidoNonAccodaNiente() {
        // Nessun WorkManager inizializzato in questo test: se la funzione lo toccasse, esploderebbe.
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertFalse(SummaryScheduler.enqueue(context, recordingId = 0))
        assertFalse(SummaryScheduler.enqueue(context, recordingId = -5))
    }
}
