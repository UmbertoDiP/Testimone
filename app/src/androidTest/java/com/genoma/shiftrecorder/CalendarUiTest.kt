package com.genoma.shiftrecorder

import android.Manifest
import android.graphics.Bitmap
import android.os.Environment
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import java.io.File
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * La casa dell'app e' il calendario: si apre, e da li' si arriva al turno.
 * Protegge dal ritorno alla vecchia dashboard come schermata iniziale.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class CalendarUiTest {

    @get:Rule(order = 0)
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CALL_LOG,
    )

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun ilCalendarioElaSchermataInizialeEIlTurnoSiApre() {
        composeRule.waitForIdle()
        // Installazione pulita: la guida iniziale si salta per arrivare alla casa.
        if (composeRule.onAllNodesWithText("Salta").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodesWithText("Salta")[0].performClick()
            composeRule.waitForIdle()
        }
        // Il test puo' partire mentre la finestra precedente si chiude: si attende che sia davvero visibile.
        val visible = runCatching {
            composeRule.waitUntil(15_000) {
                runCatching {
                    composeRule.onNodeWithTag("calendar_home").assertIsDisplayed()
                }.isSuccess
            }
        }.isSuccess
        if (!visible) {
            val inst = InstrumentationRegistry.getInstrumentation()
            val shot = inst.uiAutomation.takeScreenshot()
            val out = File(inst.targetContext.getExternalFilesDir(null), "calendar-fail.png")
            out.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            composeRule.onRoot().printToLog("CALFAIL")
            throw AssertionError("calendario non visibile: screenshot in ${out.absolutePath}")
        }

        composeRule.onNodeWithTag("open_shift").performClick()
        composeRule.waitForIdle()

        // Tornati al turno: il calendario non e' piu' in scena.
        composeRule.onNodeWithTag("calendar_home").assertDoesNotExist()
    }
}
