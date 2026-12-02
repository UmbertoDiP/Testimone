package com.genoma.shiftrecorder

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * La card del cloud e' opzionale: deve esserci sempre nell'archivio, con un'azione
 * raggiungibile, e non deve mai chiedere rete prima del consenso (il consenso vive
 * in un dialogo, quindi qui si verifica solo che la UI lo offra).
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class CloudCardUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun apriArchivio() {
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithText("Salta").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodesWithText("Salta")[0].performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("open_archive").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun laCardDelCloudSiVedeNellArchivioConUnAzione() {
        apriArchivio()

        composeRule.onNodeWithTag("cloud_card").assertIsDisplayed()

        val attiva = composeRule.onAllNodesWithTag("cloud_enable").fetchSemanticsNodes()
        val esegui = composeRule.onAllNodesWithTag("cloud_backup_now").fetchSemanticsNodes()
        if (attiva.isEmpty() && esegui.isEmpty()) {
            throw AssertionError("nessuna azione cloud visibile: ne' attiva ne' esegui adesso")
        }
    }
}
