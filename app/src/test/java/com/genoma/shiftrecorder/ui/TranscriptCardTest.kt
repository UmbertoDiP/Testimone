package com.genoma.shiftrecorder.ui

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.genoma.shiftrecorder.data.vault.TranscriptEngineName
import com.genoma.shiftrecorder.data.vault.TranscriptEntity
import com.genoma.shiftrecorder.data.vault.TranscriptReason
import com.genoma.shiftrecorder.data.vault.TranscriptStatus
import com.genoma.shiftrecorder.data.vault.TranscriptSummarySource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La card della trascrizione sul vero motore Compose, senza emulatore: il riassunto deve
 * esserci da subito, il testo integrale solo se l'utente lo apre, e la fonte dichiarata.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "it-rIT")
class TranscriptCardTest {

    @get:Rule
    val compose = createComposeRule()

    private fun entity(
        text: String = "Buongiorno, devo chiamare il cantiere entro lunedi.",
        summary: String? = null,
        source: String? = null,
        status: String = TranscriptStatus.OK,
        reason: String = TranscriptReason.OK,
    ) = TranscriptEntity(
        id = 1,
        recordingId = 42,
        text = text,
        engine = TranscriptEngineName.VOSK,
        modelVersion = "vosk-model-small-it-0.22",
        meanConfidence = 0.82,
        durationMs = 125_000,
        createdAtEpochMs = 1_797_327_000_000,
        status = status,
        reason = reason,
        summary = summary,
        summarySource = source,
        summaryUpdatedAt = if (summary == null) null else 1_797_327_100_000,
    )

    @Test
    fun ilRiassuntoEIlContenutoPrincipale() {
        compose.setContent {
            MaterialTheme {
                TranscriptReadyCard(
                    transcript = entity(
                        summary = "- chiamare il cantiere alle 9\n- confermare il preventivo",
                        source = TranscriptSummarySource.DEEPSEEK,
                    ),
                    title = "Chiamata con il capo",
                )
            }
        }
        compose.onNodeWithTag("transcript_summary")
            .assertIsDisplayed()
            .assertTextContains("chiamare il cantiere alle 9", substring = true)
        compose.onNodeWithTag("transcript_summary")
            .assertTextContains("confermare il preventivo", substring = true)
        compose.onNodeWithTag("transcript_toggle_full").assertIsDisplayed()
        compose.onNodeWithTag("transcript_download").assertIsDisplayed()
    }

    @Test
    fun ilTestoCompletoRestaChiusoFincheNonSiApre() {
        compose.setContent {
            MaterialTheme {
                TranscriptReadyCard(
                    transcript = entity(
                        text = "testo integrale della registrazione",
                        summary = "- un fatto",
                        source = TranscriptSummarySource.LOCAL,
                    ),
                    title = "Chiamata",
                )
            }
        }
        compose.onNodeWithTag("media_transcript_text").assertDoesNotExist()

        compose.onNodeWithTag("transcript_toggle_full").performClick()
        compose.onNodeWithTag("media_transcript_text")
            .assertIsDisplayed()
            .assertTextContains("testo integrale della registrazione", substring = true)

        compose.onNodeWithTag("transcript_toggle_full").performClick()
        compose.onNodeWithTag("media_transcript_text").assertDoesNotExist()
    }

    @Test
    fun laFonteDelRiassuntoEDichiarata() {
        compose.setContent {
            MaterialTheme {
                TranscriptReadyCard(
                    transcript = entity(
                        summary = "- un fatto",
                        source = TranscriptSummarySource.DEEPSEEK,
                    ),
                    title = "Chiamata",
                )
            }
        }
        compose.onNodeWithText("riassunto AI").assertIsDisplayed()
    }

    @Test
    fun laFonteLocaleEDichiarata() {
        compose.setContent {
            MaterialTheme {
                TranscriptReadyCard(
                    transcript = entity(
                        summary = "- un fatto",
                        source = TranscriptSummarySource.LOCAL,
                    ),
                    title = "Chiamata",
                )
            }
        }
        compose.onNodeWithText("riassunto locale").assertIsDisplayed()
    }

    @Test
    fun senzaRiassuntoLoDiceInveceDiMostrareIlVuoto() {
        compose.setContent {
            MaterialTheme {
                TranscriptReadyCard(transcript = entity(summary = null), title = "Chiamata")
            }
        }
        compose.onNodeWithTag("transcript_summary")
            .assertTextContains("Riassunto non disponibile", substring = true)
        compose.onNodeWithTag("transcript_regenerate").assertIsDisplayed()
    }

    @Test
    fun mentreIlRiassuntoSiPreparaLaCardLoDice() {
        compose.setContent {
            MaterialTheme {
                TranscriptReadyCard(
                    transcript = entity(summary = null),
                    title = "Chiamata",
                    summaryPreparing = true,
                )
            }
        }
        compose.onNodeWithTag("transcript_summary")
            .assertTextContains("Riassunto in preparazione", substring = true)
    }

    @Test
    fun unaTrascrizioneBocciataNonMostraIlRiassunto() {
        compose.setContent {
            MaterialTheme {
                TranscriptUnavailableCard(
                    transcript = entity(
                        text = "rumore",
                        summary = null,
                        status = TranscriptStatus.SCARTATA,
                        reason = TranscriptReason.LOW_CONFIDENCE,
                    ),
                    durationMs = 125_000,
                )
            }
        }
        compose.onNodeWithTag("media_transcript_unavailable").assertIsDisplayed()
        compose.onNodeWithTag("transcript_summary").assertDoesNotExist()
        compose.onNodeWithTag("transcript_download").assertDoesNotExist()
    }
}
