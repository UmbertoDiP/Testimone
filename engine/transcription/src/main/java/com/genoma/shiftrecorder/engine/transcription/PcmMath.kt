package com.genoma.shiftrecorder.engine.transcription

/**
 * Aritmetica PCM 16 bit little-endian, pura: si prova in JVM senza emulatore.
 * Serve al riserva Vosk (che vuole mono 16 kHz) e alla misura del picco per la soglia.
 */
object PcmMath {

    const val TARGET_RATE = 16_000

    /** Picco assoluto dei primi [length] byte: 0 significa traccia digitale muta. */
    fun peakOf(pcm: ByteArray, length: Int = pcm.size): Int {
        val limit = minOf(length, pcm.size)
        var peak = 0
        var index = 0
        while (index + 1 < limit) {
            val sample = ((pcm[index].toInt() and 0xFF) or (pcm[index + 1].toInt() shl 8)).toShort().toInt()
            val magnitude = if (sample == Short.MIN_VALUE.toInt()) 32768 else kotlin.math.abs(sample)
            if (magnitude > peak) peak = magnitude
            index += 2
        }
        return peak
    }

    /** Media sui canali interlacciati: i campioni sono PCM 16 bit little-endian. */
    fun downmixToMono(pcm: ByteArray, channels: Int): ByteArray {
        if (channels <= 1) return pcm
        val frames = pcm.size / (2 * channels)
        val out = ByteArray(frames * 2)
        for (frame in 0 until frames) {
            var sum = 0
            for (channel in 0 until channels) {
                val index = (frame * channels + channel) * 2
                sum += ((pcm[index].toInt() and 0xFF) or (pcm[index + 1].toInt() shl 8)).toShort().toInt()
            }
            val mixed = (sum / channels).coerceIn(-32768, 32767).toShort()
            out[frame * 2] = (mixed.toInt() and 0xFF).toByte()
            out[frame * 2 + 1] = ((mixed.toInt() shr 8) and 0xFF).toByte()
        }
        return out
    }

    /**
     * Riscampionamento lineare: rete di sicurezza per un file che non e' gia' 16 kHz.
     * Non e' un filtro anti-alias, e non deve esserlo: l'app registra a 16 kHz.
     */
    fun resample(pcm: ByteArray, from: Int, to: Int): ByteArray {
        if (from == to || from <= 0 || to <= 0) return pcm
        val inFrames = pcm.size / 2
        val outFrames = (inFrames.toLong() * to / from).toInt()
        if (outFrames <= 0) return ByteArray(0)
        val out = ByteArray(outFrames * 2)
        for (i in 0 until outFrames) {
            val sourceFrame = (i.toLong() * from / to).toInt().coerceIn(0, inFrames - 1)
            val index = sourceFrame * 2
            out[i * 2] = pcm[index]
            out[i * 2 + 1] = pcm[index + 1]
        }
        return out
    }

    fun durationMsOf(pcmBytes: Int, sampleRate: Int = TARGET_RATE): Long =
        if (pcmBytes <= 0 || sampleRate <= 0) 0L else (pcmBytes / 2L) * 1000L / sampleRate
}
