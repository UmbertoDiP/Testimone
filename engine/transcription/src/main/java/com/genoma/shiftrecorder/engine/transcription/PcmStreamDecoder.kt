package com.genoma.shiftrecorder.engine.transcription

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.IOException

/**
 * Decodifica un file audio del vault (AAC in MP4, WAV) in PCM 16 bit mono 16 kHz e lo
 * consegna a blocchi, senza tenere in RAM l'intera chiamata: un'ora di audio sono 115 MB.
 *
 * Stesso giro di [com.genoma.shiftrecorder.engine.audio.AudioLevelProbe] (estrattore e
 * decoder di sistema, zero ffmpeg), ma con uscita completa e picco sull'intero file.
 */
object PcmStreamDecoder {

    /** Blocco di decodifica: 8 KB = 4096 campioni = 256 ms a 16 kHz. */
    const val FEED_CHUNK_BYTES = 8 * 1024

    data class Summary(
        val pcmBytes: Int,
        val durationMs: Long,
        val peak: Int,
        val sampleRate: Int,
        val channels: Int,
    )

    /**
     * [onChunk] riceve il buffer e quanti byte sono validi: il buffer viene riusato alla
     * chiamata successiva, quindi chi lo trattiene deve copiarlo.
     */
    fun decode(file: File, onChunk: (ByteArray, Int) -> Unit): Summary {
        if (!file.exists() || file.length() <= 0L) throw IOException("file audio assente")
        val extractor = MediaExtractor()
        extractor.setDataSource(file.absolutePath)
        try {
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: throw IOException("nessuna traccia audio")
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: throw IOException("mime audio assente")

            var rate = format.intOr(MediaFormat.KEY_SAMPLE_RATE, PcmMath.TARGET_RATE)
            var channels = format.intOr(MediaFormat.KEY_CHANNEL_COUNT, 1)
            android.util.Log.i(
                "PcmStreamDecoder",
                "file=${file.name} bytes=${file.length()} mime=$mime rate=$rate ch=$channels",
            )

            val codec = MediaCodec.createDecoderByType(mime)
            var peak = 0
            var total = 0
            val feeder = PcmChunkFeeder(FEED_CHUNK_BYTES) { buffer, length ->
                val samplePeak = PcmMath.peakOf(buffer, length)
                if (samplePeak > peak) peak = samplePeak
                total += length
                onChunk(buffer, length)
            }
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                while (!outputDone) {
                    if (!inputDone) {
                        val inputIndex = codec.dequeueInputBuffer(10_000)
                        if (inputIndex >= 0) {
                            val input = codec.getInputBuffer(inputIndex) ?: throw IOException("input buffer nullo")
                            val size = extractor.readSampleData(input, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    when (val index = codec.dequeueOutputBuffer(info, 10_000)) {
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            rate = codec.outputFormat.intOr(MediaFormat.KEY_SAMPLE_RATE, rate)
                            channels = codec.outputFormat.intOr(MediaFormat.KEY_CHANNEL_COUNT, channels)
                        }
                        else -> if (index >= 0) {
                            val buffer = codec.getOutputBuffer(index)
                            if (buffer != null && info.size > 0) {
                                if (info.size > 4 * 1024 * 1024) {
                                    android.util.Log.w(
                                        "PcmStreamDecoder",
                                        "buffer enorme: ${info.size} byte, offset=${info.offset}",
                                    )
                                }
                                val copy = ByteArray(info.size)
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                buffer.get(copy)
                                feeder.feed(toTargetFormat(copy, channels, rate))
                            }
                            codec.releaseOutputBuffer(index, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        }
                    }
                }
                feeder.flush()
            } finally {
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }
            return Summary(
                pcmBytes = total,
                durationMs = PcmMath.durationMsOf(total),
                peak = peak,
                sampleRate = PcmMath.TARGET_RATE,
                channels = 1,
            )
        } finally {
            runCatching { extractor.release() }
        }
    }

    /** Picco sull'intero file: null se il contenitore non e' decodificabile. */
    fun measurePeak(file: File): Int? = runCatching {
        decode(file) { _, _ -> }.peak
    }.getOrNull()

    private fun toTargetFormat(pcm: ByteArray, channels: Int, rate: Int): ByteArray {
        val mono = if (channels > 1) PcmMath.downmixToMono(pcm, channels) else pcm
        return if (rate != PcmMath.TARGET_RATE) PcmMath.resample(mono, rate, PcmMath.TARGET_RATE) else mono
    }

    private fun MediaFormat.intOr(key: String, fallback: Int): Int =
        runCatching { getInteger(key) }.getOrDefault(fallback)

    /** Accumula i campioni in blocchi da [chunkBytes] pari, senza copie sul percorso caldo. */
    internal class PcmChunkFeeder(
        private val chunkBytes: Int,
        private val sink: (ByteArray, Int) -> Unit,
    ) {
        private val buffer = ByteArray(chunkBytes)
        private var filled = 0

        fun feed(data: ByteArray) {
            var offset = 0
            while (offset < data.size) {
                val size = minOf(chunkBytes - filled, data.size - offset)
                System.arraycopy(data, offset, buffer, filled, size)
                filled += size
                offset += size
                if (filled == chunkBytes) emit(chunkBytes)
            }
        }

        fun flush() {
            val even = filled - (filled % 2)
            if (even > 0) emit(even)
            filled = 0
        }

        private fun emit(length: Int) {
            sink(buffer, length)
            filled = 0
            emitted += length
            if (emitted % (1 shl 20) < length) {
                android.util.Log.i("PcmStreamDecoder", "pcm finora: ${emitted / 1024} KB")
            }
        }

        private var emitted = 0L
    }
}
