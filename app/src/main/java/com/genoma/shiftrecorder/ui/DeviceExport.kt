package com.genoma.shiftrecorder.ui

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.genoma.shiftrecorder.data.vault.crypto.SecureFileStore
import java.io.File

/**
 * "Salva in Download" (T-210/T-211): porta un file del vault in `Download/Testimone` con MediaStore,
 * senza permessi di storage (API 29+) e senza lasciare copie in chiaro nella cache.
 *
 * Perche' MediaStore e non un path a mano: da Android 10 scrivere in `/sdcard/Download` direttamente
 * richiede permessi che l'app non ha e non deve chiedere. `MediaStore.Downloads` e' l'unico modo
 * legittimo, e il file resta leggibile da Files/Drive anche dopo la disinstallazione.
 *
 * Onesta': un file cifrato viene DECIFRATO solo nel flusso di copia (mai su disco), e se la copia
 * fallisce a meta' la voce parziale viene cancellata invece di restare li' a sembrare un file buono.
 */
object DeviceExport {

    const val FOLDER = "Testimone"

    enum class Outcome { SAVED, SOURCE_MISSING, NO_COLLECTION, COPY_FAILED }

    data class Result(
        val outcome: Outcome,
        val uri: Uri? = null,
        val name: String = "",
        val bytes: Long = 0L,
        val reason: String? = null,
    ) {
        val ok: Boolean get() = outcome == Outcome.SAVED
    }

    fun relativePath(): String = Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER

    /**
     * Copia `source` in `Download/Testimone/<displayName>`. Accetta sia file in chiaro sia file
     * cifrati dal vault: in quest'ultimo caso il flusso e' decifrato al volo.
     */
    fun saveFile(
        context: Context,
        source: File,
        displayName: String,
        mimeType: String,
    ): Result {
        val name = displayName.ifBlank { source.name }
        if (!source.exists() || !source.isFile) {
            return Result(Outcome.SOURCE_MISSING, name = name, reason = "file assente")
        }
        val resolver = context.contentResolver
        val collection = runCatching {
            MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }.getOrNull() ?: return Result(Outcome.NO_COLLECTION, name = name, reason = "MediaStore non disponibile")

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType.ifBlank { "application/octet-stream" })
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath())
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(collection, values) }.getOrNull()
            ?: return Result(Outcome.COPY_FAILED, name = name, reason = "inserimento rifiutato")

        var written = 0L
        try {
            val out = resolver.openOutputStream(uri) ?: error("stream di scrittura non disponibile")
            out.use { sink ->
                if (SecureFileStore.isEncrypted(source)) {
                    SecureFileStore.openDecryptedStream(source).use { input ->
                        written = input.copyTo(sink, DEFAULT_BUFFER)
                    }
                } else {
                    source.inputStream().use { input ->
                        written = input.copyTo(sink, DEFAULT_BUFFER)
                    }
                }
                sink.flush()
            }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return Result(Outcome.SAVED, uri, name, written)
        } catch (e: Throwable) {
            // Niente mezze copie: chi apre Download deve trovare il file intero o niente.
            runCatching { resolver.delete(uri, null, null) }
            return Result(Outcome.COPY_FAILED, name = name, reason = e.message)
        }
    }

    /** Nome file leggibile, senza separatori: il filesystem dell'utente non e' il nostro vault. */
    fun downloadName(raw: String, fallback: String): String {
        val clean = raw.trim()
            .replace(Regex("[\\\\/]+"), "_")
            .replace(Regex("[\\u0000-\\u001f]"), "")
            .trim('.', ' ')
        return if (clean.isEmpty()) fallback else clean.take(120)
    }

    private const val DEFAULT_BUFFER = 64 * 1024
}
