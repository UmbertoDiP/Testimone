package com.genoma.shiftrecorder.engine.audio

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Contenitore WAV minimale (PCM 16 bit). Il processo shell scrive PCM raw, l'app
 * costruisce l'header a fine cattura: nessuna dipendenza dal codec del dispositivo.
 */
object WavWriter {

    const val HEADER_SIZE = 44

    fun header(sampleRate: Int, channels: Int, dataBytes: Long): ByteArray {
        val byteRate = sampleRate * channels * 2
        val riffSize = (36 + dataBytes).coerceAtMost(0xFFFFFFFFL).toInt()

        val buffer = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(riffSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)                       // dimensione blocco fmt
        buffer.putShort(1)                      // PCM
        buffer.putShort(channels.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(byteRate)
        buffer.putShort((channels * 2).toShort()) // block align
        buffer.putShort(16)                     // bit per campione
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataBytes.coerceAtMost(0xFFFFFFFFL).toInt())
        return buffer.array()
    }

    /** Converte il PCM raw in un WAV completo, mantenendo l'originale opzionale. */
    fun finalize(rawFile: File, wavFile: File, sampleRate: Int, channels: Int): File {
        val dataBytes = rawFile.length()
        BufferedInputStream(rawFile.inputStream()).use { input ->
            BufferedOutputStream(FileOutputStream(wavFile)).use { output ->
                output.write(header(sampleRate, channels, dataBytes))
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }
        return wavFile
    }

    /** Riscrive l'header su un WAV gia' completo (dopo un troncamento). */
    fun patchHeader(wavFile: File, sampleRate: Int, channels: Int) {
        val dataBytes = (wavFile.length() - HEADER_SIZE).coerceAtLeast(0L)
        RandomAccessFile(wavFile, "rw").use { raf ->
            raf.seek(0)
            raf.write(header(sampleRate, channels, dataBytes))
        }
    }
}
