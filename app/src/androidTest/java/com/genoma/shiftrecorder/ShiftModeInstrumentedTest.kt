package com.genoma.shiftrecorder

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.genoma.shiftrecorder.service.shift.ShiftMode
import com.genoma.shiftrecorder.service.shift.ShiftRuntime
import com.genoma.shiftrecorder.service.shift.ShiftSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Le due modalita' sul dispositivo reale: scelta visibile e persistente, servizio in primo piano
 * che parte da solo in "sempre attivo", PIN spento che non blocca il turno.
 * Il vault e le registrazioni dell'owner non vengono mai toccati.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class ShiftModeInstrumentedTest {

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

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun siParteDaFermo() {
        TestIsolation.reset(context)
        ShiftRuntime.coordinator.refresh()
    }

    @Test
    fun laModalitaSiSalvaESiRilegge() {
        val settings = ShiftSettings(context)
        assertEquals("il default e' a turno", ShiftMode.SHIFT, settings.mode())

        settings.setMode(ShiftMode.ALWAYS_ON)
        // Una istanza nuova legge lo stesso archivio: la scelta e' persistente, non in memoria.
        assertEquals(ShiftMode.ALWAYS_ON, ShiftSettings(context).mode())

        settings.setAlwaysOnPaused(true)
        assertTrue(ShiftSettings(context).alwaysOnPaused())

        settings.setMode(ShiftMode.SHIFT)
        assertEquals(ShiftMode.SHIFT, ShiftSettings(context).mode())
        assertFalse("la pausa vive solo dentro il sempre attivo", ShiftSettings(context).alwaysOnPaused())
    }

    @Test
    fun laDashboardMostraLaModalitaEIlCambioPersiste() {
        apriDashboard()
        compose.onNodeWithTag("shift_list").performScrollToNode(hasTestTag("mode_shift"))

        compose.onNodeWithTag("mode_shift").assertIsSelected()
        compose.onNodeWithTag("mode_always_on").assertIsNotSelected()

        compose.onNodeWithTag("mode_always_on").performClick()
        compose.waitUntil(15_000) { ShiftRuntime.settings.mode() == ShiftMode.ALWAYS_ON }
        compose.waitUntil(15_000) { ShiftRuntime.coordinator.state.value.alwaysOnActive }

        compose.onNodeWithTag("mode_always_on").assertIsSelected()
        // Lo stato in testa alla dashboard riflette la modalita', non un turno che non esiste.
        // Il testo atteso viene dalle risorse dell'app: nessuna lingua scritta a mano nel test.
        compose.onNodeWithTag("shift_status_label")
            .assertTextEquals(compose.activity.getString(R.string.mode_always_title))
        assertFalse(
            "in sempre attivo non c'e' un turno da avviare a mano",
            ShiftRuntime.coordinator.state.value.shiftRunning,
        )

        compose.onNodeWithTag("mode_shift").performClick()
        compose.waitUntil(15_000) { ShiftRuntime.settings.mode() == ShiftMode.SHIFT }
        compose.waitUntil(15_000) { !ShiftRuntime.coordinator.state.value.alwaysOnActive }
    }

    @Test
    fun ilSempreAttivoAccendeIlServizioInPrimoPiano() {
        apriDashboard()
        compose.onNodeWithTag("shift_list").performScrollToNode(hasTestTag("mode_always_on"))

        compose.onNodeWithTag("mode_always_on").performClick()
        compose.waitUntil(20_000) { notificaDelServizioPresente() }

        assertTrue(
            "il servizio deve restare acceso senza aprire un turno",
            notificaDelServizioPresente(),
        )
        assertFalse(ShiftRuntime.coordinator.state.value.shiftRunning)

        // Pausa: il servizio si spegne ma la modalita' resta scelta (riprendibile).
        compose.onNodeWithTag("shift_list").performScrollToNode(hasTestTag("mode_pause"))
        compose.onNodeWithTag("mode_pause").performClick()
        compose.waitUntil(20_000) { !notificaDelServizioPresente() }
        assertTrue("la pausa non cambia la modalita'", ShiftRuntime.settings.mode() == ShiftMode.ALWAYS_ON)
        assertTrue("la pausa e' ricordata", ShiftSettings(context).alwaysOnPaused())
    }

    @Test
    fun conIlPinSpentoIlTurnoParteSenzaCodici() {
        assertFalse("il PIN e' spento di default", ShiftRuntime.pinGate.isActive())
        assertFalse("il PIN non e' richiesto", ShiftRuntime.pinGate.isRequired())

        apriDashboard()
        compose.onNodeWithTag("shift_list").performScrollToNode(hasTestTag("shift_toggle"))
        compose.onNodeWithTag("shift_toggle").performClick()

        compose.waitUntil(15_000) { ShiftRuntime.coordinator.state.value.shiftRunning }
        assertTrue(ShiftRuntime.coordinator.state.value.shiftRunning)

        compose.onNodeWithTag("shift_list").performScrollToNode(hasTestTag("shift_toggle"))
        compose.onNodeWithTag("shift_toggle").performClick()
        compose.waitUntil(15_000) { !ShiftRuntime.coordinator.state.value.shiftRunning }
    }

    @After
    fun ripristinaLoStatoCondiviso() {
        TestIsolation.reset(context)
        ShiftRuntime.coordinator.refresh()
    }

    // -------------------------------------------------------------- UTILITY

    private fun apriDashboard() {
        // La guida di primo avvio puo' coprire la dashboard: si salta, come farebbe l'utente.
        if (compose.onAllNodesWithText("Salta").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Salta").performClick()
        }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("open_shift").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithTag("open_shift")[0].performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("shift_list").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun notificaDelServizioPresente(): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.activeNotifications.any { it.notification.channelId == "shift-foreground" }
    }
}
