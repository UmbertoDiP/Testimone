package com.genoma.shiftrecorder.data.backup

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * File chiave `SRBK`: la VMK (chiave vera del vault) avvolta da una chiave derivata
 * dalla passphrase di recupero. I parametri KDF stanno DENTRO il file, cosi' un giorno
 * si sa ancora come derivare la chiave.
 *
 * Layout: "SRBK" | versione | kdf | epoch | mCost | tCost | pCost | salt 16 | nonce 12 | ct 32 | tag 16.
 */
object BackupKeyFile {

    const val MAGIC = "SRBK"
    const val VERSION = 1
    const val KDF_PBKDF2 = 2
    const val SALT_BYTES = 16
    const val NONCE_BYTES = 12
    const val VMK_BYTES = 32
    const val TAG_BYTES = 16
    const val FILE_BYTES = 98
    const val DEFAULT_ITERATIONS = 600_000

    private const val AAD_INFO = "srbk/v1/keyfile"

    data class Header(
        val version: Int,
        val kdf: Int,
        val epoch: Int,
        val iterations: Int,
        val memoryKib: Int,
        val parallelism: Int,
        val salt: ByteArray,
    )

    fun newVmk(random: SecureRandom = SecureRandom()): ByteArray =
        ByteArray(VMK_BYTES).also { random.nextBytes(it) }

    /** Avvolge la VMK con la passphrase. Restituisce i byte del file chiave. */
    fun seal(
        vmk: ByteArray,
        passphrase: CharArray,
        epoch: Int,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom(),
    ): ByteArray {
        require(vmk.size == VMK_BYTES) { "VMK di $VMK_BYTES byte" }
        require(passphrase.isNotEmpty()) { "passphrase vuota" }
        require(iterations >= 1_000) { "iterazioni troppo basse" }
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
        val header = headerBytes(epoch, KDF_PBKDF2, iterations, 0, 1, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(derive(passphrase, salt, iterations), "AES"),
            GCMParameterSpec(128, nonce),
        )
        cipher.updateAAD(header)
        cipher.updateAAD(salt)
        cipher.updateAAD(AAD_INFO.toByteArray(Charsets.UTF_8))
        val wrapped = cipher.doFinal(vmk)
        return header + salt + nonce + wrapped
    }

    /** Legge l'header senza decifrare nulla (serve a sapere l'epoca e i parametri). */
    fun header(bytes: ByteArray): Header {
        if (bytes.size != FILE_BYTES) throw SrbkException("file chiave di ${bytes.size} byte, attesi $FILE_BYTES")
        val magic = String(bytes, 0, 4, Charsets.US_ASCII)
        if (magic != MAGIC) throw SrbkException("file chiave non riconosciuto")
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        buf.position(4)
        val version = buf.get().toInt() and 0xFF
        if (version != VERSION) throw SrbkException("versione file chiave $version non supportata")
        val kdf = buf.get().toInt() and 0xFF
        if (kdf != KDF_PBKDF2) throw SrbkException("KDF $kdf non supportato")
        val epoch = buf.int
        val iterations = buf.int
        val memoryKib = buf.int
        val parallelism = buf.int
        val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
        if (iterations < 1_000) throw SrbkException("iterazioni dichiarate non valide")
        return Header(version, kdf, epoch, iterations, memoryKib, parallelism, salt)
    }

    /** Apre il file chiave. AEAD fallito = passphrase errata (o file manomesso). */
    fun open(bytes: ByteArray, passphrase: CharArray): ByteArray {
        val head = header(bytes)
        val nonceOffset = 4 + 1 + 1 + 4 + 4 + 4 + 4 + SALT_BYTES
        val nonce = bytes.copyOfRange(nonceOffset, nonceOffset + NONCE_BYTES)
        val header = bytes.copyOfRange(0, 22)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(derive(passphrase, head.salt, head.iterations), "AES"),
            GCMParameterSpec(128, nonce),
        )
        cipher.updateAAD(header)
        cipher.updateAAD(head.salt)
        cipher.updateAAD(AAD_INFO.toByteArray(Charsets.UTF_8))
        val plain = try {
            cipher.doFinal(bytes, nonceOffset + NONCE_BYTES, bytes.size - nonceOffset - NONCE_BYTES)
        } catch (error: javax.crypto.AEADBadTagException) {
            throw WrongPassphraseException()
        }
        if (plain.size != VMK_BYTES) throw SrbkException("VMK di ${plain.size} byte, attesi $VMK_BYTES")
        return plain
    }

    private fun headerBytes(
        epoch: Int,
        kdf: Int,
        iterations: Int,
        memoryKib: Int,
        parallelism: Int,
        salt: ByteArray,
    ): ByteArray = ByteBuffer.allocate(22).order(ByteOrder.BIG_ENDIAN)
        .put(MAGIC.toByteArray(Charsets.US_ASCII))
        .put(VERSION.toByte())
        .put(kdf.toByte())
        .putInt(epoch)
        .putInt(iterations)
        .putInt(memoryKib)
        .putInt(parallelism)
        .array()

    private fun derive(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        // Il codice si accetta con o senza trattini: la chiave derivata deve essere la stessa.
        val normalized = RecoveryCode.normalize(String(passphrase)).toCharArray()
        val spec = PBEKeySpec(normalized, salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            normalized.fill('\u0000')
        }
    }
}

/** Passphrase errata: distinta da un file corrotto, cosi' la UI puo' dire cosa rifare. */
class WrongPassphraseException : Exception("passphrase errata")

/**
 * Codice di recupero: 32 byte in Base32 (52 caratteri), mostrato una volta sola.
 * Senza questo codice un backup cifrato e' una trappola: il telefono perso non si recupera.
 */
object RecoveryCode {

    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    const val CHARS = 52
    const val BYTES = 32
    const val GROUP = 4

    fun generate(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(BYTES).also { random.nextBytes(it) }
        return format(bytes)
    }

    /** 32 byte -> 52 caratteri (260 bit, ultimi 4 a zero). */
    fun format(bytes: ByteArray): String {
        require(bytes.size == BYTES) { "servono $BYTES byte" }
        val out = StringBuilder(CHARS + CHARS / GROUP)
        var buffer = 0
        var bits = 0
        for (byte in bytes) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                out.append(ALPHABET[(buffer ushr bits) and 0x1F])
            }
        }
        if (bits > 0) out.append(ALPHABET[(buffer shl (5 - bits)) and 0x1F])
        return group(out.toString())
    }

    /** Normalizza l'input umano: maiuscole, senza separatori, senza spazi. */
    fun normalize(text: String): String =
        text.uppercase().filter { it.isLetterOrDigit() }

    fun toBytes(text: String): ByteArray {
        val clean = normalize(text)
        if (clean.length != CHARS) throw SrbkException("codice di recupero di ${clean.length} caratteri, attesi $CHARS")
        val out = ByteArray(BYTES)
        var buffer = 0
        var bits = 0
        var index = 0
        for (char in clean) {
            val value = ALPHABET.indexOf(char)
            if (value < 0) throw SrbkException("carattere '$char' non valido nel codice di recupero")
            buffer = (buffer shl 5) or value
            bits += 5
            if (bits >= 8) {
                bits -= 8
                if (index < BYTES) out[index++] = ((buffer ushr bits) and 0xFF).toByte()
            }
        }
        if (index != BYTES) throw SrbkException("codice di recupero incompleto")
        return out
    }

    /** Raggruppa in blocchi leggibili: ABCD-EFGH-... */
    fun group(clean: String): String =
        clean.chunked(GROUP).joinToString("-")
}
