package com.genoma.shiftrecorder.data.backup

import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/** Una riga di /api/my/backups: un blob che il server ha per questo account. */
data class CloudBlobRow(val id: String, val bytes: Long, val createdAt: String)

/** Codici distinti: la UI deve dire cosa rifare, non "errore generico". */
class RestoreException(val code: String, message: String) : Exception(message)

/**
 * Ripristino: prende il codice di recupero, apre la chiave, legge il manifest e
 * riscarica i file verificandone l'impronta.
 *
 * Non si fida del server: il manifest e' la fonte di verita' e ogni file deve
 * avere lo SHA-256 dichiarato, altrimenti il ripristino si ferma. Meglio nessun
 * file che un file sbagliato spacciato per prova.
 */
class CloudRestoreEngine(
    private val api: BackupApiClient,
    private val session: String,
) {

    data class Opened(
        val vmk: ByteArray,
        val keyFileId: String,
        val manifestId: String,
        val manifestCreatedAt: String,
        val entries: List<BackupFileEntry>,
    ) {
        val totalBytes: Long get() = entries.sumOf { it.sizeBytes }
    }

    data class RestoredFile(
        val path: String,
        val kind: String,
        val sha256: String,
        val file: File,
        val entry: BackupFileEntry,
    )

    data class Restored(
        val files: Int,
        val skipped: Int,
        val bytes: Long,
        val restored: List<RestoredFile>,
    )

    /** Apre il backup piu' recente con il codice: VMK, manifest e lista dei file. */
    fun open(rows: List<CloudBlobRow>, code: String): Opened {
        if (rows.isEmpty()) throw RestoreException("no_backup", "nessun backup su questo account")
        val keyRow = rows.filter { it.id.startsWith("k-") }.maxByOrNull { it.createdAt }
            ?: throw RestoreException("no_key", "manca il file chiave")
        val manifestRow = rows.filter { it.id.startsWith("m-") }.maxByOrNull { it.createdAt }
            ?: throw RestoreException("no_manifest", "manca il manifest")

        val passphrase = try {
            // La validazione (lunghezza e alfabeto) la fa toBytes; la chiave si deriva
            // dalla forma normalizzata, cosi' i trattini digitati non cambiano il risultato.
            RecoveryCode.toBytes(code)
            RecoveryCode.normalize(code).toCharArray()
        } catch (error: Exception) {
            throw RestoreException("bad_code", error.message ?: "codice non valido")
        }
        val vmk = try {
            BackupKeyFile.open(api.getBlob(session, keyRow.id), passphrase)
        } catch (_: WrongPassphraseException) {
            throw RestoreException("wrong_code", "codice di recupero errato")
        } finally {
            passphrase.fill('\u0000')
        }
        val manifestBytes = try {
            decrypt(api.getBlob(session, manifestRow.id), vmk)
        } catch (error: Exception) {
            throw RestoreException("corrupt", "manifest illeggibile: ${error.message}")
        }
        val entries = RestoreManifest.parse(manifestBytes.toString(Charsets.UTF_8))
        if (entries.isEmpty()) throw RestoreException("empty_manifest", "il manifest non elenca file")
        return Opened(
            vmk = vmk,
            keyFileId = keyRow.id,
            manifestId = manifestRow.id,
            manifestCreatedAt = manifestRow.createdAt,
            entries = entries,
        )
    }

    /**
     * Scarica e decifra tutto dentro [target]. Un file gia' presente con la stessa
     * impronta non si riscarica: un ripristino ripetuto non consuma banda due volte.
     */
    fun restore(
        opened: Opened,
        target: File,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Restored {
        target.mkdirs()
        var files = 0
        var skipped = 0
        var bytes = 0L
        val restored = ArrayList<RestoredFile>(opened.entries.size)
        opened.entries.forEachIndexed { index, entry ->
            val dest = File(target, entry.path)
            if (isAlreadyThere(dest, entry)) {
                skipped += 1
                restored += RestoredFile(entry.path, entry.kind, entry.sha256, dest, entry)
                onProgress(index + 1, opened.entries.size)
                return@forEachIndexed
            }
            val id = CloudBackupPlan.remoteId("f", entry.sha256)
            val plain = try {
                decrypt(api.getBlob(session, id), opened.vmk)
            } catch (error: Exception) {
                // Ciphertext tagliato o manomesso: il tag GCM non torna. Non si scrive nulla.
                throw RestoreException("corrupt", "${entry.path} illeggibile: ${error.message}")
            }
            val actual = sha256(plain)
            if (!actual.equals(entry.sha256, ignoreCase = true)) {
                throw RestoreException(
                    "hash_mismatch",
                    "impronta diversa per ${entry.path}: attesa ${entry.sha256}, trovata $actual",
                )
            }
            dest.parentFile?.mkdirs()
            dest.writeBytes(plain)
            files += 1
            bytes += plain.size
            restored += RestoredFile(entry.path, entry.kind, entry.sha256, dest, entry)
            onProgress(index + 1, opened.entries.size)
        }
        return Restored(files = files, skipped = skipped, bytes = bytes, restored = restored)
    }

    private fun decrypt(blob: ByteArray, vmk: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(blob.size)
        SrbStreamReader(blob.inputStream(), vmk).copyTo(out)
        return out.toByteArray()
    }

    private fun isAlreadyThere(file: File, entry: BackupFileEntry): Boolean =
        file.isFile && file.length() == entry.sizeBytes && sha256(file.readBytes()) == entry.sha256

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

/** Lettura del manifest: solo i campi che servono al ripristino, con tipi verificati. */
internal object RestoreManifest {

    fun parse(text: String): List<BackupFileEntry> {
        val root = try {
            MiniJsonParser.parseObject(text)
        } catch (error: Exception) {
            throw RestoreException("bad_manifest", "manifest illeggibile: ${error.message}")
        }
        val files = root["files"] as? List<*> ?: return emptyList()
        return files.mapNotNull { item ->
            val row = item as? Map<*, *> ?: return@mapNotNull null
            val path = (row["path"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val sha = (row["sha256"] as? String)?.lowercase()?.takeIf { it.length == 64 } ?: return@mapNotNull null
            BackupFileEntry(
                path = safePath(path),
                kind = (row["kind"] as? String) ?: "file",
                sizeBytes = (row["sizeBytes"] as? Number)?.toLong() ?: 0L,
                sha256 = sha,
                chunks = (row["chunks"] as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty(),
                startedAtEpochMs = (row["startedAtEpochMs"] as? Number)?.toLong(),
                contactName = row["contactName"] as? String,
                phoneNumber = row["phoneNumber"] as? String,
                labels = (row["labels"] as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty(),
                importBatchSha256 = row["importBatchSha256"] as? String,
                durationMs = (row["durationMs"] as? Number)?.toLong(),
                quality = row["quality"] as? String,
                qualityBytesPerSecond = (row["qualityBytesPerSecond"] as? Number)?.toInt(),
            )
        }
    }

    /** Il manifest arriva dal server: un percorso con ".." non deve uscire dalla cartella. */
    fun safePath(path: String): String {
        val parts = path.replace('\\', '/').split('/').filter { it.isNotBlank() }
        if (parts.isEmpty() || parts.any { it == ".." || it == "." }) {
            throw RestoreException("bad_path", "percorso non valido nel manifest: $path")
        }
        return parts.joinToString("/")
    }
}
