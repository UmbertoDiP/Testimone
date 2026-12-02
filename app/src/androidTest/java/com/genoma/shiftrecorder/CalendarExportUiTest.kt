package com.genoma.shiftrecorder

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Lo scarico per periodo: dal calendario si apre il foglio, si scelgono i preset e,
 * con "Personalizzato", compaiono Dal/Al. Protegge il percorso che l'utente usa
 * per portare via un mese o un anno di testimonianze.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class CalendarExportUiTest {

    @get:Rule(order = 0)
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CALL_LOG,
    )

    @get:Rule(order = 1)
    val composeRule = androidx.compose.ui.test.junit4.createAndroidComposeRule<MainActivity>()

    @Test
    fun ilFoglioDiScaricoOffreIPeriodiEIlPersonalizzato() {
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithText("Salta").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodesWithText("Salta")[0].performClick()
            composeRule.waitForIdle()
        }
        composeRule.waitUntil(15_000) {
            runCatching { composeRule.onNodeWithTag("calendar_home").assertIsDisplayed() }.isSuccess
        }

        composeRule.onNodeWithTag("calendar_download_zip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Scarica archivio ZIP").assertIsDisplayed()

        // Il preset predefinito e' il mese: il riepilogo deve esserci.
        composeRule.onNodeWithText("Giorno").assertIsDisplayed()
        composeRule.onNodeWithText("Settimana").assertIsDisplayed()
        composeRule.onNodeWithText("Mese").assertIsDisplayed()
        composeRule.onNodeWithText("Anno").assertIsDisplayed()

        composeRule.onNodeWithText("Personalizzato").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Dal").assertIsDisplayed()
        composeRule.onNodeWithText("Al").assertIsDisplayed()
    }
}
