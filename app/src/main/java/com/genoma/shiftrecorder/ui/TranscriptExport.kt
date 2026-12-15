package com.genoma.shiftrecorder.ui

import android.content.ContentValues
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Il file .txt della trascrizione: nome prevedibile, contenuto nell'ordine in cui si legge
 * (intestazione, riassunto, testo completo). La costruzione e' pura per essere verificata
 * nei test; il salvataggio su Download usa MediaStore e non chiede permessi.
 */
object TranscriptExport {

    /** Cartella dentro Download: una sola, riconoscibile, senza permessi di storage. */
    const val FOLDER = "Testimone"
    const val RELATIVE_PATH = "Download/$FOLDER"
    const val MIME = "text/plain"

    const val MAX_TITLE_CHARS = 40
    const val FALLBACK_TITLE = "registrazione"

    /** Le etichette arrivano dalle risorse: il file resta nella lingua dell'utente. */
    data class Labels(
        val title: String,
        val dateTime: String,
        val duration: String,
        val engine: String,
        val confidence: String,
        val summary: String,
        val fullText: String,
    )

    /** `Testimone_<data>_<ora>_<titolo-sicuro>.txt`, con data e ora nel fuso dell'utente. */
    fun fileName(
        createdAtEpochMs: Long,
        title: String,
        zone: TimeZone = TimeZone.getDefault(),
    ): String {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }
        val time = SimpleDateFormat("HH-mm", Locale.US).apply { timeZone = zone }
        val moment = Date(createdAtEpochMs)
        return "Testimone_${date.format(moment)}_${time.format(moment)}_${safeTitle(title)}.txt"
    }

    /** Titolo usabile come nome di file: solo lettere, cifre e trattini, tetto di lunghezza. */
    fun safeTitle(title: String): String {
        val clean = title.trim()
            .replace(Regex("[^A-Za-z0-9]+"), "-")
            .trim('-')
            .replace(Regex("-{2,}"), "-")
        if (clean.isEmpty()) return FALLBACK_TITLE
        return clean.take(MAX_TITLE_CHARS).trimEnd('-').ifEmpty { FALLBACK_TITLE }
    }

    /**
     * Contenuto del file: intestazione, RIASSUNTO e poi il testo completo. Se il riassunto
     * non c'e' la sezione sparisce: meglio un file senza quella riga che una riga vuota.
     */
    fun content(
        labels: Labels,
        title: String,
        createdAtEpochMs: Long,
        durationLabel: String,
        engineLabel: String,
        confidenceOrNull: Double?,
        bullets: List<String>,
        text: String,
        zone: TimeZone = TimeZone.getDefault(),
    ): String {
        val moment = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
            .apply { timeZone = zone }
            .format(Date(createdAtEpochMs))
        return buildString {
            appendLine("${labels.title}: ${title.trim().ifEmpty { FALLBACK_TITLE }}")
            appendLine("${labels.dateTime}: $moment")
            appendLine("${labels.duration}: $durationLabel")
            appendLine("${labels.engine}: $engineLabel")
            if (confidenceOrNull != null) {
                appendLine(
                    "${labels.confidence}: " +
                        String.format(Locale.getDefault(), "%.2f", confidenceOrNull),
                )
            }
            val points = bullets.map { it.trim() }.filter { it.isNotEmpty() }
            if (points.isNotEmpty()) {
                appendLine()
                appendLine(labels.summary)
                points.forEach { appendLine("• $it") }
            }
            appendLine()
            appendLine(labels.fullText)
            append(text.trim())
            appendLine()
        }
    }

    /**
     * Salva su Download/Testimone. Nessun permesso: su Android 10+ ci pensa MediaStore.
     * Con [overwrite] riscrive il file che ha gia' quel nome invece di crearne una copia
     * numerata: serve ai log, dove `(1)`, `(2)`, `(3)` sono solo rumore.
     */
    fun save(
        context: Context,
        fileName: String,
        content: String,
        mime: String = MIME,
        overwrite: Boolean = false,
    ): Boolean {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val existing = if (overwrite) find(context, fileName) else null
        if (existing != null) {
            return runCatching {
                resolver.openOutputStream(existing, "wt")?.use { stream ->
                    stream.write(content.toByteArray(Charsets.UTF_8))
                    true
                } ?: false
            }.getOrDefault(false)
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, RELATIVE_PATH)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return false
        return try {
            val written = resolver.openOutputStream(uri)?.use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
                true
            } ?: false
            if (written) {
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
                    null,
                    null,
                )
                true
            } else {
                runCatching { resolver.delete(uri, null, null) }
                false
            }
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            false
        }
    }

    /** L'uri del file con quel nome dentro Download/Testimone, se c'e' gia'. */
    private fun find(context: Context, fileName: String): Uri? = runCatching {
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        context.contentResolver.query(
            collection,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
            arrayOf(fileName, "$RELATIVE_PATH%"),
            null,
        )?.use { cursor -> if (cursor.moveToFirst()) ContentUris.withAppendedId(collection, cursor.getLong(0)) else null }
    }.getOrNull()
}
