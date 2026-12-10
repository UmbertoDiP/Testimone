package com.genoma.shiftrecorder.data.vault

import com.genoma.shiftrecorder.data.vault.crypto.SecureFileStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets

class RecordingRenamerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val name = "Luca Bianchi"
    private val number = "+39 333 123 4567"

    private fun audio(name: String, content: String = "audio-di-prova"): File {
        val file = File(temp.root, name)
        file.writeBytes(content.toByteArray(StandardCharsets.UTF_8))
        return file
    }

    @Test
    fun rinominaIlNomeGenericoConNomeENumero() {
        val file = audio("20261210-101500_com-whatsapp.m4a")
        val plan = RecordingRenamer.plan(file, name, number, "VOIP")
        assertEquals("20261210-101500_Luca-Bianchi-393331234567.m4a", plan?.to?.name)
    }

    @Test
    fun nonToccaUnNomeGiaParlante() {
        val file = audio("20261210-101500_Luca-Bianchi-393331234567.m4a")
        assertNull(RecordingRenamer.plan(file, name, number, "SIM"))
    }

    @Test
    fun nonRinominaSeNonCiSonoMetadatiNuovi() {
        val file = audio("20261210-101500_AMBIENT.m4a")
        assertNull(RecordingRenamer.plan(file, null, null, "AMBIENT"))
    }

    @Test
    fun completaIlNomeMancanteSulFileCheHaSoloIlNumero() {
        val file = audio("20261210-101500_393331234567.m4a")
        val plan = RecordingRenamer.plan(file, name, number, "SIM")
        assertEquals("20261210-101500_Luca-Bianchi-393331234567.m4a", plan?.to?.name)
    }

    @Test
    fun nonRinominaIlNumeroSeIlNomeNonArriva() {
        val file = audio("20261210-101500_393331234567.m4a")
        assertNull(RecordingRenamer.plan(file, null, number, "SIM"))
    }

    @Test
    fun aggiungeIlNumeroAlFileCheHaSoloIlNome() {
        val file = audio("20261210-101500_Luca-Bianchi.m4a")
        val plan = RecordingRenamer.plan(file, name, number, "SIM")
        assertEquals("20261210-101500_Luca-Bianchi-393331234567.m4a", plan?.to?.name)
    }

    @Test
    fun nonRitoccaIlFileCheHaGiaNomeENumero() {
        val file = audio("20261210-101500_Luca-Bianchi-393331234567.m4a")
        assertNull(RecordingRenamer.plan(file, name, number, "SIM"))
    }

    @Test
    fun conservaIlNumeroDiSegmento() {
        val file = audio("20261210-101500_AMBIENT-s2.m4a")
        val plan = RecordingRenamer.plan(file, name, number, "SIM")
        assertEquals("20261210-101500_Luca-Bianchi-393331234567-s2.m4a", plan?.to?.name)
    }

    @Test
    fun nonSovrascriveUnFileGiaPresente() {
        val file = audio("20261210-101500_com-whatsapp.m4a")
        audio("20261210-101500_Luca-Bianchi-393331234567.m4a", "altro")
        assertNull(RecordingRenamer.plan(file, name, number, "VOIP"))
    }

    @Test
    fun applica_rinominaEVerificaLaHash() {
        val file = audio("20261210-101500_com-whatsapp.m4a")
        val sha = ForensicHasher.sha256(file)
        val plan = RecordingRenamer.plan(file, name, number, "VOIP")!!

        val outcome = RecordingRenamer.apply(plan, sha) { ForensicHasher.sha256(it) }

        assertTrue(outcome.ok)
        assertFalse("il vecchio nome non deve restare", file.exists())
        assertTrue(outcome.file.isFile)
        assertEquals(sha, ForensicHasher.sha256(outcome.file))
    }

    @Test
    fun rifiutaSeLaHashNonCorrispondeAlVault() {
        val file = audio("20261210-101500_com-whatsapp.m4a")
        val plan = RecordingRenamer.plan(file, name, number, "VOIP")!!

        val outcome = RecordingRenamer.apply(plan, "deadbeef") { ForensicHasher.sha256(it) }

        assertFalse(outcome.ok)
        assertTrue("il file deve restare dov'era", file.exists())
        assertFalse(plan.to.exists())
    }

    @Test
    fun spostaIlSidecarCifratoInsiemeAlFile() {
        val file = audio("20261210-101500_com-whatsapp.m4a")
        val sidecar = SecureFileStore.sidecarFor(file)
        sidecar.writeBytes(ByteArray(64) { 7 })
        val sha = ForensicHasher.sha256(file)
        val plan = RecordingRenamer.plan(file, name, number, "VOIP")!!

        val outcome = RecordingRenamer.apply(plan, sha) { ForensicHasher.sha256(it) }

        assertTrue(outcome.ok)
        assertFalse("sidecar orfano sul vecchio nome", sidecar.exists())
        assertTrue(SecureFileStore.sidecarFor(outcome.file).isFile)
    }

    @Test
    fun rollbackSeIlContenutoCambiaDopoIlRinomino() {
        val file = audio("20261210-101500_com-whatsapp.m4a")
        val sha = ForensicHasher.sha256(file)
        val plan = RecordingRenamer.plan(file, name, number, "VOIP")!!
        var calls = 0

        val outcome = RecordingRenamer.apply(plan, sha) {
            calls++
            if (calls == 1) ForensicHasher.sha256(it) else "0000"
        }

        assertFalse(outcome.ok)
        assertTrue("il file deve tornare al vecchio nome", file.exists())
        assertFalse(plan.to.exists())
    }
}
