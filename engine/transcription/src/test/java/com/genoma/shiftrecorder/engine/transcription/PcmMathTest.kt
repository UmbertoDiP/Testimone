package com.genoma.shiftrecorder.engine.transcription

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Aritmetica PCM: e' la parte che si puo' sbagliare in silenzio, quindi si prova in JVM. */
class PcmMathTest {

    private fun samples(vararg values: Int): ByteArray {
        val out = ByteArray(values.size * 2)
        values.forEachIndexed { index, value ->
            out[index * 2] = (value and 0xFF).toByte()
            out[index * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        return out
    }

    @Test
    fun ilPiccoEDIlValoreAssolutoMassimo() {
        val pcm = samples(0, 12, -300, 45)
        assertEquals(300, PcmMath.peakOf(pcm))
    }

    @Test
    fun unaTracciaDiZeriHaPiccoZero() {
        assertEquals(0, PcmMath.peakOf(samples(0, 0, 0, 0)))
    }

    @Test
    fun ilPiccoSoloSuUnaParteDelBuffer() {
        val pcm = samples(10, 20, 30_000, 40)
        assertEquals(30_000, PcmMath.peakOf(pcm, length = 6))
        assertEquals(20, PcmMath.peakOf(pcm, length = 4))
    }

    @Test
    fun ilCampionePiuNegativoNonDiventaPositivo() {
        // -32768 non ha un positivo corrispondente in Short: senza il caso esplicito
        // abs() restituirebbe lo stesso valore negativo e la soglia direbbe "muto".
        assertEquals(32_768, PcmMath.peakOf(samples(-32_768)))
    }

    @Test
    fun ilDownmixFaLaMediaDeiCanali() {
        val stereo = samples(100, -100, 200, 400)
        val mono = PcmMath.downmixToMono(stereo, 2)
        assertArrayEquals(samples(0, 300), mono)
    }

    @Test
    fun ilDownmixSuUnCanaleNonToccaNulla() {
        val pcm = samples(1, 2, 3)
        assertArrayEquals(pcm, PcmMath.downmixToMono(pcm, 1))
    }

    @Test
    fun ilRiscampionamentoDimezzaICampioni() {
        val pcm = samples(*IntArray(100) { it * 10 })
        val out = PcmMath.resample(pcm, from = 32_000, to = 16_000)
        assertEquals(100, out.size)
    }

    @Test
    fun riscampionareAllaStessaFrequenzaELasciareTutto() {
        val pcm = samples(1, 2, 3)
        assertArrayEquals(pcm, PcmMath.resample(pcm, 16_000, 16_000))
    }

    @Test
    fun laDurataSiCalcolaDaiCampioni() {
        assertEquals(1_000L, PcmMath.durationMsOf(32_000))
        assertEquals(0L, PcmMath.durationMsOf(0))
    }

    @Test
    fun iBlocchiDaOttoKilobyteSonoPariESenzaPerdite() {
        val fed = mutableListOf<Int>()
        var total = 0
        val feeder = PcmStreamDecoder.PcmChunkFeeder(PcmStreamDecoder.FEED_CHUNK_BYTES) { _, length ->
            fed += length
            total += length
        }
        val input = ByteArray(20_000) { (it % 251).toByte() }
        feeder.feed(input)
        feeder.flush()
        assertEquals(8_192, fed[0])
        assertEquals(8_192, fed[1])
        assertEquals(3_616, fed[2])
        assertEquals(20_000, total)
        assertTrue(fed.all { it % 2 == 0 })
    }

    @Test
    fun unByteDispariNonFinisceNelFlusso() {
        val fed = mutableListOf<Int>()
        val feeder = PcmStreamDecoder.PcmChunkFeeder(8) { _, length -> fed += length }
        feeder.feed(ByteArray(5) { 1 })
        feeder.flush()
        assertEquals(listOf(4), fed)
    }
}
