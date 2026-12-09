package com.genoma.shiftrecorder.service.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingQualityTest {

    @Test
    fun `file vuoto non e una registrazione`() {
        val r = RecordingQuality.classify(0, 5000)
        assertEquals(RecordingQuality.Verdict.TOO_SMALL, r.verdict)
        assertFalse(r.isUsable)
    }

    @Test
    fun `file sotto il kilobyte resta troppo piccolo`() {
        val r = RecordingQuality.classify(900, 10000)
        assertEquals(RecordingQuality.Verdict.TOO_SMALL, r.verdict)
    }

    @Test
    fun `durata troppo breve`() {
        val r = RecordingQuality.classify(50_000, 200)
        assertEquals(RecordingQuality.Verdict.TOO_SHORT, r.verdict)
    }

    @Test
    fun `durata non misurata resta unknown, mai ok`() {
        val r = RecordingQuality.classify(50_000, 0)
        assertEquals(RecordingQuality.Verdict.UNKNOWN, r.verdict)
        assertFalse(r.isUsable)
        assertFalse(r.needsAttention)
    }

    @Test
    fun `silenzio digitale encodato cade sotto il bitrate minimo`() {
        // 60 s di silenzio a ~0,6 KB/s: il file esiste, la durata e' giusta, il segnale no.
        val r = RecordingQuality.classify(36_000, 60_000)
        assertEquals(RecordingQuality.Verdict.LOW_SIGNAL, r.verdict)
        assertTrue(r.needsAttention)
    }

    @Test
    fun `registrazione reale passa`() {
        // 18 s a ~8,4 KB/s (misurato sul dispositivo il 2026-12-02: 151.845 byte).
        val r = RecordingQuality.classify(151_845, 18_000)
        assertEquals(RecordingQuality.Verdict.OK, r.verdict)
        assertTrue(r.isUsable)
        assertEquals(8435, r.bytesPerSecond)
    }

    @Test
    fun `soglie dichiarate e stabili`() {
        assertEquals(1024, RecordingQuality.MIN_BYTES)
        assertEquals(300L, RecordingQuality.MIN_DURATION_MS)
        assertEquals(1500, RecordingQuality.MIN_BYTES_PER_SECOND)
    }

    @Test
    fun `describe porta sempre i numeri`() {
        val text = RecordingQuality.describe(RecordingQuality.classify(151_845, 18_000))
        assertTrue(text.contains("qualita=OK"))
        assertTrue(text.contains("bytes=151845"))
        assertTrue(text.contains("bps="))
    }
}
