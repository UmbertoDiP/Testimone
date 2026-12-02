package com.genoma.shiftrecorder.engine.audio

import com.genoma.shiftrecorder.engine.audio.shizuku.PlaybackCapturePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackCapturePolicyTest {

    @Test
    fun `la playback capture richiede API 33`() {
        assertFalse(PlaybackCapturePolicy.isSupported(31))
        assertFalse(PlaybackCapturePolicy.isSupported(32))
        assertTrue(PlaybackCapturePolicy.isSupported(33))
        assertTrue(PlaybackCapturePolicy.isSupported(37))
    }

    @Test
    fun `lo standalone non tenta sorgenti privilegiate`() {
        assertEquals(CaptureSource.VOICE_RECOGNITION, CaptureSource.PLAYBACK.standaloneSafe())
        assertEquals(CaptureSource.VOICE_RECOGNITION, CaptureSource.VOICE_CALL.standaloneSafe())
        assertEquals(CaptureSource.VOICE_RECOGNITION, CaptureSource.VOICE_COMMUNICATION.standaloneSafe())
        assertEquals(CaptureSource.UNPROCESSED, CaptureSource.UNPROCESSED.standaloneSafe())
    }

    @Test
    fun `il valore nativo del playback non collide con le sorgenti Android`() {
        val nativeValues = CaptureSource.entries
            .filter { it != CaptureSource.PLAYBACK }
            .map { it.nativeValue }
        assertFalse(nativeValues.contains(CaptureSource.PLAYBACK.nativeValue))
    }
}
