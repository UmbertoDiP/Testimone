package com.genoma.shiftrecorder.service.shift

import com.genoma.shiftrecorder.data.vault.RecordingGate
import com.genoma.shiftrecorder.data.vault.RecordingPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Presidio R-888: una chiamata in ENTRATA si registra anche con il turno FERMO
 * ("Sessione libera"/in attesa). Il difetto misurato il 2026-12-03 (21:07) era che la
 * decisione di cattura pretendeva `shiftRunning`: con il turno non avviato la chiamata
 * non entrava mai. Questi test falliscono se qualcuno rimette il turno nella decisione.
 *
 * La decisione e' pura (nessuna dipendenza Android): gira in `:service:shift:testDebugUnitTest`.
 */
class CallCapturePolicyTest {

    @Test
    fun chiamataInEntrataRegistrataConTurnoFermo() {
        // Motore libero + PIN configurato + nessuna sessione: la chiamata si innesta.
        // Non c'e' alcun ingresso "turno": il monitoraggio totale non dipende dall'avvio del turno.
        assertTrue(
            CallCapturePolicy.canStart(
                engineIdle = true,
                pinConfigured = true,
                hasActiveSession = false,
            ),
        )
    }

    @Test
    fun pinConfiguratoRegistraAncheSeLaSessioneDiSbloccoEScaduta() {
        // Difetto misurato il 2026-12-05 20:13: la finestra di sblocco scade dopo 30 minuti e
        // l'app scartava la chiamata ("pin=false"). La cattura in entrata non deve piu' dipendere
        // dallo sblocco recente: il PIN configurato e' il telefono armato dal proprietario.
        assertTrue(
            CallCapturePolicy.canStart(
                engineIdle = true,
                pinConfigured = true,
                hasActiveSession = false,
            ),
        )
    }

    @Test
    fun pinNonConfiguratoNonRegistra() {
        // Senza PIN configurato il telefono non e' armato: il microfono non si apre.
        assertFalse(
            CallCapturePolicy.canStart(
                engineIdle = true,
                pinConfigured = false,
                hasActiveSession = false,
            ),
        )
    }

    @Test
    fun sessioneAttivaNonInnesta() {
        // Una cattura gia' in corso non si sovrappone a una nuova chiamata.
        assertFalse(
            CallCapturePolicy.canStart(
                engineIdle = true,
                pinConfigured = true,
                hasActiveSession = true,
            ),
        )
        // Sessione libera/avvio in corso (motore non IDLE): non si innesta sul microfono.
        assertFalse(
            CallCapturePolicy.canStart(
                engineIdle = false,
                pinConfigured = true,
                hasActiveSession = false,
            ),
        )
    }

    @Test
    fun policyEsclusaNonRegistra() {
        // Il secondo cancello (RecordingGate) blocca il numero fuori elenco con "Solo selezionati":
        // anche con motore libero e PIN aperto, la decisione combinata resta "non registrare".
        val engineOpen = CallCapturePolicy.canStart(
            engineIdle = true,
            pinConfigured = true,
            hasActiveSession = false,
        )
        val policyOk = RecordingGate.shouldRecord(
            policy = RecordingPolicy.SELECTED_ONLY,
            number = "3331234567",
            selectedNumbers = listOf("3399999999"),
            isInAddressBook = true,
        )
        assertFalse(
            "numero fuori elenco con 'Solo selezionati' non deve essere registrato",
            engineOpen && policyOk,
        )
    }

    @Test
    fun ilGateDellaChiamataNonUsaIlTurnoPerLaDecisione() {
        // Guardia anti-regressione sul sorgente: se qualcuno rimette `shiftRunning` dentro
        // canAutoRecord, questo test diventa rosso. La decisione deve passare dalla policy pura.
        val source = coordinatorSource()
        assertTrue(
            "sorgente del coordinatore non trovato: ${source.absolutePath}",
            source.exists(),
        )
        val text = source.readText()
        val start = text.indexOf("private fun canAutoRecord")
        assertTrue("canAutoRecord non trovato nel coordinatore", start >= 0)
        val next = text.indexOf("    private ", start + 10)
        val body = if (next > start) text.substring(start, next) else text.substring(start)

        assertFalse(
            "il gate della chiamata non deve piu' dipendere dal turno avviato (R-888):\n$body",
            body.contains("shiftRunning"),
        )
        assertTrue(
            "il gate della chiamata deve passare dalla policy pura CallCapturePolicy:\n$body",
            body.contains("CallCapturePolicy.canStart"),
        )
    }

    /** Il modulo `service` viene testato con working dir = radice del modulo; si accettano le varianti. */
    private fun coordinatorSource(): File {
        val relative = "src/main/java/com/genoma/shiftrecorder/service/shift/RecordingCoordinator.kt"
        val candidates = listOf(
            File(relative),
            File("service/shift/$relative"),
            File("../service/shift/$relative"),
        )
        return candidates.firstOrNull { it.exists() } ?: File(relative)
    }
}
