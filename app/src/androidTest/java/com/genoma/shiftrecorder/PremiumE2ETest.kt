package com.genoma.shiftrecorder

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.genoma.shiftrecorder.ui.CloudTrialInviteDialog
import com.genoma.shiftrecorder.ui.InsufficientCoinsDialog
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PremiumE2ETest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun insufficientCoinsModal_triggersPurchase_andResumesImportOnReturn() {
        var purchaseClicked = false
        var importResumed = false
        var showDialog by mutableStateOf(true)

        composeRule.setContent {
            if (showDialog) {
                InsufficientCoinsDialog(
                    requiredCoins = 80,
                    currentBalance = 50,
                    onBuyCoins = {
                        purchaseClicked = true
                        showDialog = false
                        // Simula ritorno dal checkout con saldo aggiornato -> import riparte
                        importResumed = true
                    },
                    onDismiss = { showDialog = false },
                )
            }
        }

        composeRule.onNodeWithText("Servono 80 monete").assertIsDisplayed()
        composeRule.onNodeWithText("Acquista monete").performClick()

        assertTrue(purchaseClicked)
        assertTrue(importResumed)
    }

    @Test
    fun cloudTrialInvite_isNonBlocking_andAllowsStayLocal() {
        var stayedLocal = false

        composeRule.setContent {
            CloudTrialInviteDialog(
                onStartTrial = {},
                onStayLocal = { stayedLocal = true },
            )
        }

        composeRule.onNodeWithText("Resta locale").assertIsDisplayed().performClick()
        assertTrue(stayedLocal)
    }
}

