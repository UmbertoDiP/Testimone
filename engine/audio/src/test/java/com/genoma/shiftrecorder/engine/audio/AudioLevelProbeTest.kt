package com.genoma.shiftrecorder.engine.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioLevelProbeTest {

    // Misurato sul telefono il 2026-12-12: chiamata di 29 s con max_volume -91 dB, tutti campioni a zero.
    @Test
    fun silenzio_digitale_e_muto() {
        val pcm = ByteArray(3200)
        assertEquals(0, AudioLevelProbe.peakOfPcm(pcm, 0, pcm.size))
        assertTrue(AudioLevelProbe.isSilentPeak(0))
        assertTrue(AudioLevelProbe.isSilentPeak(AudioLevelProbe.SILENT_PEAK))
    }

    @Test
    fun una_voce_non_e_muta() {
        // Un solo campione a 1000 dentro il silenzio: c'e' audio, non va dichiarato muto.
        val pcm = ByteArray(3200)
        pcm[1000] = 0xE8.toByte()
        pcm[1001] = 0x03
        assertEquals(1000, AudioLevelProbe.peakOfPcm(pcm, 0, pcm.size))
        assertFalse(AudioLevelProbe.isSilentPeak(1000))
    }

    @Test
    fun il_campione_negativo_conta_in_valore_assoluto() {
        val pcm = ByteArray(4)
        pcm[0] = 0x00
        pcm[1] = 0x80.toByte()
        pcm[2] = 0x00
        pcm[3] = 0x80.toByte()
        assertEquals(32768, AudioLevelProbe.peakOfPcm(pcm, 0, pcm.size))
    }

    @Test
    fun offset_e_dimensione_sono_rispettati() {
        val pcm = ByteArray(8)
        pcm[4] = 0x10
        pcm[5] = 0x00
        assertEquals(16, AudioLevelProbe.peakOfPcm(pcm, 4, 4))
        assertEquals(0, AudioLevelProbe.peakOfPcm(pcm, 0, 4))
        assertEquals(0, AudioLevelProbe.peakOfPcm(pcm, 0, 1))
    }

    @Test
    fun file_inesistente_non_lancia_e_non_dichiara_nulla() {
        assertEquals(null, AudioLevelProbe.peakOf(java.io.File("C:/non/esiste/audio.m4a")))
    }
}
