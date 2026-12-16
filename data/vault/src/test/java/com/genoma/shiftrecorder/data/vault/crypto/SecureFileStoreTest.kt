package com.genoma.shiftrecorder.data.vault.crypto

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class SecureFileStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryMasterKeyProvider(
        private val masterKeyBytes: ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) },
    ) : SecureFileStore.MasterKeyProvider {
        private val rng = SecureRandom()

        override fun wrapKey(rawDek: ByteArray): SecureFileStore.WrappedKey {
            val iv = ByteArray(12).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(masterKeyBytes, "AES"), GCMParameterSpec(128, iv))
            return SecureFileStore.WrappedKey(iv = iv, ciphertext = cipher.doFinal(rawDek))
        }

        override fun unwrapKey(wrapped: SecureFileStore.WrappedKey): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(masterKeyBytes, "AES"),
                GCMParameterSpec(128, wrapped.iv),
            )
            return cipher.doFinal(wrapped.ciphertext)
        }
    }

    @Before
    fun setUp() {
        SecureFileStore.setMasterKeyProviderForTesting(InMemoryMasterKeyProvider())
    }

    @After
    fun tearDown() {
        SecureFileStore.setMasterKeyProviderForTesting(null)
    }

    @Test
    fun `file cifrato non contiene plaintext su disco e non e leggibile senza chiave`() {
        val plaintext = "RIFF....WAVEfmt audio riservato chiamata 2026-12-04".repeat(64).toByteArray(Charsets.UTF_8)
        val expectedSha = sha256(plaintext)
        val audioFile = tempFolder.newFile("call_001.m4a").apply { writeBytes(plaintext) }

        SecureFileStore.encryptInPlace(audioFile, expectedSha)

        // 1. Il file su disco non deve contenere i byte in chiaro
        val diskBytes = audioFile.readBytes()
        assertFalse(
            "I byte su disco non devono corrispondere al plaintext",
            diskBytes.contentEquals(plaintext),
        )
        assertFalse(
            "Stringa in chiaro non deve comparire nel ciphertext",
            diskBytes.toString(Charsets.ISO_8859_1).contains("RIFF....WAVE"),
        )
        assertTrue("Deve esistere il sidecar .enc", SecureFileStore.sidecarFor(audioFile).exists())

        // 2. Senza la master key corretta la lettura deve fallire (AEADBadTagException / IOException)
        SecureFileStore.setMasterKeyProviderForTesting(InMemoryMasterKeyProvider())
        assertThrows(Exception::class.java) {
            SecureFileStore.readDecryptedBytes(audioFile)
        }
    }

    @Test
    fun `decifratura streaming in memoria restituisce byte identici e SHA-256 invariato`() {
        val original = ByteArray(128 * 1024 + 37).also { SecureRandom().nextBytes(it) }
        val expectedSha = sha256(original)
        val mediaFile = tempFolder.newFile("PTT-20261204-WA0001.opus").apply { writeBytes(original) }

        SecureFileStore.encryptInPlace(mediaFile, expectedSha)

        // Verifica SHA-256 sul plaintext decifrato in streaming
        val postMigrationSha = SecureFileStore.sha256Plaintext(mediaFile)
        assertEquals(expectedSha, postMigrationSha)
        assertEquals(original.size.toLong(), SecureFileStore.plaintextLength(mediaFile))

        // Verifica lettura completa in memoria senza creazione di file temporanei
        val beforeCount = tempFolder.root.listFiles()?.size ?: 0
        val decrypted = SecureFileStore.readDecryptedBytes(mediaFile)
        val afterCount = tempFolder.root.listFiles()?.size ?: 0

        assertArrayEquals(original, decrypted)
        assertEquals("Nessun file temporaneo deve essere creato su disco", beforeCount, afterCount)
    }

    @Test
    fun `migrazione idempotente e rollback sicuro su file non decifrabile`() {
        val p1 = "Messaggio vocal 1".toByteArray()
        val p2 = "Messaggio vocal 2".toByteArray()
        val f1 = tempFolder.newFile("rec1.m4a").apply { writeBytes(p1) }
        val f2 = tempFolder.newFile("rec2.m4a").apply { writeBytes(p2) }
        val missing = File(tempFolder.root, "non_esiste.m4a")

        val entries = listOf(
            f1 to sha256(p1),
            f2 to sha256(p2),
            missing to "0000",
        )

        // Prima esecuzione: migra f1 e f2
        val firstRun = SecureFileStore.migrateFiles(entries)
        assertEquals(2, firstRun.migrated)
        assertEquals(0, firstRun.alreadyEncrypted)
        assertEquals(1, firstRun.skippedMissing)
        assertEquals(0, firstRun.rolledBack)

        // Seconda esecuzione: idempotente, non ricifra
        val secondRun = SecureFileStore.migrateFiles(entries)
        assertEquals(0, secondRun.migrated)
        assertEquals(2, secondRun.alreadyEncrypted)
        assertEquals(1, secondRun.skippedMissing)
        assertEquals(0, secondRun.rolledBack)

        // Simula cambio/perdita Master Key -> rollback sicuro senza distruggere il ciphertext
        SecureFileStore.setMasterKeyProviderForTesting(InMemoryMasterKeyProvider())
        val brokenRun = SecureFileStore.migrateFiles(listOf(f1 to sha256(p1)))
        assertEquals(0, brokenRun.migrated)
        assertEquals(1, brokenRun.rolledBack)
        assertTrue("Il file cifrato non deve essere cancellato in caso di rollback", f1.exists())
        assertTrue("Il sidecar deve essere preservato se il file e' gia' cifrato", SecureFileStore.sidecarFor(f1).exists())
    }

    @Test
    fun `file grande usa il formato a blocchi e torna identico`() {
        val original = ByteArray(33 * 1024 * 1024 + 123).also { SecureRandom().nextBytes(it) }
        val expectedSha = sha256(original)
        val file = tempFolder.newFile("ambient_301mb.m4a").apply { writeBytes(original) }

        val envelope = SecureFileStore.encryptInPlace(file, expectedSha)

        assertEquals("Formato a blocchi", 2, envelope.version.toInt())
        assertTrue("Dimensione blocco valorizzata", envelope.chunkSizeBytes > 0)
        assertEquals(expectedSha, SecureFileStore.sha256Plaintext(file))
        assertEquals(original.size.toLong(), SecureFileStore.plaintextLength(file))
        assertArrayEquals(original, SecureFileStore.readDecryptedBytes(file))
    }

    @Test
    fun `blocco manomesso non decifra`() {
        val original = ByteArray(33 * 1024 * 1024 + 7).also { SecureRandom().nextBytes(it) }
        val file = tempFolder.newFile("manomesso.m4a").apply { writeBytes(original) }
        SecureFileStore.encryptInPlace(file, sha256(original))

        java.io.RandomAccessFile(file, "rw").use { raf ->
            raf.seek(raf.length() / 2)
            val value = raf.read()
            raf.seek(raf.length() / 2)
            raf.write(value xor 0x01)
        }

        assertThrows(IOException::class.java) { SecureFileStore.readDecryptedBytes(file) }
    }

    @Test
    fun `blocco finale mancante non decifra`() {
        val original = ByteArray(33 * 1024 * 1024 + 7).also { SecureRandom().nextBytes(it) }
        val file = tempFolder.newFile("troncato.m4a").apply { writeBytes(original) }
        SecureFileStore.encryptInPlace(file, sha256(original))

        val length = file.length()
        java.io.RandomAccessFile(file, "rw").use { it.setLength(length - 8) }

        assertThrows(IOException::class.java) { SecureFileStore.readDecryptedBytes(file) }
    }

    private fun sha256(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(data)
            .joinToString("") { "%02x".format(it) }
}
