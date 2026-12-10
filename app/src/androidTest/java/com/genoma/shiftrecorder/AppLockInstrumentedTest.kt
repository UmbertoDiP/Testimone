package com.genoma.shiftrecorder

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.genoma.shiftrecorder.service.shift.ShiftRuntime
import com.genoma.shiftrecorder.ui.ShiftRoot
import com.genoma.shiftrecorder.ui.ShiftViewModel
import com.genoma.shiftrecorder.ui.theme.ShiftRecorderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppLockInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var viewModel: ShiftViewModel

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // Il lock dell'app esiste solo con il PIN acceso: qui lo accendiamo di proposito.
        ShiftRuntime.pinGate.setRequired(true)
        ShiftRuntime.pinGate.configure("1234")
        ShiftRuntime.pinGate.lock()
        ShiftRuntime.coordinator.refresh()
        viewModel = ShiftViewModel(app)
        viewModel.lockAppNow()
    }

    @Test
    fun lockedAtLaunch_hidesVaultContent_untilPinAuthenticated() {
        composeRule.setContent {
            ShiftRecorderTheme {
                ShiftRoot(viewModel = viewModel)
            }
        }

        // Prima dell'autenticazione: schermata di blocco visibile, 0 nodi di contenuto del vault
        composeRule.onNodeWithTag("app_lock_screen").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("shift_list").fetchSemanticsNodes().size)

        // Inserimento PIN esistente del turno e sblocco
        composeRule.onNodeWithTag("app_lock_pin_input").performTextInput("1234")
        composeRule.onNodeWithTag("app_lock_pin_submit").performClick()
        composeRule.waitForIdle()

        // Dopo l'autenticazione: schermata di blocco rimossa e contenuto accessibile
        assertEquals(0, composeRule.onAllNodesWithTag("app_lock_screen").fetchSemanticsNodes().size)
        assertTrue(!viewModel.appLockState.value.isLocked)
    }

    @Test
    fun backgroundTimeoutAndStateRetention_keepLockActive() {
        composeRule.setContent {
            ShiftRecorderTheme {
                ShiftRoot(viewModel = viewModel)
            }
        }

        // Sblocca inizialmente
        viewModel.unlockAppWithPin("1234")
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("app_lock_screen").fetchSemanticsNodes().size)

        // Simula background per 6 minuti (> 5 minuti default) e ritorno in foreground
        viewModel.onAppBackground(nowElapsedMs = 1_000L)
        viewModel.onAppForeground(nowElapsedMs = 1_000L + 6L * 60L * 1000L)
        composeRule.waitForIdle()

        // Il lock si attiva e il contenuto non e' montato nel DOM
        composeRule.onNodeWithTag("app_lock_screen").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("shift_list").fetchSemanticsNodes().size)
        assertTrue(viewModel.appLockState.value.isLocked)
    }

    @After
    fun ripristinaLoStatoCondiviso() {
        // Il PIN acceso in questa classe non deve arrivare alle successive.
        TestIsolation.reset(ApplicationProvider.getApplicationContext())
    }

}
