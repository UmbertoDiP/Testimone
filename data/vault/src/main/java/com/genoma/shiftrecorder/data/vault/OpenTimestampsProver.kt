package com.genoma.shiftrecorder.data.vault

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/**
 * Client e verificatore locale OpenTimestamps (OTS) zero-dipendenze esterne.
 *
 * Protocollo OpenTimestamps:
 * - Invio digest SHA-256 (32 byte grezzi, zero contenuto/PII) via HTTP POST `application/x-www-form-urlencoded`
 *   a uno o piu' calendari pubblici (`https://a.pool.opentimestamps.org/digest`, ecc.).
 * - Il calendario restituisce i passi di commitment (opcodes OTS + attestazione pending/bitcoin) che,
 *   uniti all'header magico OTS (`\x00OpenTimestamps\x00\x00Proof\x00\xbf\x89\xe2\xe8\x84\xe8\x92\x94`),
 *   al tag op hash (`0x08` = SHA-256) e al digest da 32 byte, formano un file `.ots` standard.
 * - Se il servizio pubblico non risponde o va in timeout, il proof resta opzionale e l'export non si blocca.
 */
object OpenTimestampsProver {

    val DEFAULT_CALENDARS: List<String> = listOf(
        "https://a.pool.opentimestamps.org/digest",
        "https://b.pool.opentimestamps.org/digest",
        "https://finney.calendar.eternitywall.com/digest",
    )

    // Magic header binario standard OpenTimestamps (31 byte)
    val HEADER_MAGIC: ByteArray = byteArrayOf(
        0x00, 0x4f, 0x70, 0x65, 0x6e, 0x54, 0x69, 0x6d, 0x65, 0x73, 0x74, 0x61, 0x6d, 0x70, 0x73,
        0x00, 0x00, 0x50, 0x72, 0x6f, 0x6f, 0x66, 0x00,
        0xbf.toByte(), 0x89.toByte(), 0xe2.toByte(), 0xe8.toByte(),
        0x84.toByte(), 0xe8.toByte(), 0x92.toByte(), 0x94.toByte(),
    )

    const val HASH_OP_SHA256: Byte = 0x08
    private const val OP_APPEND: Byte = 0xf0.toByte()
    private const val OP_PREPEND: Byte = 0xf1.toByte()
    private const val OP_SHA256: Byte = 0x08
    private const val OP_RIPEMD160: Byte = 0x03
    private const val OP_SHA1: Byte = 0x02
    private const val OP_KECCAK256: Byte = 0x67
    private const val OP_ATTESTATION: Byte = 0x00
    private const val OP_FORK: Byte = 0xff.toByte()

    private val BITCOIN_ATTESTATION_TAG: ByteArray = byteArrayOf(
        0x05, 0x88.toByte(), 0x96.toByte(), 0x0d, 0x73, 0xd7.toByte(), 0x19, 0x01,
    )
    private val PENDING_ATTESTATION_TAG: ByteArray = byteArrayOf(
        0x83.toByte(), 0xdf.toByte(), 0xe3.toByte(), 0x0d, 0x2e, 0xf9.toByte(), 0x0c, 0x8e.toByte(),
    )

    data class StampResult(
        val ok: Boolean,
        val digestHex: String,
        val otsBytes: ByteArray? = null,
        val calendarUrl: String? = null,
        val status: String,
        val reason: String? = null,
    )

    data class OfflineVerifyResult(
        val ok: Boolean,
        val digestHex: String? = null,
        val attestationType: String? = null,
        val calendarUri: String? = null,
        val bitcoinBlockHeight: Long? = null,
        val merkleRootHex: String? = null,
        val reason: String? = null,
    )

    fun sha256Bytes(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    fun sha256Hex(data: ByteArray): String =
        sha256Bytes(data).joinToString("") { "%02x".format(Locale.US, it) }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim().lowercase(Locale.US)
        require(clean.length % 2 == 0 && clean.all { it in '0'..'9' || it in 'a'..'f' }) {
            "Digest esadecimale non valido"
        }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    /**
     * Costruisce i byte completi di un file `.ots` v1 da digest SHA-256 (32 byte) e payload del calendario.
     */
    fun buildOtsProof(digest32: ByteArray, calendarResponse: ByteArray): ByteArray {
        require(digest32.size == 32) { "SHA-256 digest deve essere di 32 byte" }
        require(calendarResponse.isNotEmpty()) { "Risposta calendario OTS vuota" }
        val out = ByteArrayOutputStream(HEADER_MAGIC.size + 2 + 32 + calendarResponse.size)
        out.write(HEADER_MAGIC)
        out.write(0x01) // Versione formato OTS = 1
        out.write(HASH_OP_SHA256.toInt())
        out.write(digest32)
        out.write(calendarResponse)
        return out.toByteArray()
    }

    /**
     * Richiede il timestamp pubblico inviando SOLO i 32 byte del digest SHA-256.
     * Nessun contenuto o dato personale lascia il dispositivo.
     * In caso di rete assente, timeout o errore HTTP restituisce `ok = false` senza lanciare eccezioni.
     */
    fun stamp(
        manifestBytes: ByteArray,
        calendars: List<String> = DEFAULT_CALENDARS,
        timeoutMs: Int = 4000,
        transport: ((calendarUrl: String, digest32: ByteArray) -> ByteArray?)? = null,
    ): StampResult {
        val digest32 = sha256Bytes(manifestBytes)
        val digestHex = digest32.joinToString("") { "%02x".format(Locale.US, it) }
        if (calendars.isEmpty()) {
            return StampResult(
                ok = false,
                digestHex = digestHex,
                status = "disabled",
                reason = "nessun calendario OTS configurato",
            )
        }
        var lastError: String? = null
        for (cal in calendars) {
            try {
                val rawResp = if (transport != null) {
                    transport(cal, digest32)
                } else {
                    postDigestHttp(cal, digest32, timeoutMs)
                }
                if (rawResp == null || rawResp.isEmpty()) {
                    lastError = "risposta vuota da $cal"
                    continue
                }
                val ots = buildOtsProof(digest32, rawResp)
                val verified = verifyOffline(ots, manifestBytes)
                if (!verified.ok) {
                    lastError = "proof non valido da $cal: ${verified.reason}"
                    continue
                }
                return StampResult(
                    ok = true,
                    digestHex = digestHex,
                    otsBytes = ots,
                    calendarUrl = cal,
                    status = verified.attestationType ?: "pending",
                )
            } catch (t: Throwable) {
                lastError = "${t.javaClass.simpleName}: ${t.message ?: "errore"}"
            }
        }
        return StampResult(
            ok = false,
            digestHex = digestHex,
            status = "unavailable",
            reason = lastError ?: "calendari OTS non raggiungibili",
        )
    }

    private fun postDigestHttp(calendarUrl: String, digest32: ByteArray, timeoutMs: Int): ByteArray? {
        val conn = (URL(calendarUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            doOutput = true
            useCaches = false
            setRequestProperty("Accept", "application/vnd.opentimestamps.v1")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("User-Agent", "ShiftRecorder-OTS/1.0")
        }
        return try {
            conn.outputStream.use { it.write(digest32) }
            val code = conn.responseCode
            if (code !in 200..299) return null
            conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Verifica completamente OFFLINE di un file `.ots` rispetto ai byte del manifest (o al suo digest).
     * Controlla magic header, versione, algoritmo SHA-256, corrispondenza del digest ed esegue
     * l'albero delle operazioni crittografiche fino all'attestazione (Pending o BitcoinBlockHeader).
     */
    fun verifyOffline(otsBytes: ByteArray, manifestBytes: ByteArray): OfflineVerifyResult {
        val expectedDigest = sha256Bytes(manifestBytes)
        return verifyOfflineDigest(otsBytes, expectedDigest)
    }

    fun verifyOfflineDigest(otsBytes: ByteArray, expectedDigest32: ByteArray): OfflineVerifyResult {
        if (expectedDigest32.size != 32) {
            return OfflineVerifyResult(ok = false, reason = "digest atteso non di 32 byte")
        }
        val expectedHex = expectedDigest32.joinToString("") { "%02x".format(Locale.US, it) }
        val minLen = HEADER_MAGIC.size + 2 + 32 + 1
        if (otsBytes.size < minLen) {
            return OfflineVerifyResult(ok = false, digestHex = expectedHex, reason = "file .ots troppo corto")
        }
        for (i in HEADER_MAGIC.indices) {
            if (otsBytes[i] != HEADER_MAGIC[i]) {
                return OfflineVerifyResult(ok = false, digestHex = expectedHex, reason = "header magico OTS non valido")
            }
        }
        var pos = HEADER_MAGIC.size
        val version = otsBytes[pos++].toInt() and 0xff
        if (version != 1) {
            return OfflineVerifyResult(ok = false, digestHex = expectedHex, reason = "versione OTS non supportata: $version")
        }
        val hashOp = otsBytes[pos++]
        if (hashOp != HASH_OP_SHA256) {
            return OfflineVerifyResult(ok = false, digestHex = expectedHex, reason = "hash op OTS non SHA-256")
        }
        val embeddedDigest = otsBytes.copyOfRange(pos, pos + 32)
        pos += 32
        val embeddedHex = embeddedDigest.joinToString("") { "%02x".format(Locale.US, it) }
        if (!embeddedDigest.contentEquals(expectedDigest32)) {
            return OfflineVerifyResult(
                ok = false,
                digestHex = embeddedHex,
                reason = "digest nel proof ($embeddedHex) diverso dal manifest ($expectedHex)",
            )
        }
        return try {
            val branchResult = walkTimestampOps(otsBytes, pos, embeddedDigest)
            branchResult.copy(digestHex = embeddedHex)
        } catch (e: Exception) {
            OfflineVerifyResult(ok = false, digestHex = embeddedHex, reason = e.message ?: "parse OTS fallito")
        }
    }

    private fun readVarUint(buf: ByteArray, offsetRef: IntArray): Long {
        var value = 0L
        var shift = 0
        while (true) {
            if (offsetRef[0] >= buf.size) throw IllegalArgumentException("varuint troncato")
            val b = buf[offsetRef[0]++].toInt() and 0xff
            value = value or ((b and 0x7f).toLong() shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
            if (shift > 56) throw IllegalArgumentException("varuint overflow")
        }
        return value
    }

    private fun readVarBytes(buf: ByteArray, offsetRef: IntArray): ByteArray {
        val len = readVarUint(buf, offsetRef).toInt()
        if (len < 0 || offsetRef[0] + len > buf.size) {
            throw IllegalArgumentException("payload OTS fuori limite")
        }
        val out = buf.copyOfRange(offsetRef[0], offsetRef[0] + len)
        offsetRef[0] += len
        return out
    }

    private fun walkTimestampOps(buf: ByteArray, startOffset: Int, initialMsg: ByteArray): OfflineVerifyResult {
        val off = intArrayOf(startOffset)
        var current = initialMsg
        while (off[0] < buf.size) {
            val op = buf[off[0]++]
            when (op) {
                OP_FORK -> {
                    val sub = walkTimestampOps(buf, off[0], current)
                    if (sub.ok) return sub
                    throw IllegalArgumentException(sub.reason ?: "ramo OTS non valido")
                }
                OP_APPEND -> {
                    val arg = readVarBytes(buf, off)
                    current = current + arg
                }
                OP_PREPEND -> {
                    val arg = readVarBytes(buf, off)
                    current = arg + current
                }
                OP_SHA256 -> {
                    current = MessageDigest.getInstance("SHA-256").digest(current)
                }
                OP_SHA1 -> {
                    current = MessageDigest.getInstance("SHA-1").digest(current)
                }
                OP_RIPEMD160 -> {
                    throw IllegalArgumentException("RIPEMD160 non disponibile nella JCA standard senza provider esterno")
                }
                OP_KECCAK256 -> {
                    throw IllegalArgumentException("KECCAK256 non disponibile nella JCA standard")
                }
                OP_ATTESTATION -> {
                    if (off[0] + 8 > buf.size) throw IllegalArgumentException("tag attestazione troncato")
                    val tag = buf.copyOfRange(off[0], off[0] + 8)
                    off[0] += 8
                    val payload = readVarBytes(buf, off)
                    val merkleHex = current.joinToString("") { "%02x".format(Locale.US, it) }
                    if (tag.contentEquals(PENDING_ATTESTATION_TAG)) {
                        // Il payload dell'attestazione e' gia' la stringa URI (varbytes letta sopra).
                        val uri = String(payload, Charsets.UTF_8)
                        return OfflineVerifyResult(
                            ok = true,
                            attestationType = "pending",
                            calendarUri = uri,
                            merkleRootHex = merkleHex,
                        )
                    }
                    if (tag.contentEquals(BITCOIN_ATTESTATION_TAG)) {
                        val heightOff = intArrayOf(0)
                        val height = readVarUint(payload, heightOff)
                        return OfflineVerifyResult(
                            ok = true,
                            attestationType = "bitcoin",
                            bitcoinBlockHeight = height,
                            merkleRootHex = merkleHex,
                        )
                    }
                    return OfflineVerifyResult(
                        ok = true,
                        attestationType = "unknown_attestation",
                        merkleRootHex = merkleHex,
                    )
                }
                else -> throw IllegalArgumentException("opcode OTS sconosciuto: 0x%02x".format(Locale.US, op))
            }
        }
        throw IllegalArgumentException("nessuna attestazione raggiunta nel proof OTS")
    }

    fun verificationReadme(
        manifestEntry: String = "manifest.json",
        otsEntry: String = "manifest.json.ots",
        digestHex: String,
        status: String,
        calendarUrl: String? = null,
    ): String = buildString {
        appendLine("VERIFICA CRIPTOGRAFICA OPENTIMESTAMPS (OFFLINE / PUBBLICA)")
        appendLine("========================================================")
        appendLine()
        appendLine("1. Impronta SHA-256 di $manifestEntry:")
        appendLine("   $digestHex")
        appendLine()
        appendLine("2. Stato timestamp al momento dell'export: $status")
        if (!calendarUrl.isNullOrBlank()) {
            appendLine("   Calendario pubblico interrogato (solo digest 32 byte, zero PII): $calendarUrl")
        }
        appendLine()
        appendLine("3. Verifica locale SHA-256 (senza rete):")
        appendLine("   - Linux/macOS: sha256sum $manifestEntry")
        appendLine("   - Windows:     certutil -hashfile $manifestEntry SHA256")
        appendLine("   L'hash deve coincidere al 100% con il valore al punto 1.")
        appendLine()
        appendLine("4. Verifica prova OpenTimestamps ($otsEntry):")
        appendLine("   - CLI ufficiale: ots verify $otsEntry")
        appendLine("   - Aggiornamento attestazione Bitcoin (se 'pending'): ots upgrade $otsEntry")
        appendLine("   - Verifica web (solo hash locale nel browser): https://opentimestamps.org")
        appendLine()
        appendLine("5. Privacy / Zero-Knowledge:")
        appendLine("   Nessun contenuto audio, messaggio, contatto o metadato personale viene mai inviato")
        appendLine("   ai server OpenTimestamps: viene trasmesso esclusivamente il digest SHA-256 (32 byte).")
    }
}
