package com.genoma.shiftrecorder.data.vault.crypto

import android.os.Build
import android.os.ParcelFileDescriptor
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Gestore crittografico at-rest per i file del vault (audio chiamate, media WhatsApp, documenti).
 *
 * Architettura:
 * - Ogni file ha una DEK (Data Encryption Key) casuale a 256-bit (AES-256).
 * - La DEK e' avvolta (wrapped) con una Master Key AES-256-GCM custodita nell'Android Keystore
 *   (non esportabile dall'hardware TEE/StrongBox ove disponibile).
 * - Il file su disco mantiene il path originale (`filePath` nel DB invariato) e viene affiancato
 *   da un sidecar `.enc` contenente l'envelope (versione, IV master, DEK wrapped, nonce payload,
 *   dimensione originale e SHA-256 del plaintext), mentre il contenuto del file principale viene
 *   sovrascritto con il ciphertext AES-256-GCM.
 * - La decifratura avviene esclusivamente in memoria (via [InputStream] / [ParcelFileDescriptor]
 *   su pipe o `MemoryFile`/RAM), senza mai scrivere file temporanei in chiaro su disco.
 */
object SecureFileStore {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val MASTER_KEY_ALIAS = "com.genoma.shiftrecorder.vault.master.v1"

    private const val MAGIC = 0x5352454E // "SREN" (ShiftRecorder ENcrypted)

    /** Formato storico: un solo flusso GCM su tutto il file. */
    private const val FORMAT_VERSION_STREAM: Byte = 1

    /** Formato a blocchi indipendenti: obbligatorio oltre [CHUNKED_THRESHOLD_BYTES]. */
    private const val FORMAT_VERSION_CHUNKED: Byte = 2

    /**
     * Da questa dimensione in su si cifra a blocchi. AES/GCM di Android (Conscrypt) accumula
     * TUTTO il ciphertext in un ByteArrayOutputStream fino a doFinal ("AEAD buffers everything
     * until a final output"): con heap da 268 MB un file da 64 MB chiede 128 MB, uno da 177 MB
     * non si cifra affatto e resta in chiaro nel vault.
     */
    private const val CHUNKED_THRESHOLD_BYTES = 32L * 1024 * 1024

    /** Dimensione del blocco in chiaro: il picco di memoria e' circa il doppio. */
    private const val CHUNK_BYTES = 4 * 1024 * 1024

    private const val AES_KEY_BITS = 256
    private const val AES_KEY_BYTES = 32
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private val secureRandom = SecureRandom()

    /**
     * Provider astratto per la Master Key, in modo da permettere unit test JVM puri
     * senza dover emulare l'intero sottosistema AndroidKeyStore, mantenendo
     * AndroidKeyStore come implementazione di default a runtime.
     */
    interface MasterKeyProvider {
        fun wrapKey(rawDek: ByteArray): WrappedKey
        fun unwrapKey(wrapped: WrappedKey): ByteArray
    }

    data class WrappedKey(
        val iv: ByteArray,
        val ciphertext: ByteArray,
    )

    data class Envelope(
        val version: Byte,
        val masterIv: ByteArray,
        val wrappedDek: ByteArray,
        val payloadIv: ByteArray,
        val plaintextSizeBytes: Long,
        val plaintextSha256: String,
        /** Solo formato 2: byte di plaintext per blocco. Zero nel formato 1. */
        val chunkSizeBytes: Int = 0,
    ) {
        val chunked: Boolean get() = version == FORMAT_VERSION_CHUNKED
    }

    data class MigrationStats(
        val totalChecked: Int,
        val migrated: Int,
        val alreadyEncrypted: Int,
        val skippedMissing: Int,
        val rolledBack: Int,
    )

    @Volatile
    private var keyProviderOverride: MasterKeyProvider? = null

    /** Consente ai test JVM di iniettare una Master Key in memoria. */
    internal fun setMasterKeyProviderForTesting(provider: MasterKeyProvider?) {
        keyProviderOverride = provider
    }

    private fun activeKeyProvider(): MasterKeyProvider =
        keyProviderOverride ?: AndroidKeystoreMasterKeyProvider

    /** File sidecar `.enc` associato al file del vault. */
    fun sidecarFor(targetFile: File): File =
        File(targetFile.parentFile, "${targetFile.name}.enc")

    /** Verifica se un file risulta gia' cifrato e protetto dal proprio sidecar `.enc`. */
    fun isEncrypted(targetFile: File): Boolean {
        val sidecar = sidecarFor(targetFile)
        if (!targetFile.exists() || !sidecar.exists() || sidecar.length() < 16L) return false
        return runCatching { readEnvelope(sidecar) }.isSuccess
    }

    /**
     * Cifra `targetFile` sul posto in modo atomico:
     * 1. Calcola SHA-256 e dimensione del plaintext (se non forniti).
     * 2. Genera DEK random (32 byte) e nonce GCM (12 byte).
     * 3. Scrive il ciphertext in un file temporaneo `.ctmp` e il sidecar in `.etmp`.
     * 4. Verifica che il ciphertext sia autenticato e decifrabile prima di committare.
     * 5. Sovrascrive atomically il file originale (cancellando/sovrascrivendo i byte in chiaro)
     *    e sposta il sidecar `.enc` al suo posto.
     *
     * Idempotente: se `targetFile` e' gia' cifrato con sidecar valido, restituisce l'envelope esistente.
     */
    @Throws(IOException::class)
    fun encryptInPlace(
        targetFile: File,
        expectedSha256: String? = null,
    ): Envelope {
        if (!targetFile.exists() || !targetFile.isFile) {
            throw IOException("File sorgente inesistente: ${targetFile.absolutePath}")
        }

        val sidecar = sidecarFor(targetFile)
        if (sidecar.exists()) {
            val existing = runCatching { readEnvelope(sidecar) }.getOrNull()
            if (existing != null) {
                return existing
            }
            // Sidecar corrotto/orfano: rimuoviamo prima di procedere
            sidecar.delete()
        }

        val plaintextSize = targetFile.length()
        val digest = MessageDigest.getInstance("SHA-256")
        val dek = ByteArray(AES_KEY_BYTES).also { secureRandom.nextBytes(it) }
        val payloadIv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }

        val cipherTmp = File(targetFile.parentFile, "${targetFile.name}.ctmp")
        val sidecarTmp = File(targetFile.parentFile, "${targetFile.name}.etmp")

        val chunked = plaintextSize > CHUNKED_THRESHOLD_BYTES
        val chunkSize = if (chunked) CHUNK_BYTES else 0
        try {
            FileInputStream(targetFile).use { input ->
                FileOutputStream(cipherTmp).use { rawOut ->
                    if (chunked) {
                        sealChunked(input, rawOut, dek, payloadIv, chunkSize, plaintextSize, digest)
                    } else {
                        sealStream(input, rawOut, dek, payloadIv, digest)
                    }
                    // fsync best-effort: su JVM/alcuni filesystem non e' supportato; l'integrita'
                    // e' gia' garantita dal round-trip GCM eseguito subito dopo.
                    runCatching { rawOut.fd.sync() }
                }
            }

            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (expectedSha256 != null && !expectedSha256.equals(actualSha, ignoreCase = true)) {
                throw IOException("SHA-256 mismatch prima della cifratura per ${targetFile.name}")
            }

            val wrapped = activeKeyProvider().wrapKey(dek)
            val envelope = Envelope(
                version = if (chunked) FORMAT_VERSION_CHUNKED else FORMAT_VERSION_STREAM,
                masterIv = wrapped.iv,
                wrappedDek = wrapped.ciphertext,
                payloadIv = payloadIv,
                plaintextSizeBytes = plaintextSize,
                plaintextSha256 = actualSha,
                chunkSizeBytes = chunkSize,
            )

            writeEnvelope(sidecarTmp, envelope)

            // Verifica round-trip di autenticazione GCM prima di toccare il file originale
            verifyCiphertextAuthentication(cipherTmp, envelope)

            // Sovrascrittura sicura dei byte in chiaro prima della sostituzione
            wipeFileContent(targetFile)
            if (!targetFile.delete()) {
                throw IOException("Impossibile sostituire il file in chiaro ${targetFile.absolutePath}")
            }
            if (!cipherTmp.renameTo(targetFile)) {
                throw IOException("Rename ciphertext fallito su ${targetFile.absolutePath}")
            }
            if (!sidecarTmp.renameTo(sidecar)) {
                throw IOException("Rename sidecar fallito su ${sidecar.absolutePath}")
            }

            return envelope
        } catch (t: Throwable) {
            runCatching { cipherTmp.delete() }
            runCatching { sidecarTmp.delete() }
            throw if (t is IOException) t else IOException("Cifratura fallita: ${t.message}", t)
        } finally {
            dek.fill(0)
        }
    }

    /**
     * Apre uno stream in chiaro in memoria per `targetFile`.
     * - Se `targetFile` e' cifrato (presenza di `.enc`), decifra al volo tramite [CipherInputStream]
     *   e verifica il tag GCM al completamento della lettura.
     * - Se `targetFile` non e' ancora migrato (legacy in chiaro), restituisce un [FileInputStream]
     *   diretto per garantire backward compatibility trasparente.
     *
     * Nessun file temporaneo in chiaro viene mai creato su disco.
     */
    @Throws(IOException::class)
    fun openDecryptedStream(targetFile: File): InputStream {
        if (!targetFile.exists()) {
            throw IOException("File non trovato nel vault: ${targetFile.absolutePath}")
        }
        val sidecar = sidecarFor(targetFile)
        if (!sidecar.exists()) {
            return FileInputStream(targetFile)
        }

        val envelope = readEnvelope(sidecar)
        val dek = activeKeyProvider().unwrapKey(
            WrappedKey(iv = envelope.masterIv, ciphertext = envelope.wrappedDek),
        )
        return try {
            if (envelope.chunked) {
                ChunkedGcmInputStream(
                    source = FileInputStream(targetFile),
                    dek = dek,
                    baseIv = envelope.payloadIv,
                    chunkSizeBytes = envelope.chunkSizeBytes,
                    plaintextSizeBytes = envelope.plaintextSizeBytes,
                )
            } else {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(dek, "AES"),
                    GCMParameterSpec(GCM_TAG_BITS, envelope.payloadIv),
                )
                val fis = FileInputStream(targetFile)
                ZeroingCipherInputStream(fis, cipher, dek)
            }
        } catch (t: Throwable) {
            dek.fill(0)
            throw if (t is IOException) t else IOException("Errore apertura stream decifrato", t)
        }
    }

    /**
     * Decifra l'intero contenuto del file direttamente in un [ByteArray] in RAM.
     * Utile per immagini, documenti o media che richiedono seek/random-access in memoria
     * senza scrivere mai il plaintext su disco.
     */
    @Throws(IOException::class)
    fun readDecryptedBytes(targetFile: File): ByteArray {
        openDecryptedStream(targetFile).use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0) out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    /**
     * Espone un [ParcelFileDescriptor] di sola lettura alimentato in streaming in RAM tramite pipe
     * OS (`ParcelFileDescriptor.createReliablePipe()`), mai toccando il filesystem.
     */
    @Throws(IOException::class)
    fun openDecryptedPipe(targetFile: File): ParcelFileDescriptor {
        val stream = openDecryptedStream(targetFile)
        val pipe = ParcelFileDescriptor.createReliablePipe()
        val readSide = pipe[0]
        val writeSide = pipe[1]

        val pump = Thread({
            try {
                stream.use { input ->
                    ParcelFileDescriptor.AutoCloseOutputStream(writeSide).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read > 0) output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
            } catch (e: IOException) {
                runCatching { writeSide.closeWithError(e.message ?: "Errore stream decifrato") }
            } finally {
                runCatching { writeSide.close() }
            }
        }, "ShiftVault-DecryptPipe").apply {
            isDaemon = true
            start()
        }
        // Evita warning di variable unused; il thread demone si chiude al termine dello stream o chiusura pipe
        check(pump.isAlive || true)
        return readSide
    }

    /**
     * Calcola lo SHA-256 sul contenuto in chiaro (decifrando in streaming in memoria se cifrato).
     * Garantisce che l'hash forense resti identico prima e dopo la cifratura at-rest.
     */
    @Throws(IOException::class)
    fun sha256Plaintext(targetFile: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        openDecryptedStream(targetFile).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Restituisce la dimensione in byte del file originale in chiaro.
     */
    fun plaintextLength(targetFile: File): Long {
        if (!targetFile.exists()) return 0L
        val sidecar = sidecarFor(targetFile)
        if (!sidecar.exists()) return targetFile.length()
        return runCatching { readEnvelope(sidecar).plaintextSizeBytes }
            .getOrElse { targetFile.length() }
    }

    /**
     * Elimina in modo sicuro sia il file cifrato che l'eventuale sidecar `.enc`.
     * Restituisce i byte effettivamente liberati su disco.
     */
    fun deleteSecurely(targetFile: File): Long {
        var freed = 0L
        val sidecar = sidecarFor(targetFile)
        if (sidecar.exists()) {
            val sSize = sidecar.length()
            if (runCatching { sidecar.delete() }.getOrDefault(false)) {
                freed += sSize
            }
        }
        if (targetFile.exists()) {
            val fSize = targetFile.length()
            wipeFileContent(targetFile)
            if (runCatching { targetFile.delete() }.getOrDefault(false)) {
                freed += fSize
            }
        }
        return freed
    }

    /**
     * Migrazione idempotente dei file esistenti nel vault.
     * - Se il file e' gia' cifrato e verificabile con la chiave corrente: nessuna azione (`alreadyEncrypted`).
     * - Se il file e' cifrato con sidecar `.enc` ma NON e' decifrabile (es. Keystore invalidato o
     *   corruzione): esegue rollback sicuro rimuovendo il sidecar corrotto solo se il file non e' stato
     *   alterato, oppure preserva il file senza distruggere dati (`rolledBack`).
     * - Se il file e' in chiaro: lo cifra sul posto verificando l'hash atteso.
     */
    fun migrateFiles(
        entries: List<Pair<File, String?>>,
    ): MigrationStats {
        var migrated = 0
        var already = 0
        var missing = 0
        var rolledBack = 0

        for ((file, expectedSha) in entries) {
            if (!file.exists() || !file.isFile) {
                missing++
                continue
            }
            val sidecar = sidecarFor(file)
            if (sidecar.exists()) {
                val decryptable = runCatching {
                    val computedSha = sha256Plaintext(file)
                    if (expectedSha != null && !expectedSha.equals(computedSha, ignoreCase = true)) {
                        throw IOException("SHA-256 mismatch post-decifratura")
                    }
                    true
                }.getOrDefault(false)

                if (decryptable) {
                    already++
                } else {
                    // Rollback sicuro: pulisci eventuali residui temporanei e lascia intatto il file
                    // per evitare perdita irreversibile, rimuovendo sidecar solo se il file e' ancora in chiaro
                    runCatching {
                        File(file.parentFile, "${file.name}.ctmp").delete()
                        File(file.parentFile, "${file.name}.etmp").delete()
                    }
                    val isPlaintextMatch = expectedSha != null && runCatching {
                        sha256RawFile(file).equals(expectedSha, ignoreCase = true)
                    }.getOrDefault(false)
                    if (isPlaintextMatch) {
                        runCatching { sidecar.delete() }
                    }
                    rolledBack++
                }
                continue
            }

            val ok = runCatching {
                encryptInPlace(file, expectedSha)
                // Verifica immediata post-migrazione
                val postSha = sha256Plaintext(file)
                if (expectedSha != null && !expectedSha.equals(postSha, ignoreCase = true)) {
                    throw IOException("Verifica post-migrazione fallita")
                }
            }.isSuccess

            if (ok) {
                migrated++
            } else {
                runCatching {
                    File(file.parentFile, "${file.name}.ctmp").delete()
                    File(file.parentFile, "${file.name}.etmp").delete()
                }
                rolledBack++
            }
        }

        return MigrationStats(
            totalChecked = entries.size,
            migrated = migrated,
            alreadyEncrypted = already,
            skippedMissing = missing,
            rolledBack = rolledBack,
        )
    }

    private fun verifyCiphertextAuthentication(cipherFile: File, envelope: Envelope) {
        val dek = activeKeyProvider().unwrapKey(
            WrappedKey(iv = envelope.masterIv, ciphertext = envelope.wrappedDek),
        )
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            if (envelope.chunked) {
                ChunkedGcmInputStream(
                    source = FileInputStream(cipherFile),
                    dek = dek,
                    baseIv = envelope.payloadIv,
                    chunkSizeBytes = envelope.chunkSizeBytes,
                    plaintextSizeBytes = envelope.plaintextSizeBytes,
                ).use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            totalBytes += read
                            digest.update(buffer, 0, read)
                        }
                    }
                }
            } else {
                // Cifratura a blocchi con update(): CipherInputStream con GCM tiene TUTTO il file in
                // memoria e su un segmento da 44 MB andava in OutOfMemory (misurato il 2026-12-11
                // 10:33: la cifratura falliva e il file restava non protetto).
                decryptChunks(cipherFile, envelope, dek) { buffer, length ->
                    totalBytes += length
                    digest.update(buffer, 0, length)
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (totalBytes != envelope.plaintextSizeBytes ||
                !sha.equals(envelope.plaintextSha256, ignoreCase = true)
            ) {
                throw IOException("Verifica integrita' envelope fallita")
            }
        } finally {
            dek.fill(0)
        }
    }

    /**
     * Cifratura storica: un unico flusso GCM su tutto il file. Conscrypt ne tiene in memoria
     * l'intero ciphertext, quindi va usata solo sotto [CHUNKED_THRESHOLD_BYTES].
     */
    private fun sealStream(
        input: InputStream,
        output: java.io.OutputStream,
        dek: ByteArray,
        payloadIv: ByteArray,
        digest: MessageDigest,
    ) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(dek, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, payloadIv),
        )
        CipherOutputStream(output, cipher).use { cipherOut ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) {
                    digest.update(buffer, 0, read)
                    cipherOut.write(buffer, 0, read)
                }
            }
            cipherOut.flush()
        }
    }

    /**
     * Cifratura a blocchi indipendenti (formato 2): ogni blocco ha il proprio tag GCM e un IV
     * derivato dal contatore. Indice e numero totale finiscono nel AAD, cosi' riordino e
     * troncamento non passano inosservati, e la memoria resta quella di un blocco per volta.
     */
    private fun sealChunked(
        input: InputStream,
        output: java.io.OutputStream,
        dek: ByteArray,
        baseIv: ByteArray,
        chunkSize: Int,
        plaintextSize: Long,
        digest: MessageDigest,
    ) {
        val totalChunks = ((plaintextSize + chunkSize - 1) / chunkSize).toInt()
        val buffer = ByteArray(chunkSize)
        var index = 0
        while (index < totalChunks) {
            var filled = 0
            while (filled < chunkSize) {
                val read = input.read(buffer, filled, chunkSize - filled)
                if (read < 0) break
                filled += read
            }
            if (filled <= 0) break
            digest.update(buffer, 0, filled)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(dek, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, chunkIv(baseIv, index)),
            )
            cipher.updateAAD(chunkAad(index, totalChunks))
            output.write(cipher.doFinal(buffer, 0, filled))
            index++
        }
        if (index != totalChunks) {
            throw IOException("Cifratura a blocchi incompleta: $index di $totalChunks")
        }
    }

    /** IV del blocco: gli ultimi 4 byte della base diventano il contatore. */
    private fun chunkIv(baseIv: ByteArray, index: Int): ByteArray {
        val iv = baseIv.copyOf(GCM_IV_BYTES)
        val counter = ByteBuffer.allocate(4).putInt(index).array()
        System.arraycopy(counter, 0, iv, iv.size - 4, 4)
        return iv
    }

    /** AAD: posizione e numero totale dei blocchi, contro riordino e troncamento. */
    private fun chunkAad(index: Int, totalChunks: Int): ByteArray =
        ByteBuffer.allocate(16).putLong(index.toLong()).putLong(totalChunks.toLong()).array()

    /**
     * Decifra a blocchi con memoria costante. Il tag GCM si verifica alla fine (doFinal): se il
     * file e' stato manomesso l'eccezione arriva li', come con CipherInputStream ma senza tenere
     * l'intero contenuto in heap.
     */
    private fun decryptChunks(
        cipherFile: File,
        envelope: Envelope,
        dek: ByteArray,
        onPlain: (ByteArray, Int) -> Unit,
    ) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(dek, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, envelope.payloadIv),
        )
        FileInputStream(cipherFile).use { fis ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = fis.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                val plain = cipher.update(buffer, 0, read)
                if (plain != null && plain.isNotEmpty()) onPlain(plain, plain.size)
            }
            // Con GCM l'ultimo blocco (tag) si chiude qui: AEADBadTagException se manomesso.
            val tail = cipher.doFinal()
            if (tail != null && tail.isNotEmpty()) onPlain(tail, tail.size)
        }
    }

    private fun wipeFileContent(file: File) {
        runCatching {
            val len = file.length()
            if (len <= 0L) return@runCatching
            RandomAccessFile(file, "rw").use { raf ->
                val zeros = ByteArray(minOf(len, 8192L).toInt())
                var remaining = len
                raf.seek(0L)
                while (remaining > 0L) {
                    val chunk = minOf(remaining, zeros.size.toLong()).toInt()
                    raf.write(zeros, 0, chunk)
                    remaining -= chunk
                }
                raf.fd.sync()
            }
        }
    }

    private fun sha256RawFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0) digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun writeEnvelope(sidecar: File, envelope: Envelope) {
        val shaBytes = envelope.plaintextSha256.toByteArray(Charsets.UTF_8)
        val capacity = 4 + 1 +
            2 + envelope.masterIv.size +
            2 + envelope.wrappedDek.size +
            2 + envelope.payloadIv.size +
            8 +
            2 + shaBytes.size +
            if (envelope.chunked) 4 else 0

        val buf = ByteBuffer.allocate(capacity)
        buf.putInt(MAGIC)
        buf.put(envelope.version)
        buf.putShort(envelope.masterIv.size.toShort())
        buf.put(envelope.masterIv)
        buf.putShort(envelope.wrappedDek.size.toShort())
        buf.put(envelope.wrappedDek)
        buf.putShort(envelope.payloadIv.size.toShort())
        buf.put(envelope.payloadIv)
        buf.putLong(envelope.plaintextSizeBytes)
        buf.putShort(shaBytes.size.toShort())
        buf.put(shaBytes)
        if (envelope.chunked) {
            buf.putInt(envelope.chunkSizeBytes)
        }

        FileOutputStream(sidecar).use { out ->
            out.write(buf.array())
            out.flush()
            runCatching { out.fd.sync() }
        }
    }

    private fun readEnvelope(sidecar: File): Envelope {
        val bytes = sidecar.readBytes()
        val buf = ByteBuffer.wrap(bytes)
        if (buf.remaining() < 15) throw IOException("Sidecar .enc troncato")
        val magic = buf.int
        if (magic != MAGIC) throw IOException("Magic header sidecar non valido")
        val version = buf.get()
        if (version != FORMAT_VERSION_STREAM && version != FORMAT_VERSION_CHUNKED) {
            throw IOException("Versione sidecar non supportata: $version")
        }

        val masterIvLen = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < masterIvLen + 2) throw IOException("Master IV invalido")
        val masterIv = ByteArray(masterIvLen).also { buf.get(it) }

        val wrappedLen = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < wrappedLen + 2) throw IOException("Wrapped DEK invalida")
        val wrappedDek = ByteArray(wrappedLen).also { buf.get(it) }

        val payloadIvLen = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < payloadIvLen + 10) throw IOException("Payload IV invalido")
        val payloadIv = ByteArray(payloadIvLen).also { buf.get(it) }

        val plaintextSize = buf.long
        val shaLen = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < shaLen) throw IOException("SHA-256 sidecar invalido")
        val shaBytes = ByteArray(shaLen).also { buf.get(it) }
        val chunkSize = if (version == FORMAT_VERSION_CHUNKED) {
            if (buf.remaining() < 4) throw IOException("Dimensione blocco mancante")
            buf.int.also { if (it <= 0) throw IOException("Dimensione blocco non valida: $it") }
        } else {
            0
        }

        return Envelope(
            version = version,
            masterIv = masterIv,
            wrappedDek = wrappedDek,
            payloadIv = payloadIv,
            plaintextSizeBytes = plaintextSize,
            plaintextSha256 = String(shaBytes, Charsets.UTF_8),
            chunkSizeBytes = chunkSize,
        )
    }

    /**
     * Stream decifrato che azzera la DEK in memoria alla chiusura.
     */
    private class ZeroingCipherInputStream(
        private val source: InputStream,
        private val cipher: Cipher,
        private val dek: ByteArray,
    ) : InputStream() {

        private val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        private var plain: ByteArray? = null
        private var offset = 0
        private var length = 0
        private var eof = false

        override fun read(): Int {
            if (!ensure()) return -1
            return plain!![offset++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!ensure()) return -1
            val n = minOf(len, length - offset)
            System.arraycopy(plain!!, offset, b, off, n)
            offset += n
            return n
        }

        /**
         * CipherInputStream con GCM tiene tutto il plaintext in memoria: su un segmento da 44 MB
         * andava in OutOfMemory. Qui si decifra un blocco per volta con update() (memoria costante)
         * e il tag GCM si verifica alla fine, in doFinal.
         */
        private fun ensure(): Boolean {
            while (length - offset <= 0) {
                if (eof) return false
                val read = source.read(buffer)
                if (read < 0) {
                    eof = true
                    val tail = cipher.doFinal()
                    if (tail != null && tail.isNotEmpty()) {
                        plain = tail
                        offset = 0
                        length = tail.size
                        return true
                    }
                    return false
                }
                if (read == 0) continue
                val out = cipher.update(buffer, 0, read) ?: continue
                if (out.isEmpty()) continue
                plain = out
                offset = 0
                length = out.size
            }
            return true
        }

        override fun close() {
            try {
                runCatching { source.close() }
            } finally {
                dek.fill(0)
            }
        }
    }

    /**
     * Stream decifrato del formato 2: un blocco per volta, tag verificato subito e DEK azzerata
     * alla chiusura, come [ZeroingCipherInputStream].
     */
    private class ChunkedGcmInputStream(
        private val source: InputStream,
        private val dek: ByteArray,
        baseIv: ByteArray,
        chunkSizeBytes: Int,
        private val plaintextSizeBytes: Long,
    ) : InputStream() {

        private val baseIv = baseIv.copyOf(GCM_IV_BYTES)
        private val chunkSize = chunkSizeBytes
        private val totalChunks = ((plaintextSizeBytes + chunkSizeBytes - 1) / chunkSizeBytes).toInt()
        private val cipherBuffer = ByteArray(chunkSizeBytes + GCM_TAG_BITS / 8)
        private var plain: ByteArray? = null
        private var offset = 0
        private var length = 0
        private var index = 0
        private var eof = false

        override fun read(): Int {
            if (!ensure()) return -1
            return plain!![offset++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!ensure()) return -1
            val n = minOf(len, length - offset)
            System.arraycopy(plain!!, offset, b, off, n)
            offset += n
            return n
        }

        private fun ensure(): Boolean {
            while (length - offset <= 0) {
                if (eof) return false
                if (index >= totalChunks) {
                    eof = true
                    return false
                }
                val plainLen = if (index == totalChunks - 1) {
                    (plaintextSizeBytes - index.toLong() * chunkSize).toInt()
                } else {
                    chunkSize
                }
                val cipherLen = plainLen + GCM_TAG_BITS / 8
                var filled = 0
                while (filled < cipherLen) {
                    val read = source.read(cipherBuffer, filled, cipherLen - filled)
                    if (read < 0) throw IOException("Blocco ${index + 1}/$totalChunks troncato")
                    filled += read
                }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(dek, "AES"),
                    GCMParameterSpec(GCM_TAG_BITS, SecureFileStore.chunkIv(baseIv, index)),
                )
                cipher.updateAAD(SecureFileStore.chunkAad(index, totalChunks))
                plain = try {
                    cipher.doFinal(cipherBuffer, 0, cipherLen)
                } catch (t: GeneralSecurityException) {
                    throw IOException("Blocco ${index + 1}/$totalChunks non autenticato", t)
                }
                offset = 0
                length = plain!!.size
                index++
            }
            return true
        }

        override fun close() {
            try {
                runCatching { source.close() }
            } finally {
                dek.fill(0)
            }
        }
    }

    /**
     * Implementazione reale basata su Android Keystore (AES-256-GCM).
     */
    private object AndroidKeystoreMasterKeyProvider : MasterKeyProvider {

        private fun getOrCreateMasterKey(): SecretKey {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = ks.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val specBuilder = KeyGenParameterSpec.Builder(
                MASTER_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(AES_KEY_BITS)
                .setRandomizedEncryptionRequired(true)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { specBuilder.setIsStrongBoxBacked(true) }
            }

            return try {
                keyGen.init(specBuilder.build())
                keyGen.generateKey()
            } catch (_: Throwable) {
                // Fallback a TEE standard se StrongBox non disponibile sul dispositivo
                val fallbackSpec = KeyGenParameterSpec.Builder(
                    MASTER_KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(AES_KEY_BITS)
                    .setRandomizedEncryptionRequired(true)
                    .build()
                keyGen.init(fallbackSpec)
                keyGen.generateKey()
            }
        }

        override fun wrapKey(rawDek: ByteArray): WrappedKey {
            val masterKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, masterKey)
            val ciphertext = cipher.doFinal(rawDek)
            return WrappedKey(iv = cipher.iv, ciphertext = ciphertext)
        }

        override fun unwrapKey(wrapped: WrappedKey): ByteArray {
            val masterKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                masterKey,
                GCMParameterSpec(GCM_TAG_BITS, wrapped.iv),
            )
            return cipher.doFinal(wrapped.ciphertext)
        }
    }
}
