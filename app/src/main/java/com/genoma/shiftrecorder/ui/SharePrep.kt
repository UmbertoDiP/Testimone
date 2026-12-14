package com.genoma.shiftrecorder.ui

import android.content.Context
import com.genoma.shiftrecorder.data.vault.crypto.SecureFileStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * Copia condivisibile di un file del vault: il vault resta cifrato, l'app scelta dall'utente
 * riceve una copia leggibile nella cache privata e la apre dopo il chooser.
 */
object SharePrep {

    const val DIR_NAME = "share"

    // Il destinatario legge la copia dopo la scelta: 24 ore, non un istante.
    const val MAX_AGE_MS = 24L * 60L * 60L * 1000L

    private const val DEFAULT_MIME = "application/octet-stream"
    private const val FALLBACK_NAME = "file"
    private const val BUFFER_BYTES = 64 * 1024

    fun dir(cacheDir: File): File = File(cacheDir, DIR_NAME)

    /** Stesso criterio del salvataggio in Download: un solo modo di dare un nome a un file. */
    fun fileName(displayName: String?, fallbackName: String?): String =
        DeviceExport.downloadName(displayName.orEmpty(), fallbackName.orEmpty())
            .ifBlank { FALLBACK_NAME }

    /** MIME per l'Intent: mai vuoto e mai un tipo jolly, che molte app scartano in silenzio. */
    fun mimeOrDefault(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        return if (clean.isEmpty() || clean == "*/*") DEFAULT_MIME else clean
    }

    /**
     * File da consegnare alla share sheet: se il vault e' in chiaro e il FileProvider lo serve,
     * resta quello; altrimenti si prepara la copia in `cacheDir/share`.
     */
    fun prepare(context: Context, source: File, displayName: String?): File? {
        if (!source.exists() || !source.isFile) return null
        prune(context.cacheDir)
        if (!SecureFileStore.isEncrypted(source) && servable(context, source)) return source
        val name = fileName(displayName, source.name)
        return runCatching { copyTo(context.cacheDir, source, name) }.getOrNull()
    }

    /** Copia atomica: chi legge la cache trova il file intero o niente, mai una copia a meta'. */
    fun copyTo(cacheDir: File, source: File, name: String): File {
        val target = File(dir(cacheDir).apply { mkdirs() }, name)
        val part = File(target.parentFile, "$name.part")
        try {
            openPlainOrDecrypted(source).use { input ->
                FileOutputStream(part).use { output -> input.copyTo(output, BUFFER_BYTES) }
            }
            if (!part.renameTo(target)) error("rinomina della copia non riuscita")
            return target
        } catch (t: Throwable) {
            runCatching { part.delete() }
            throw if (t is IOException) t else IOException("copia di condivisione non riuscita", t)
        }
    }

    /** Cancella le copie piu' vecchie di [maxAgeMs]; le fresche restano per chi le sta aprendo. */
    fun prune(cacheDir: File, maxAgeMs: Long = MAX_AGE_MS, nowMs: Long = System.currentTimeMillis()): Int {
        val root = dir(cacheDir)
        if (!root.isDirectory) return 0
        var removed = 0
        root.listFiles()?.forEach { candidate ->
            if (candidate.isFile && nowMs - candidate.lastModified() > maxAgeMs && candidate.delete()) {
                removed++
            }
        }
        return removed
    }

    fun prune(context: Context, maxAgeMs: Long = MAX_AGE_MS): Int = prune(context.cacheDir, maxAgeMs)

    private fun openPlainOrDecrypted(source: File): InputStream =
        if (SecureFileStore.isEncrypted(source)) {
            SecureFileStore.openDecryptedStream(source)
        } else {
            source.inputStream()
        }

    // Il FileProvider serve solo i percorsi dichiarati in file_paths.xml: gli altri passano dalla cache.
    private fun servable(context: Context, file: File): Boolean =
        runCatching { ShareGateway.uriFor(context, file) }.isSuccess
}
