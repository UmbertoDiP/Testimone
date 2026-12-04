package com.genoma.shiftrecorder.data.vault

import java.io.BufferedInputStream
import java.io.File
import java.util.zip.ZipInputStream

/** Un messaggio pronto per il vault, gia' con il suo thread e (se c'e') il media copiato. */
data class ImportedMessage(
    val threadKey: String,
    val threadTitle: String,
    val sender: String?,
    val outgoing: Boolean,
    val body: String,
    val media: Boolean,
    val mediaName: String? = null,
    val mediaKind: String? = null,
    val mediaMime: String? = null,
    val mediaPath: String? = null,
    val mediaSha256: String? = null,
    val mediaBytes: Long = 0,
    val system: Boolean,
    val sentAtEpochMs: Long,
)

/** Esito di un import: numeri veri, non una promessa. */
data class ImportSummary(
    val kind: String,
    val sourceName: String,
    val sourceSha256: String,
    val batchId: Long,
    val inserted: Int,
    val skippedDuplicates: Int,
    val media: Int,
    val system: Int,
    val firstAtEpochMs: Long?,
    val lastAtEpochMs: Long?,
)

/**
 * Estrae l'esportazione WhatsApp: testo e, quando c'e', i media dentro lo ZIP.
 * I media sono copiati nel vault e legati al messaggio che li cita (`<Allegato: file.jpg>`).
 */
object WhatsAppArchive {

    data class Extracted(
        val text: String,
        val media: Map<String, MediaFile>,
        val sourceBytes: Long,
    )

    data class MediaFile(val file: File, val bytes: Long, val sha256: String)

    /** Nome del media citato: la regola vive nel parser, qui non si duplica. */
    fun mediaName(body: String): String? = WhatsAppExportParser.mediaName(body)

    /** UTF-8 con BOM o UTF-16 (LE/BE): gli export iPhone possono essere UTF-16. */
    fun decodeText(bytes: ByteArray): String = when {
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> String(bytes, Charsets.UTF_8)
    }

    /** Chiave del media nel ZIP: senza path, senza distinzione di maiuscole. */
    fun mediaKey(name: String): String = name.substringAfterLast('/').lowercase(java.util.Locale.ROOT)

    fun extract(file: File, mediaDir: File): Extracted {
        var sourceBytes = 0L
        val media = LinkedHashMap<String, MediaFile>()
        var text: String? = null
        if (file.name.endsWith(".zip", ignoreCase = true)) {
            mediaDir.mkdirs()
            ZipInputStream(BufferedInputStream(file.inputStream())).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name.substringAfterLast('/')
                        if (text == null && name.endsWith(".txt", ignoreCase = true)) {
                            text = decodeText(zip.readBytes())
                            sourceBytes += entry.size.coerceAtLeast(0)
                        } else if (name.isNotBlank()) {
                            val dest = File(mediaDir, "${System.currentTimeMillis()}-$name")
                            dest.outputStream().use { out -> zip.copyTo(out) }
                            if (dest.length() > 0) {
                                media[mediaKey(name)] = MediaFile(dest, dest.length(), ForensicHasher.sha256(dest))
                            } else {
                                dest.delete()
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } else {
            text = decodeText(file.readBytes())
            sourceBytes = file.length()
        }
        return Extracted(text.orEmpty(), media, sourceBytes)
    }
}
