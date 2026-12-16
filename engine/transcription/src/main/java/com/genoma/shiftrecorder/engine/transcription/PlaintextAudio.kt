package com.genoma.shiftrecorder.engine.transcription

import com.genoma.shiftrecorder.data.vault.crypto.SecureFileStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID

/**
 * Copia in chiaro di un file del vault, nella cache privata dell'app, per il tempo della
 * trascrizione. Stesso patto di SharePrep: il vault resta cifrato, la copia si cancella
 * subito e i byte vengono sovrascritti prima, cosi' non restano recuperabili.
 */
object PlaintextAudio {

    const val DIR_NAME = "transcription_tmp"
    private const val BUFFER_BYTES = 64 * 1024

    fun dir(cacheDir: File): File = File(cacheDir, DIR_NAME)

    /** Copia atomica: chi legge trova il file intero o niente, mai una copia a meta'. */
    @Throws(IOException::class)
    fun copy(source: File, cacheDir: File): File {
        if (!source.exists() || !source.isFile) throw IOException("file del vault assente")
        val dir = dir(cacheDir).apply { mkdirs() }
        // L'estensione resta quella vera: il decodificatore la usa anche per scegliere il formato.
        val extension = source.name.substringAfterLast('.', "")
            .lowercase()
            .filter { it.isLetterOrDigit() }
            .take(8)
            .ifEmpty { "audio" }
        val target = File(dir, "${UUID.randomUUID()}.$extension")
        val part = File(dir, "${target.name}.part")
        try {
            openSource(source).use { input ->
                FileOutputStream(part).use { output -> input.copyTo(output, BUFFER_BYTES) }
            }
            if (!part.renameTo(target)) throw IOException("rinomina della copia non riuscita")
            return target
        } catch (t: Throwable) {
            runCatching { part.delete() }
            throw if (t is IOException) t else IOException("copia in chiaro non riuscita", t)
        }
    }

    /** Sovrascrive con zeri e cancella: la copia in chiaro non deve sopravvivere al task. */
    fun wipe(file: File?) {
        if (file == null || !file.exists()) return
        runCatching {
            val length = file.length()
            if (length > 0L) {
                val zeros = ByteArray(minOf(length, 8_192L).toInt())
                RandomAccessFile(file, "rw").use { raf ->
                    raf.seek(0L)
                    var remaining = length
                    while (remaining > 0L) {
                        val chunk = minOf(remaining, zeros.size.toLong()).toInt()
                        raf.write(zeros, 0, chunk)
                        remaining -= chunk
                    }
                    raf.fd.sync()
                }
            }
        }
        runCatching { file.delete() }
    }

    /** Ripulisce i residui di un processo morto a meta' trascrizione. */
    fun purge(cacheDir: File): Int {
        val dir = dir(cacheDir)
        if (!dir.isDirectory) return 0
        var removed = 0
        dir.listFiles()?.forEach { candidate ->
            if (candidate.isFile) {
                wipe(candidate)
                removed++
            }
        }
        return removed
    }

    private fun openSource(source: File) =
        if (SecureFileStore.isEncrypted(source)) {
            SecureFileStore.openDecryptedStream(source)
        } else {
            source.inputStream()
        }
}
