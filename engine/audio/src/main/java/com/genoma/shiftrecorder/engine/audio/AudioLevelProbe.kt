package com.genoma.shiftrecorder.engine.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

/**
 * Verifica vera che dentro il file ci sia audio, leggendo i campioni invece di fidarsi del contenitore.
 *
 * Serve perche' durante una chiamata Android consegna PCM tutti a zero sotto un file AAC valido:
 * durata, peso e player sono corretti, ma non si sente nulla. Misurato il 2026-12-12 sul telefono:
 * chiamata da 0:29 con `max_volume: -91 dB`, cioe' silenzio digitale. Il classificatore e' puro e
 * testato; la parte che decodifica resta fuori dal percorso critico della cattura.
 */
object AudioLevelProbe {

    /** Picco massimo per considerare il file muto: -72 dBFS su PCM 16 bit, sotto c'e' solo zero. */
    const val SILENT_PEAK = 8

    fun isSilentPeak(peak: Int): Boolean = peak <= SILENT_PEAK

    /**
     * Picco assoluto dei primi [maxSamplesMs] millisecondi, oppure null se il file non e' leggibile.
     * Non lancia: un file rotto non deve mai far fallire il salvataggio della sessione.
     */
    fun peakOf(file: File, maxSamplesMs: Int = 2_000): Int? {
        if (!file.exists() || file.length() <= 0L) return null
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        return try {
            extractor = MediaExtractor().apply { setDataSource(file.absolutePath) }
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: return null
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val limitUs = maxSamplesMs * 1_000L
            val info = MediaCodec.BufferInfo()
            val scratch = ByteArray(64 * 1024)
            var peak = 0
            var firstPtsUs = -1L
            var sawOutput = false

            while (true) {
                val inputIndex = codec.dequeueInputBuffer(10_000)
                if (inputIndex >= 0) {
                    val input = codec.getInputBuffer(inputIndex) ?: return null
                    val size = extractor.readSampleData(input, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
                when (val outputIndex = codec.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER, MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                    else -> if (outputIndex >= 0) {
                        val out = codec.getOutputBuffer(outputIndex)
                        if (out != null && info.size > 0) {
                            sawOutput = true
                            if (firstPtsUs < 0) firstPtsUs = info.presentationTimeUs
                            val start = out.position() + info.offset
                            val size = minOf(info.size, scratch.size)
                            out.position(start)
                            out.get(scratch, 0, size)
                            peak = maxOf(peak, peakOfPcm(scratch, 0, size))
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                        if (firstPtsUs >= 0 && info.presentationTimeUs - firstPtsUs >= limitUs) break
                    }
                }
                if (sawOutput && firstPtsUs >= 0 && info.presentationTimeUs - firstPtsUs >= limitUs) break
            }
            if (sawOutput) peak else null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor?.release() }
        }
    }

    /** Picco assoluto dei campioni PCM 16 bit little-endian contenuti nei byte indicati. */
    fun peakOfPcm(bytes: ByteArray, offset: Int, size: Int): Int {
        if (size < 2) return 0
        var peak = 0
        var index = offset
        val end = offset + (size and -2)
        while (index + 1 < end) {
            val value = ((bytes[index].toInt() and 0xFF) or (bytes[index + 1].toInt() shl 8)).toShort().toInt()
            val magnitude = if (value == Short.MIN_VALUE.toInt()) 32768 else kotlin.math.abs(value)
            if (magnitude > peak) peak = magnitude
            index += 2
        }
        return peak
    }
}
