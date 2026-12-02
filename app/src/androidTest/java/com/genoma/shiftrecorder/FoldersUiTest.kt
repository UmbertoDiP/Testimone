package com.genoma.shiftrecorder

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Fascicoli: dal calendario all'archivio, si crea un fascicolo e lo si ritrova in lista.
 * Il caso copre il percorso reale della UI, non la sola schermata.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class FoldersUiTest {

    @get:Rule(order = 0)
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CALL_LOG,
    )

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun saltaOnboarding() {
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithText("Salta").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodesWithText("Salta")[0].performClick()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun creoUnFascicoloELoRitrovoInLista() {
        saltaOnboarding()

        composeRule.onNodeWithTag("open_archive").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("folders_entry").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("folders_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("folders_add").performClick()
        composeRule.waitForIdle()

        // Nome unico per run: il database del telefono puo' gia' contenere fascicoli reali.
        val nome = "Cantiere Nord " + System.currentTimeMillis().toString().takeLast(5)
        composeRule.onNodeWithTag("folder_name_field").performTextInput(nome)
        composeRule.onNodeWithTag("folder_create_confirm").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(nome).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText(nome)[0].assertIsDisplayed()
    }
}
