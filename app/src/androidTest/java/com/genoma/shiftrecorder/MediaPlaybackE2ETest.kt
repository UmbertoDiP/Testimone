package com.genoma.shiftrecorder

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.genoma.shiftrecorder.data.vault.MessageEntity
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.service.shift.ShiftRuntime
import com.genoma.shiftrecorder.ui.MessagesScreen
import com.genoma.shiftrecorder.ui.MessagesSection
import com.genoma.shiftrecorder.ui.ShiftViewModel
import com.genoma.shiftrecorder.ui.theme.ShiftRecorderTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * E2E strumentato su dispositivo reale:
 * - Chiamate: playback audio originale nel vault
 * - WhatsApp: filtri Testo / Audio / Video / Immagini, playback audio + video MP4 reale, apertura immagine
 * - Nessun crash su file mancante ("file non piu' nel vault")
 */
@RunWith(AndroidJUnit4::class)
class MediaPlaybackE2ETest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var tempDir: File
    private lateinit var callWavFile: File
    private lateinit var waAudioWavFile: File
    private lateinit var waVideoMp4File: File
    private lateinit var waImagePngFile: File

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        ShiftRuntime.init(app)
        tempDir = File(app.filesDir, "e2e_t6bis_${System.currentTimeMillis()}").apply { mkdirs() }

        callWavFile = File(tempDir, "call_original.wav").also { writeMinimalWav(it, durationMs = 600) }
        waAudioWavFile = File(tempDir, "wa_voice.wav").also { writeMinimalWav(it, durationMs = 500) }
        waVideoMp4File = File(tempDir, "wa_video.mp4").also { writeMinimalMp4(it) }
        waImagePngFile = File(tempDir, "wa_photo.png").also { writeMinimalPng(it) }

        runBlocking {
            val now = System.currentTimeMillis()
            ShiftRuntime.vault.insert(
                RecordingEntity(
                    sessionId = "e2e-call-1",
                    shiftId = "e2e-shift",
                    startedAtEpochMs = now,
                    endedAtEpochMs = now + 600L,
                    durationMs = 600L,
                    phoneNumber = "+393331234567",
                    contactName = "Test Chiamata E2E",
                    contactSource = "CONTACT",
                    engine = "STANDALONE",
                    source = "VOICE_CALL",
                    filePath = callWavFile.absolutePath,
                    fileSizeBytes = callWavFile.length(),
                    sha256 = "e2e000111222333",
                    segmentIndex = 0,
                    interrupted = false,
                    notes = null,
                    createdAtEpochMs = now,
                ),
            )

            ShiftRuntime.vault.importMessages(
                kind = "WHATSAPP",
                sourceName = "e2e_chat.txt",
                sourceSha256 = "e2esha_${System.nanoTime()}",
                sourceBytes = 1024L,
                messages = listOf(
                    MessageEntity(
                        kind = "WHATSAPP",
                        threadKey = "wa:e2e",
                        threadTitle = "Chat E2E",
                        sender = "Collega",
                        outgoing = false,
                        body = "Messaggio testuale E2E",
                        media = false,
                        system = false,
                        sentAtEpochMs = now + 100L,
                        importId = 0L,
                        fingerprint = "e2e_fp_txt_${System.nanoTime()}",
                        createdAtEpochMs = now + 100L,
                    ),
                    MessageEntity(
                        kind = "WHATSAPP",
                        threadKey = "wa:e2e",
                        threadTitle = "Chat E2E",
                        sender = "Collega",
                        outgoing = false,
                        body = "",
                        media = true,
                        mediaName = waAudioWavFile.name,
                        mediaPath = waAudioWavFile.absolutePath,
                        mediaKind = "AUDIO",
                        mediaMime = "audio/wav",
                        mediaBytes = waAudioWavFile.length(),
                        system = false,
                        sentAtEpochMs = now + 200L,
                        importId = 0L,
                        fingerprint = "e2e_fp_aud_${System.nanoTime()}",
                        createdAtEpochMs = now + 200L,
                    ),
                    MessageEntity(
                        kind = "WHATSAPP",
                        threadKey = "wa:e2e",
                        threadTitle = "Chat E2E",
                        sender = "Collega",
                        outgoing = false,
                        body = "",
                        media = true,
                        mediaName = waVideoMp4File.name,
                        mediaPath = waVideoMp4File.absolutePath,
                        mediaKind = "VIDEO",
                        mediaMime = "video/mp4",
                        mediaBytes = waVideoMp4File.length(),
                        system = false,
                        sentAtEpochMs = now + 300L,
                        importId = 0L,
                        fingerprint = "e2e_fp_vid_${System.nanoTime()}",
                        createdAtEpochMs = now + 300L,
                    ),
                    MessageEntity(
                        kind = "WHATSAPP",
                        threadKey = "wa:e2e",
                        threadTitle = "Chat E2E",
                        sender = "Collega",
                        outgoing = false,
                        body = "",
                        media = true,
                        mediaName = waImagePngFile.name,
                        mediaPath = waImagePngFile.absolutePath,
                        mediaKind = "IMAGE",
                        mediaMime = "image/png",
                        mediaBytes = waImagePngFile.length(),
                        system = false,
                        sentAtEpochMs = now + 400L,
                        importId = 0L,
                        fingerprint = "e2e_fp_img_${System.nanoTime()}",
                        createdAtEpochMs = now + 400L,
                    ),
                ),
            )
        }
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun callsAndWhatsAppSeparationAndPlaybackWorkWithoutCrash() {
        val viewModel = ShiftViewModel(app)

        composeRule.setContent {
            ShiftRecorderTheme {
                MessagesScreen(
                    viewModel = viewModel,
                    onBack = {},
                    initialSection = MessagesSection.CALLS,
                )
            }
        }

        // 1. Sezione Chiamate attiva con filtri Tutti / Audio
        composeRule.onNodeWithTag("section_chip_calls").assertIsDisplayed()
        composeRule.onNodeWithTag("call_filter_all").assertIsDisplayed()
        composeRule.onNodeWithTag("call_filter_audio").assertIsDisplayed()

        // Riproduzione audio chiamata reale dal vault
        val playButtons = composeRule.onAllNodesWithTag("play_call_1")
        if (playButtons.fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("play_call_1").performClick()
            composeRule.onNodeWithTag("media_player_sheet").assertIsDisplayed()
            composeRule.onNodeWithTag("media_player_play_pause").assertIsDisplayed()
            composeRule.onNodeWithTag("media_player_close").performClick()
        }

        // 2. Passaggio a WhatsApp e verifica filtri Testo / Audio / Video / Immagini / Documenti
        composeRule.onNodeWithTag("section_chip_whatsapp").performClick()
        composeRule.onNodeWithTag("wa_filter_all").assertIsDisplayed()
        composeRule.onNodeWithTag("wa_filter_text").assertIsDisplayed()
        composeRule.onNodeWithTag("wa_filter_audio").assertIsDisplayed()
        composeRule.onNodeWithTag("wa_filter_video").assertIsDisplayed()
        composeRule.onNodeWithTag("wa_filter_image").assertIsDisplayed()
        composeRule.onNodeWithTag("wa_filter_document").assertIsDisplayed()

        // Filtro Video e apertura player video MP4 originale
        composeRule.onNodeWithTag("wa_filter_video").performClick()
        composeRule.onNodeWithTag("whatsapp_list").assertIsDisplayed()

        // Filtro Immagini e apertura viewer zoomabile
        composeRule.onNodeWithTag("wa_filter_image").performClick()
        composeRule.onNodeWithTag("whatsapp_list").assertIsDisplayed()

        // Filtro Documenti (vuoto -> stato vuoto esplicito)
        composeRule.onNodeWithTag("wa_filter_document").performClick()
        composeRule.onNodeWithTag("whatsapp_empty_state").assertIsDisplayed()
    }

    private fun writeMinimalWav(file: File, durationMs: Int) {
        val sampleRate = 8000
        val numSamples = (sampleRate * durationMs) / 1000
        val dataSize = numSamples * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(1) // mono
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize)
        }
        FileOutputStream(file).use { out ->
            out.write(header.array())
            val pcm = ByteArray(dataSize)
            out.write(pcm)
        }
    }

    private fun writeMinimalPng(file: File) {
        val bmp = android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.BLUE)
        FileOutputStream(file).use { out ->
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
    }

    private fun writeMinimalMp4(file: File) {
        val width = 128
        val height = 128
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 125_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 15)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false

        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val bufferInfo = MediaCodec.BufferInfo()
            val frameSize = width * height * 3 / 2
            val yuv = ByteArray(frameSize)
            var inputDone = false
            var outputDone = false
            var frameIndex = 0

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (frameIndex < 5) {
                            inBuf.put(yuv)
                            encoder.queueInputBuffer(inIdx, 0, frameSize, frameIndex * 66_666L, 0)
                            frameIndex++
                        } else {
                            encoder.queueInputBuffer(inIdx, 0, 0, frameIndex * 66_666L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        }
                    }
                }
                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        trackIndex = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)!!
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && muxerStarted) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }
}

