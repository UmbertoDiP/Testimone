package com.genoma.shiftrecorder.data.backup

import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

class CloudBackupException(message: String) : Exception(message)

/**
 * Cifra e carica un file del vault come container SRB1.
 *
 * Il ciphertext non passa dalla RAM: si scrive su un file temporaneo e si carica in
 * streaming. L'hash in chiaro identifica il contenuto (dedupe), quello del ciphertext
 * e' la prova che il server ha ricevuto esattamente quei byte.
 */
class CloudBackupEngine(
    private val api: BackupApiClient,
    private val session: String,
    private val vmk: ByteArray,
    private val epoch: Int,
    private val tempDir: File,
    private val random: SecureRandom = SecureRandom(),
) {

    data class Uploaded(
        val id: String,
        val bytes: Long,
        val sha256: String,
        val chunks: List<String>,
    )

    fun uploadFile(prefix: String, source: File, declaredSha256: String? = null): Uploaded =
        source.inputStream().buffered().use { input ->
            uploadStream(prefix, input, source.length(), declaredSha256)
        }

    fun uploadBytes(prefix: String, plaintext: ByteArray): Uploaded =
        uploadStream(prefix, ByteArrayInputStream(plaintext), plaintext.size.toLong(), null)

    /**
     * Carica byte gia' cifrati (il file chiave): NON passa dal container SRB1,
     * altrimenti servirebbe la chiave per scaricare la chiave. Il file chiave e'
     * gia' sigillato dal codice di recupero e dal PBKDF2.
     */
    fun uploadRaw(prefix: String, payload: ByteArray): Uploaded {
        if (payload.isEmpty()) {
            throw CloudBackupException("payload vuoto per prefisso $prefix")
        }
        val sha = hex(MessageDigest.getInstance("SHA-256").digest(payload))
        val id = CloudBackupPlan.remoteId(prefix, sha)
        if (!id.startsWith("$prefix-")) {
            throw CloudBackupException("id generato non valido ($id): atteso prefisso $prefix-")
        }
        api.createBackup(session = session, id = id, bytes = payload.size.toLong(), sha256 = sha)
        api.putBlob(session, id, payload, sha)
        return Uploaded(id = id, bytes = payload.size.toLong(), sha256 = sha, chunks = emptyList())
    }

    private fun uploadStream(
        prefix: String,
        source: InputStream,
        plaintextSize: Long,
        declaredSha256: String?,
    ): Uploaded {
        tempDir.mkdirs()
        val temp = File(tempDir, "cloud-" + UUID.randomUUID() + ".srb")
        val plainDigest = MessageDigest.getInstance("SHA-256")
        val cipherDigest = MessageDigest.getInstance("SHA-256")
        try {
            val chunks = FileOutputStream(temp).use { fileOut ->
                val digestOut = DigestOutputStream(BufferedOutputStream(fileOut, 64 * 1024), cipherDigest)
                val writer = SrbStreamWriter(
                    out = digestOut,
                    vmk = vmk,
                    epoch = epoch,
                    plaintextSize = plaintextSize,
                    random = random,
                )
                val digestIn = DigestInputStream(source, plainDigest)
                writer.write(digestIn)
                writer.close()
                digestOut.flush()
                writer.chunkIds()
            }

            val plainSha = hex(plainDigest.digest())
            if (!declaredSha256.isNullOrBlank() &&
                !plainSha.equals(declaredSha256.lowercase(), ignoreCase = true)
            ) {
                throw CloudBackupException("impronta del file diversa da quella del vault")
            }
            val cipherSha = hex(cipherDigest.digest())
            // Il manifest ha un solo chunk: l'id E' il chunkId, altrimenti il lettore non puo'
            // derivare la chiave AEAD prima di decifrare (bug del pannello, 2026-12-04).
            val id = if (prefix == "m" && chunks.size == 1) {
                CloudBackupPlan.manifestId(chunks[0])
            } else {
                CloudBackupPlan.remoteId(prefix, plainSha)
            }
            api.createBackup(
                session = session,
                id = id,
                bytes = temp.length(),
                sha256 = cipherSha,
            )
            api.putBlobFile(session, id, temp, cipherSha)
            return Uploaded(id = id, bytes = temp.length(), sha256 = plainSha, chunks = chunks)
        } finally {
            temp.delete()
        }
    }

    private fun hex(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            out.append("0123456789abcdef"[value ushr 4])
            out.append("0123456789abcdef"[value and 0x0F])
        }
        return out.toString()
    }
}
