package com.genoma.shiftrecorder.engine.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class WavWriterTest {

    @Test
    fun `header dichiara PCM 16 bit mono alla frequenza richiesta`() {
        val header = WavWriter.header(sampleRate = 16_000, channels = 1, dataBytes = 32_000)

        assertEquals(44, header.size)
        assertEquals("RIFF", String(header.copyOfRange(0, 4), Charsets.US_ASCII))
        assertEquals("WAVE", String(header.copyOfRange(8, 12), Charsets.US_ASCII))
        assertEquals("data", String(header.copyOfRange(36, 40), Charsets.US_ASCII))

        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val audioFormat = buffer.getShort(20)
        val channels = buffer.getShort(22)
        val sampleRate = buffer.getInt(24)
        val bitsPerSample = buffer.getShort(34)
        val dataBytes = buffer.getInt(40)

        assertEquals(1, audioFormat.toInt())
        assertEquals(1, channels.toInt())
        assertEquals(16_000, sampleRate)
        assertEquals(16, bitsPerSample.toInt())
        assertEquals(32_000, dataBytes)
    }

    @Test
    fun `finalize antepone header e conserva i byte PCM`() {
        val dir = Files.createTempDirectory("wav-test").toFile()
        val raw = File(dir, "segment.pcm")
        val payload = ByteArray(1024) { (it % 251).toByte() }
        raw.writeBytes(payload)

        val wav = File(dir, "segment.wav")
        WavWriter.finalize(raw, wav, 16_000, 1)

        assertEquals(payload.size + WavWriter.HEADER_SIZE, wav.length().toInt())
        val content = wav.readBytes()
        assertTrue(content.copyOfRange(WavWriter.HEADER_SIZE, content.size).contentEquals(payload))

        val dataSize = ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN).getInt(40)
        assertEquals(payload.size, dataSize)

        dir.deleteRecursively()
    }
}
