package com.genoma.shiftrecorder

import android.Manifest
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Il foglio dei backup deve chiudersi in tre modi: tocco fuori, tasto indietro e (dove c'e')
 * il pulsante di chiusura. Su v0.8.6 i primi due non funzionavano: il tocco fuori non faceva
 * nulla e il BACK chiudeva l'app. Qui la regressione e' bloccata.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class SheetDismissUiTest {

    @get:Rule(order = 0)
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CALL_LOG,
    )

    @get:Rule(order = 1)
    val composeRule = androidx.compose.ui.test.junit4.createAndroidComposeRule<MainActivity>()

    private fun saltaOnboarding() {
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithText("Salta").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodesWithText("Salta")[0].performClick()
            composeRule.waitForIdle()
        }
    }

    private fun apriFoglioBackup() {
        composeRule.onNodeWithTag("calendar_download_zip").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Scarica archivio ZIP").assertIsDisplayed()
    }

    @Test
    fun ilToccoFuoriChiudeIlFoglio() {
        saltaOnboarding()
        apriFoglioBackup()

        // Tocco in alto, sulla zona scura fuori dal foglio.
        composeRule.onNodeWithTag("sheet_scrim").performTouchInput { click(Offset(12f, 40f)) }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("Scarica archivio ZIP").fetchSemanticsNodes().let {
            assert(it.isEmpty()) { "il foglio doveva chiudersi con il tocco fuori" }
        }
        // L'app resta viva e mostra il calendario.
        composeRule.onNodeWithText("Il registro").assertIsDisplayed()
    }

    @Test
    fun ilTastoIndietroChiudeIlFoglioSenzaChiudereLApp() {
        saltaOnboarding()
        apriFoglioBackup()

        Espresso.pressBack()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("Scarica archivio ZIP").fetchSemanticsNodes().let {
            assert(it.isEmpty()) { "il foglio doveva chiudersi con BACK" }
        }
        // Se BACK avesse chiuso l'activity, questa asserzione non troverebbe nulla.
        composeRule.onNodeWithText("Il registro").assertIsDisplayed()
    }
}
