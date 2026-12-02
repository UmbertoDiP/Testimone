package com.genoma.shiftrecorder.data.backup

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Formato SRB1: cifrario a chunk per il backup cloud.
 *
 * Difetto che evita: il bit "last" nel nonce rende visibile un troncamento.
 * Se qualcuno taglia la coda del file, l'ultimo chunk non ha il bit e la decifra fallisce.
 * L'header e' AAD, quindi non si puo' cambiare epoca o dimensione senza rompere il tag.
 *
 * Riferimenti: docs/loot/backup-cifrato.md (Tink per il flusso, Kopia per la chiave per chunk).
 */
object SrbkFormat {

    const val MAGIC = "SRB1"
    const val VERSION = 1
    const val HEADER_BYTES = 40
    const val NONCE_PREFIX_BYTES = 7
    const val NONCE_BYTES = 12
    const val TAG_BYTES = 16
    const val DEFAULT_CHUNK = 64 * 1024
    const val MAX_CHUNK = 1024 * 1024
    const val FLAG_SIZE_KNOWN = 0x01

    private const val STREAM_INFO = "srbk/v1/stream"
    private const val CHUNK_INFO = "srbk/v1/chunk"

    /** Header letto da un container, gia' validato (magic, versione, CRC, limiti). */
    data class Header(
        val flags: Int,
        val epoch: Int,
        val chunkSize: Int,
        val plaintextSize: Long,
        val noncePrefix: ByteArray,
        val chunkCount: Int,
    ) {
        val sizeKnown: Boolean get() = flags and FLAG_SIZE_KNOWN != 0
    }

    /** Chiave del flusso: dipende solo dalla VMK e dall'epoca. */
    fun streamKey(vmk: ByteArray, epoch: Int): ByteArray =
        hmac(vmk, STREAM_INFO.toByteArray(Charsets.UTF_8), be32(epoch))

    /** Chiave per chunk: dipende dal contenuto, quindi mai riusata (modello Kopia). */
    fun chunkKey(vmk: ByteArray, chunkId: String, epoch: Int): ByteArray =
        hmac(vmk, chunkId.toByteArray(Charsets.UTF_8), be32(epoch))

    fun be32(value: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(value).array()

    fun be64(value: Long): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(value).array()

    fun chunkId(plain: ByteArray, offset: Int, length: Int): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(plain.copyOfRange(offset, offset + length))
        return base64Url(digest)
    }

    fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun base64UrlDecode(text: String): ByteArray = Base64.getUrlDecoder().decode(text)

    /** Costruisce l'header di 40 byte con CRC di protezione (non di sicurezza: l'AEAD fa il resto). */
    fun header(
        epoch: Int,
        chunkSize: Int,
        plaintextSize: Long,
        chunkCount: Int,
        noncePrefix: ByteArray,
    ): ByteArray {
        require(noncePrefix.size == NONCE_PREFIX_BYTES) { "nonce prefix di ${NONCE_PREFIX_BYTES} byte" }
        require(chunkSize in 1..MAX_CHUNK) { "chunkSize fuori intervallo" }
        val out = ByteArray(HEADER_BYTES)
        val buf = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        buf.put(MAGIC.toByteArray(Charsets.US_ASCII))
        buf.put(VERSION.toByte())
        buf.put(if (plaintextSize >= 0) FLAG_SIZE_KNOWN.toByte() else 0)
        buf.putShort(0)
        buf.putInt(epoch)
        buf.putInt(chunkSize)
        buf.putLong(if (plaintextSize >= 0) plaintextSize else 0L)
        buf.put(noncePrefix)
        buf.put(0)
        buf.putInt(chunkCount)
        buf.putInt(crc32(out, HEADER_BYTES - 4).toInt())
        return out
    }

    /** Legge e valida un header. Lancia [SrbkException] se non e' un container SRB1 integro. */
    fun parseHeader(header: ByteArray): Header {
        if (header.size != HEADER_BYTES) throw SrbkException("header di ${header.size} byte, attesi $HEADER_BYTES")
        val magic = String(header, 0, 4, Charsets.US_ASCII)
        if (magic != MAGIC) throw SrbkException("magic '$magic' non riconosciuto")
        val version = header[4].toInt() and 0xFF
        if (version != VERSION) throw SrbkException("versione $version non supportata")
        val expectedCrc = crc32(header, HEADER_BYTES - 4).toInt()
        val storedCrc = ByteBuffer.wrap(header, HEADER_BYTES - 4, 4).order(ByteOrder.BIG_ENDIAN).int
        if (expectedCrc != storedCrc) throw SrbkException("header corrotto (CRC)")

        val buf = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        buf.position(5)
        val flags = buf.get().toInt() and 0xFF
        buf.getShort()
        val epoch = buf.int
        val chunkSize = buf.int
        val plaintextSize = buf.long
        val prefix = ByteArray(NONCE_PREFIX_BYTES).also { buf.get(it) }
        buf.get()
        val chunkCount = buf.int
        if (chunkSize !in 1..MAX_CHUNK) throw SrbkException("chunkSize $chunkSize fuori intervallo")
        return Header(flags, epoch, chunkSize, plaintextSize, prefix, chunkCount)
    }

    fun crc32(bytes: ByteArray, length: Int): Long =
        CRC32().apply { update(bytes, 0, length) }.value

    /** Nonce del chunk i-esimo: prefisso(7) + indice(4 BE) + last(1). */
    fun nonce(prefix: ByteArray, index: Int, last: Boolean): ByteArray =
        ByteBuffer.allocate(NONCE_BYTES).order(ByteOrder.BIG_ENDIAN)
            .put(prefix).putInt(index).put(if (last) 1 else 0).array()

    fun lastFlag(nonce: ByteArray): Boolean = nonce[NONCE_BYTES - 1].toInt() == 1

    /** Sigilla un chunk con chiave derivata dal suo contenuto. Il risultato e' nonce || ciphertext || tag. */
    fun sealChunk(
        vmk: ByteArray,
        plain: ByteArray,
        offset: Int,
        length: Int,
        epoch: Int,
        random: SecureRandom,
    ): SealedChunk {
        val id = chunkId(plain, offset, length)
        val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(chunkKey(vmk, id, epoch), "AES"),
            GCMParameterSpec(128, nonce),
        )
        cipher.updateAAD(id.toByteArray(Charsets.UTF_8))
        cipher.updateAAD(be32(epoch))
        cipher.updateAAD(CHUNK_INFO.toByteArray(Charsets.UTF_8))
        val body = cipher.doFinal(plain, offset, length)
        return SealedChunk(id, nonce + body)
    }

    /** Apre un chunk e verifica che il contenuto corrisponda al suo id. */
    fun openChunk(vmk: ByteArray, blob: ByteArray, id: String, epoch: Int): ByteArray {
        if (blob.size < NONCE_BYTES + TAG_BYTES) throw SrbkException("chunk troppo corto")
        val nonce = blob.copyOfRange(0, NONCE_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(chunkKey(vmk, id, epoch), "AES"),
            GCMParameterSpec(128, nonce),
        )
        cipher.updateAAD(id.toByteArray(Charsets.UTF_8))
        cipher.updateAAD(be32(epoch))
        cipher.updateAAD(CHUNK_INFO.toByteArray(Charsets.UTF_8))
        val plain = cipher.doFinal(blob, NONCE_BYTES, blob.size - NONCE_BYTES)
        val actual = base64Url(MessageDigest.getInstance("SHA-256").digest(plain))
        if (actual != id) throw SrbkException("chunkId non corrisponde al contenuto")
        return plain
    }

    private fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        parts.forEach { mac.update(it) }
        return mac.doFinal()
    }
}

data class SealedChunk(val id: String, val blob: ByteArray)

/** Errore di formato o di integrita' del backup (non e' un errore di rete). */
class SrbkException(message: String) : Exception(message)
