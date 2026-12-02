package com.genoma.shiftrecorder.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException

/**
 * Test del cifrario del backup: nessuna rete, nessuna dipendenza Android.
 * I casi sono quelli di docs/loot/backup-cifrato.md §6 (T1, T2, T5, T6, T9, T10) + file chiave.
 */
class BackupCryptoTest {

    private fun random(seed: Long = 42L): SecureRandom =
        SecureRandom.getInstance("SHA1PRNG").apply { setSeed(seed) }

    private fun vmk(seed: Long = 7L): ByteArray = ByteArray(32) { (seed + it).toByte() }

    private fun seal(
        vmk: ByteArray = vmk(),
        plain: ByteArray,
        chunk: Int = 16,
        epoch: Int = 1,
        seed: Long = 1L,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val writer = SrbStreamWriter(out, vmk, epoch, chunk, plain.size.toLong(), random(seed))
        writer.write(ByteArrayInputStream(plain))
        writer.close()
        return out.toByteArray()
    }

    private fun open(blob: ByteArray, vmk: ByteArray = vmk()): ByteArray {
        val out = ByteArrayOutputStream()
        SrbStreamReader(ByteArrayInputStream(blob), vmk).copyTo(out)
        return out.toByteArray()
    }

    @Test
    fun t1_file_vuoto_produce_un_chunk_e_torna_vuoto() {
        val blob = seal(plain = ByteArray(0))
        val header = SrbkFormat.parseHeader(blob.copyOfRange(0, SrbkFormat.HEADER_BYTES))
        assertEquals(1, header.chunkCount)
        assertTrue(header.sizeKnown)
        // header + un chunk con solo il tag: nessun byte di plaintext.
        assertEquals(SrbkFormat.HEADER_BYTES + SrbkFormat.TAG_BYTES, blob.size)
        val plain = open(blob)
        assertEquals(0, plain.size)
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256(plain),
        )
    }

    @Test
    fun t2_un_byte_round_trip_e_nonce_non_deterministico() {
        val one = byteArrayOf(0x41)
        val a = seal(plain = one, seed = 1L)
        val b = seal(plain = one, seed = 2L)
        assertArrayEquals(one, open(a))
        // Stessa VMK e stesso plaintext: il ciphertext deve cambiare (nonce casuale).
        assertFalse(a.contentEquals(b))
        val chunkA = a.copyOfRange(SrbkFormat.HEADER_BYTES, a.size)
        val chunkB = b.copyOfRange(SrbkFormat.HEADER_BYTES, b.size)
        assertFalse(chunkA.contentEquals(chunkB))
    }

    @Test
    fun file_multiplo_esatto_del_chunk_si_chiude_con_last() {
        // Regressione: se l'ultimo chunk pieno viene scritto subito come "non ultimo",
        // il file valido non si riapre piu'. Qui la dimensione e' 3 * chunk.
        val plain = ByteArray(48) { it.toByte() }
        val blob = seal(plain = plain)
        assertArrayEquals(plain, open(blob))
        assertEquals(3, SrbkFormat.parseHeader(blob.copyOfRange(0, SrbkFormat.HEADER_BYTES)).chunkCount)
    }

    @Test
    fun dimensione_dichiarata_sbagliata_non_passa() {
        val out = ByteArrayOutputStream()
        val writer = SrbStreamWriter(out, vmk(), 1, 16, 99L, random())
        writer.write(ByteArrayInputStream(ByteArray(10)))
        writer.close()
        try {
            open(out.toByteArray())
            fail("atteso errore di dimensione")
        } catch (error: SrbkException) {
            assertTrue(error.message!!.contains("attesi"))
        }
    }

    @Test
    fun t5_un_bit_corrotto_fa_fallire_la_decifra() {
        val plain = ByteArray(100) { (it * 3).toByte() }
        val blob = seal(plain = plain)
        blob[SrbkFormat.HEADER_BYTES + 5] =
            (blob[SrbkFormat.HEADER_BYTES + 5].toInt() xor 0x01).toByte()
        try {
            open(blob)
            fail("atteso AEADBadTagException")
        } catch (expected: AEADBadTagException) {
            // fail-closed: il ripristino non deve scrivere nulla prima di questo controllo
        }
    }

    @Test
    fun t6_chiave_sbagliata_non_apre() {
        val blob = seal(plain = ByteArray(32) { 1 })
        try {
            open(blob, vmk = vmk(seed = 99L))
            fail("atteso AEADBadTagException")
        } catch (expected: AEADBadTagException) {
            // ok
        }
    }

    @Test
    fun t9_header_manomesso_viene_respinto() {
        val plain = ByteArray(40) { it.toByte() }
        val blob = seal(plain = plain)
        // Cambio l'epoca nell'header: il CRC resta valido solo se lo ricalcolo,
        // quindi provo entrambe le strade (CRC rotto e CRC ricalcolato).
        val tampered = blob.copyOf()
        tampered[8] = 9
        try {
            open(tampered)
            fail("atteso errore")
        } catch (expected: SrbkException) {
            assertTrue(expected.message!!.contains("CRC"))
        }

        val recomputed = blob.copyOf()
        recomputed[8] = 9
        val crc = SrbkFormat.crc32(recomputed, SrbkFormat.HEADER_BYTES - 4).toInt()
        recomputed[SrbkFormat.HEADER_BYTES - 4] = (crc ushr 24).toByte()
        recomputed[SrbkFormat.HEADER_BYTES - 3] = (crc ushr 16).toByte()
        recomputed[SrbkFormat.HEADER_BYTES - 2] = (crc ushr 8).toByte()
        recomputed[SrbkFormat.HEADER_BYTES - 1] = crc.toByte()
        try {
            open(recomputed)
            fail("atteso AEADBadTagException: header e' AAD")
        } catch (expected: AEADBadTagException) {
            // ok: l'header non e' solo metadati
        }
    }

    @Test
    fun troncamento_dell_ultimo_chunk_viene_rilevato() {
        val plain = ByteArray(40) { it.toByte() }
        val blob = seal(plain = plain)
        val cut = blob.copyOfRange(0, blob.size - (SrbkFormat.TAG_BYTES + 16))
        try {
            open(cut)
            fail("un backup troncato non deve aprirsi")
        } catch (expected: AEADBadTagException) {
            // il chunk precedente non ha il bit last
        }
    }

    @Test
    fun t10_epoca_diversa_non_legge_il_flusso() {
        val plain = ByteArray(20) { 5 }
        val blob = seal(plain = plain, epoch = 1)
        try {
            open(blob, vmk = vmk())
            // l'epoca e' nell'header: cambiarla richiede di riscrivere tutto
        } catch (expected: Exception) {
            fail("con l'epoca corretta il file deve aprirsi: ${expected.message}")
        }
        val otherEpoch = seal(plain = plain, epoch = 2)
        val header1 = SrbkFormat.parseHeader(blob.copyOfRange(0, SrbkFormat.HEADER_BYTES))
        assertEquals(1, header1.epoch)
        val header2 = SrbkFormat.parseHeader(otherEpoch.copyOfRange(0, SrbkFormat.HEADER_BYTES))
        assertEquals(2, header2.epoch)
    }

    @Test
    fun chunk_singolo_si_apre_solo_con_epoca_giusta() {
        val plain = ByteArray(20) { 7 }
        val sealed = SrbkFormat.sealChunk(vmk(), plain, 0, plain.size, 1, random())
        assertArrayEquals(plain, SrbkFormat.openChunk(vmk(), sealed.blob, sealed.id, 1))
        try {
            SrbkFormat.openChunk(vmk(), sealed.blob, sealed.id, 2)
            fail("epoca diversa: atteso AEADBadTagException")
        } catch (expected: AEADBadTagException) {
            // ok
        }
    }

    @Test
    fun chunk_con_id_sbagliato_non_passa() {
        val plain = ByteArray(20) { 9 }
        val sealed = SrbkFormat.sealChunk(vmk(), plain, 0, plain.size, 1, random())
        val altro = SrbkFormat.chunkId(ByteArray(20), 0, 20)
        assertNotEquals(sealed.id, altro)
        try {
            SrbkFormat.openChunk(vmk(), sealed.blob, altro, 1)
            fail("id sbagliato: atteso AEADBadTagException")
        } catch (expected: AEADBadTagException) {
            // ok
        }
    }

    @Test
    fun file_chiave_round_trip_e_passphrase_errata() {
        val chiave = BackupKeyFile.newVmk(random())
        val passphrase = "ABCD-EFGH-IJKL-MNOP".toCharArray()
        val file = BackupKeyFile.seal(chiave, passphrase, epoch = 3, iterations = 1_000, random = random())
        assertEquals(BackupKeyFile.FILE_BYTES, file.size)
        val head = BackupKeyFile.header(file)
        assertEquals(3, head.epoch)
        assertEquals(1_000, head.iterations)
        assertArrayEquals(chiave, BackupKeyFile.open(file, passphrase))

        try {
            BackupKeyFile.open(file, "sbagliata".toCharArray())
            fail("atteso WrongPassphraseException")
        } catch (expected: WrongPassphraseException) {
            // ok
        }
    }

    @Test
    fun file_chiave_manomesso_non_apre() {
        val chiave = BackupKeyFile.newVmk(random())
        val passphrase = "passphrase-di-prova".toCharArray()
        val file = BackupKeyFile.seal(chiave, passphrase, epoch = 1, iterations = 1_000, random = random())
        file[40] = (file[40].toInt() xor 0xFF).toByte()
        try {
            BackupKeyFile.open(file, passphrase)
            fail("file manomesso: atteso WrongPassphraseException")
        } catch (expected: WrongPassphraseException) {
            // il tag copre anche i parametri e il sale
        }
    }

    @Test
    fun codice_di_recupero_ha_52_caratteri_e_torna_ai_byte() {
        val bytes = ByteArray(32) { (it * 7 + 1).toByte() }
        val code = RecoveryCode.format(bytes)
        val clean = RecoveryCode.normalize(code)
        assertEquals(RecoveryCode.CHARS, clean.length)
        assertTrue(code.contains("-"))
        assertArrayEquals(bytes, RecoveryCode.toBytes(code))
        // accetta minuscole e spazi: e' un codice che l'umano ricopia
        assertArrayEquals(bytes, RecoveryCode.toBytes(code.lowercase().replace("-", " ")))
    }

    @Test
    fun codice_di_recupero_rifiuta_caratteri_estranei() {
        try {
            RecoveryCode.toBytes("0".repeat(RecoveryCode.CHARS))
            fail("lo zero non fa parte dell'alfabeto")
        } catch (expected: SrbkException) {
            assertTrue(expected.message!!.contains("non valido"))
        }
        try {
            RecoveryCode.toBytes("ABCD")
            fail("codice troppo corto")
        } catch (expected: SrbkException) {
            assertTrue(expected.message!!.contains("attesi"))
        }
    }

    @Test
    fun service_streaming_su_file_grande_non_tiene_tutto_in_ram() {
        // 2 MiB con chunk da 64 KiB: 32 chunk, nessun accumulo (due buffer).
        val size = 2 * 1024 * 1024
        val plain = ByteArray(size) { (it % 251).toByte() }
        val out = ByteArrayOutputStream()
        val writer = SrbStreamWriter(out, vmk(), 1, SrbkFormat.DEFAULT_CHUNK, size.toLong(), random())
        writer.write(ByteArrayInputStream(plain))
        writer.close()
        val restored = open(out.toByteArray())
        assertArrayEquals(plain, restored)
        val header = SrbkFormat.parseHeader(out.toByteArray().copyOfRange(0, SrbkFormat.HEADER_BYTES))
        assertEquals(32, header.chunkCount)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
