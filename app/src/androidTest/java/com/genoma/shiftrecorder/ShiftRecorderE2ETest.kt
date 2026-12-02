package com.genoma.shiftrecorder

import android.Manifest
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.genoma.shiftrecorder.data.vault.ForensicHasher
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.RecordingPolicy
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.service.shift.ShiftRuntime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile

/**
 * E2E reale sul dispositivo fisico: PIN -> turno -> registrazione ambientale ->
 * riga nel vault con hash -> export ZIP. Nessun mock: usa i servizi veri.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class ShiftRecorderE2ETest {

    companion object {
        private const val TEST_PIN = "1234"
    }

    @get:Rule(order = 0)
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.POST_NOTIFICATIONS,
    )

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun pinTurnoRegistrazioneVaultExport() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        enterPinIfNeeded()

        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Avvia turno").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Avvia turno").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Termina turno").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithText("Registrazione ambientale").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Ferma registrazione").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(4_000)
        compose.onNodeWithText("Ferma registrazione").performClick()

        val dao = VaultDatabase.get(context).recordingDao()
        val deadline = System.currentTimeMillis() + 25_000
        var records: List<RecordingEntity> = emptyList()
        while (System.currentTimeMillis() < deadline) {
            records = runBlocking { dao.all() }
            if (records.isNotEmpty()) break
            Thread.sleep(500)
        }

        assertTrue("Il vault deve contenere almeno una registrazione", records.isNotEmpty())

        val record = records.first()
        assertEquals("L'hash deve essere SHA-256 esadecimale", 64, record.sha256.length)
        assertTrue("Il file audio deve esistere", File(record.filePath).exists())
        assertEquals(
            "L'hash salvato deve coincidere con il file consegnato",
            record.sha256,
            ForensicHasher.sha256(File(record.filePath)),
        )
        assertTrue("La durata deve essere positiva", record.durationMs > 0)
        assertTrue("Il motore deve essere valorizzato", record.engine.isNotBlank())

        val zip = runBlocking { ShiftRuntime.export(includeAudio = true) }
        assertTrue("L'export deve produrre un file", zip.exists() && zip.length() > 0)
        ZipFile(zip).use { archive ->
            assertTrue("CSV presente", archive.getEntry("recordings.csv") != null)
            assertTrue("JSON presente", archive.getEntry("recordings.json") != null)
            assertTrue("Manifest presente", archive.getEntry("manifest.json") != null)
        }

        compose.onNodeWithText("Termina turno").performClick()
    }

    @Test
    fun contattiDaRegistrareEPolicy() {
        enterPinIfNeeded()

        // La lista puo' essere piu' lunga dello schermo: si scorre al nodo.
        compose.onNodeWithTag("shift_list").performScrollToNode(hasText("Gestisci"))
        compose.onNodeWithText("Gestisci").performClick()

        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Contatti da registrare").fetchSemanticsNodes().isNotEmpty()
        }

        // Numero manuale
        compose.onNodeWithText("Aggiungi numero").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Numero di telefono").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("3331234567")
        compose.onNodeWithText("Aggiungi").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("3331234567").fetchSemanticsNodes().isNotEmpty()
        }

        // Cambio policy
        compose.onNodeWithText("Solo selezionati").performClick()
        compose.waitUntil(5_000) {
            val state = ShiftRuntime.settings.policy()
            state == RecordingPolicy.SELECTED_ONLY
        }

        // Ritorno alla dashboard: la lista riparte dall'alto, si scorre di nuovo.
        compose.onNodeWithContentDescription("Indietro").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("shift_list").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("shift_list").performScrollToNode(hasText("Gestisci"))

        // Ripristina il default per non influenzare gli altri test
        ShiftRuntime.settings.setPolicy(RecordingPolicy.SELECTED_PLUS_UNKNOWN)
    }

    @Test
    fun bloccoManualeRiportaAllaSchermataDelPin() {
        enterPinIfNeeded()

        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Avvia turno").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Blocca").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Sblocca").fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(
            "un PIN bloccato non deve poter avviare il turno",
            ShiftRuntime.pinGate.isUnlocked(),
        )
        compose.onAllNodes(hasSetTextAction())[0].performTextInput(TEST_PIN)
        compose.onNodeWithText("Sblocca").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Avvia turno").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun ricreazioneDellActivityDuranteLaRegistrazioneNonPerdeLoStato() {
        enterPinIfNeeded()

        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Avvia turno").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Avvia turno").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Termina turno").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Registrazione ambientale").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Ferma registrazione").fetchSemanticsNodes().isNotEmpty()
        }

        // Rotazione / cambio di configurazione: l'activity viene ricreata davvero.
        compose.activityRule.scenario.recreate()

        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Ferma registrazione").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "dopo la ricreazione la cattura deve essere ancora attiva",
            ShiftRuntime.engines.state.value.active,
        )

        compose.onNodeWithText("Ferma registrazione").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Termina turno").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Termina turno").performClick()
    }

    /** La casa e' il calendario: il turno si apre da li' (il PIN vive nel turno). */
    private fun openShiftIfNeeded() {
        compose.waitForIdle()
        // Dopo un'installazione pulita la guida copre il calendario: si salta.
        if (compose.onAllNodesWithText("Salta").fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodesWithText("Salta")[0].performClick()
            compose.waitForIdle()
        }
        val onCalendar = compose.onAllNodesWithTag("calendar_home").fetchSemanticsNodes().isNotEmpty()
        if (onCalendar) {
            compose.onNodeWithTag("open_shift").performClick()
            compose.waitForIdle()
        }
    }

    private fun enterPinIfNeeded() {
        openShiftIfNeeded()
        // Onboarding in tre passi: due "Avanti" portano alla scelta del PIN.
        repeat(2) {
            val next = compose.onAllNodesWithText("Avanti").fetchSemanticsNodes()
            if (next.isNotEmpty()) {
                compose.onAllNodesWithText("Avanti")[0].performClick()
                compose.waitForIdle()
            }
        }
        val setupVisible = compose.onAllNodesWithText("Crea PIN").fetchSemanticsNodes().isNotEmpty()
        val unlockVisible = compose.onAllNodesWithText("Sblocca").fetchSemanticsNodes().isNotEmpty()
        when {
            setupVisible -> {
                val fields = compose.onAllNodes(hasSetTextAction())
                fields[0].performTextInput(TEST_PIN)
                fields[1].performTextInput(TEST_PIN)
                compose.onNodeWithText("Crea PIN").performClick()
            }

            unlockVisible -> {
                compose.onAllNodes(hasSetTextAction())[0].performTextInput(TEST_PIN)
                compose.onNodeWithText("Sblocca").performClick()
            }
        }
    }
}
