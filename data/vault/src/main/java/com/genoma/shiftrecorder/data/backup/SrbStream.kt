package com.genoma.shiftrecorder.data.backup

import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Scrive un container SRB1 in streaming con due buffer di chunkSize.
 *
 * Difetto che evita: senza il buffer "in attesa" non si sa quale chunk e' l'ultimo.
 * Il picco di RAM e' 2 * chunkSize, indipendente dalla dimensione del file.
 */
class SrbStreamWriter(
    private val out: OutputStream,
    vmk: ByteArray,
    private val epoch: Int,
    private val chunkSize: Int = SrbkFormat.DEFAULT_CHUNK,
    plaintextSize: Long = -1L,
    random: SecureRandom = SecureRandom(),
) {
    private val streamKey = SrbkFormat.streamKey(vmk, epoch)
    private val prefix = ByteArray(SrbkFormat.NONCE_PREFIX_BYTES).also { random.nextBytes(it) }
    private val header = SrbkFormat.header(epoch, chunkSize, plaintextSize, declaredChunks(plaintextSize), prefix)

    private var current = ByteArray(chunkSize)
    private var used = 0
    private var pending = ByteArray(chunkSize)
    private var pendingUsed = -1
    private var index = 0
    private var written = 0L
    private var closed = false
    private val chunkIds = ArrayList<String>()

    /** Impronte dei chunk in chiaro, per il manifest (stesso identificatore del formato SRB1). */
    fun chunkIds(): List<String> = chunkIds.toList()

    init {
        out.write(header)
    }

    private fun declaredChunks(size: Long): Int = when {
        size > 0 -> ((size + chunkSize - 1) / chunkSize).toInt()
        size == 0L -> 1
        else -> 0
    }

    /** Consuma lo stream e restituisce i byte in chiaro scritti. */
    fun write(source: InputStream): Long {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = source.read(buffer)
            if (read <= 0) break
            var offset = 0
            while (offset < read) {
                val take = minOf(read - offset, chunkSize - used)
                System.arraycopy(buffer, offset, current, used, take)
                used += take
                offset += take
                written += take
                if (used == chunkSize) rotate()
            }
        }
        return written
    }

    /**
     * Chiude il flusso scrivendo l'ultimo chunk con il bit "last".
     * Chiamabile una sola volta; un file vuoto produce comunque un chunk.
     */
    fun close() {
        if (closed) return
        closed = true
        if (pendingUsed < 0) {
            emit(current, used, last = true)
        } else if (used == 0) {
            // Dimensione multipla esatta del chunk: l'ultimo pieno e' in attesa.
            emit(pending, pendingUsed, last = true)
        } else {
            emit(pending, pendingUsed, last = false)
            emit(current, used, last = true)
        }
        out.flush()
    }

    /** Il chunk corrente e' pieno: quello in attesa e' definitivamente non ultimo. */
    private fun rotate() {
        if (pendingUsed >= 0) {
            emit(pending, pendingUsed, last = false)
        }
        val swap = pending
        pending = current
        current = swap
        pendingUsed = used
        used = 0
    }

    private fun emit(buffer: ByteArray, length: Int, last: Boolean) {
        chunkIds += SrbkFormat.chunkId(buffer, 0, length)
        val nonce = SrbkFormat.nonce(prefix, index, last)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(streamKey, "AES"),
            GCMParameterSpec(128, nonce),
        )
        cipher.updateAAD(header)
        out.write(cipher.doFinal(buffer, 0, length))
        index++
    }
}

/**
 * Legge un container SRB1 e restituisce il plaintext.
 *
 * Tiene al massimo due chunk in RAM: uno in decifra e uno in attesa di sapere
 * se e' l'ultimo. Un file troncato (ultimo chunk senza bit "last") non passa.
 */
class SrbStreamReader(
    private val input: InputStream,
    private val vmk: ByteArray,
) {

    val header: SrbkFormat.Header
    private val headerBytes: ByteArray

    init {
        val raw = ByteArray(SrbkFormat.HEADER_BYTES)
        readFully(raw, raw.size)
        header = SrbkFormat.parseHeader(raw)
        headerBytes = raw
    }

    /** Decifra tutto il flusso su [out] e restituisce i byte prodotti. */
    fun copyTo(out: OutputStream): Long {
        var total = 0L
        var blob = readChunk()
        var index = 0
        while (blob != null) {
            val next = readChunk()
            val last = next == null
            val plain = open(blob, index, last)
            out.write(plain)
            total += plain.size
            blob = next
            index++
        }
        if (header.chunkCount > 0 && index != header.chunkCount) {
            throw SrbkException("chunk letti $index, attesi ${header.chunkCount}")
        }
        if (header.sizeKnown && total != header.plaintextSize) {
            throw SrbkException("plaintext $total byte, attesi ${header.plaintextSize}")
        }
        return total
    }

    private fun open(blob: ByteArray, index: Int, last: Boolean): ByteArray {
        if (blob.size < SrbkFormat.TAG_BYTES) throw SrbkException("chunk $index troppo corto")
        val nonce = SrbkFormat.nonce(header.noncePrefix, index, last)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(SrbkFormat.streamKey(vmk, header.epoch), "AES"),
            GCMParameterSpec(128, nonce),
        )
        cipher.updateAAD(headerBytes)
        return cipher.doFinal(blob, 0, blob.size)
    }

    /** Un chunk alla volta; null a fine flusso. */
    private fun readChunk(): ByteArray? {
        val capacity = header.chunkSize + SrbkFormat.TAG_BYTES
        val buffer = ByteArray(capacity)
        var filled = 0
        while (filled < capacity) {
            val read = input.read(buffer, filled, capacity - filled)
            if (read <= 0) break
            filled += read
        }
        if (filled == 0) return null
        if (filled < SrbkFormat.TAG_BYTES) throw SrbkException("chunk troncato ($filled byte)")
        return buffer.copyOf(filled)
    }

    private fun readFully(buffer: ByteArray, length: Int) {
        var filled = 0
        while (filled < length) {
            val read = input.read(buffer, filled, length - filled)
            if (read <= 0) throw SrbkException("header incompleto ($filled/$length byte)")
            filled += read
        }
    }
}
