package com.genoma.shiftrecorder.data.vault

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Export del vault verso un archivio ZIP autosufficiente:
 * CSV (foglio di calcolo), JSON (integrazione), manifest con gli hash e audio.
 */
object ExportPackager {

    fun export(
        records: List<RecordingEntity>,
        outputDir: File,
        includeAudio: Boolean = true,
        baseName: String? = null,
        includeCsv: Boolean = true,
        includeJson: Boolean = true,
        includeManifest: Boolean = true,
        messages: List<MessageEntity> = emptyList(),
        batches: List<ImportBatchEntity> = emptyList(),
    ): File {
        outputDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val prefix = baseName?.let { ArchiveNaming.sanitize(it) } ?: "shift-vault-$stamp"
        // Due export nello stesso secondo non devono sovrascriversi: il primo archivio
        // puo' essere ancora aperto da chi lo condivide.
        var zipFile = File(outputDir, "$prefix.zip")
        var suffix = 1
        while (zipFile.exists()) {
            zipFile = File(outputDir, "$prefix-${suffix++}.zip")
        }

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zip ->
            if (includeCsv) putText(zip, "recordings.csv", csv(records))
            if (includeJson) putText(zip, "recordings.json", json(records))
            if (messages.isNotEmpty()) {
                if (includeCsv) putText(zip, "messages.csv", messagesCsv(messages))
                if (includeJson) putText(zip, "messages.json", messagesJson(messages))
            }
            if (includeManifest) putText(zip, "manifest.json", manifest(records, includeAudio, messages, batches))

            if (includeAudio) {
                records.forEach { record ->
                    val audio = File(record.filePath)
                    if (!audio.exists() || !audio.isFile) return@forEach
                    val entryName = "audio/" + buildString {
                        append(record.sessionId)
                        append("-s").append(record.segmentIndex + 1)
                        append("-").append(audio.name)
                    }
                    zip.putNextEntry(ZipEntry(entryName))
                    audio.inputStream().buffered().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                // I media dei messaggi importati (foto, audio WhatsApp) viaggiano con l'archivio:
                // un manifesto che non li dichiara non sarebbe verificabile.
                val packed = HashSet<String>()
                messages.forEach { msg ->
                    val path = msg.mediaPath ?: return@forEach
                    val mediaFile = File(path)
                    if (!mediaFile.exists() || !mediaFile.isFile) return@forEach
                    val entryName = mediaEntryName(msg, mediaFile)
                    if (!packed.add(entryName)) return@forEach
                    zip.putNextEntry(ZipEntry(entryName))
                    mediaFile.inputStream().buffered().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        return zipFile
    }

    /** Nome stabile e univoco per un media dentro lo ZIP. */
    private fun mediaEntryName(msg: MessageEntity, file: File): String =
        "messages/media/${msg.importId}-${msg.id}-${file.name}"

    fun csv(records: List<RecordingEntity>): String = CsvEncoder.document(
        header = listOf(
            "session_id", "shift_id", "data_ora", "durata_ms", "numero", "contatto",
            "origine_contatto", "motore", "sorgente", "segmento", "interrotta",
            "dimensione_byte", "sha256", "etichette", "file", "note",
            "gruppo_sessione", "titolo_sessione",
        ),
        rows = records.map { record ->
            listOf(
                record.sessionId,
                record.shiftId,
                isoDateTime(record.startedAtEpochMs),
                record.durationMs.toString(),
                record.phoneNumber,
                record.contactName,
                record.contactSource,
                record.engine,
                record.source,
                (record.segmentIndex + 1).toString(),
                if (record.interrupted) "si" else "no",
                record.fileSizeBytes.toString(),
                record.sha256,
                record.labelList.joinToString(", "),
                record.filePath,
                record.notes,
                record.liveGroupId,
                record.liveTitle,
            )
        },
    )

    fun json(records: List<RecordingEntity>): String {
        val root = JSONObject()
        root.put("schema", "shiftrecorder.vault.v1")
        root.put("exported_at", isoDateTime(System.currentTimeMillis()))
        root.put("count", records.size)
        val array = JSONArray()
        records.forEach { record ->
            val item = JSONObject()
            item.put("sessionId", record.sessionId)
            item.put("shiftId", record.shiftId)
            item.put("startedAt", isoDateTime(record.startedAtEpochMs))
            item.put("endedAt", isoDateTime(record.endedAtEpochMs))
            item.put("durationMs", record.durationMs)
            item.put("phoneNumber", record.phoneNumber ?: JSONObject.NULL)
            item.put("contactName", record.contactName ?: JSONObject.NULL)
            item.put("contactSource", record.contactSource ?: JSONObject.NULL)
            item.put("engine", record.engine)
            item.put("source", record.source)
            item.put("segmentIndex", record.segmentIndex)
            item.put("interrupted", record.interrupted)
            item.put("fileSizeBytes", record.fileSizeBytes)
            item.put("sha256", record.sha256)
            item.put("labels", JSONArray(record.labelList))
            item.put("liveGroupId", record.liveGroupId ?: JSONObject.NULL)
            item.put("liveTitle", record.liveTitle ?: JSONObject.NULL)
            item.put("filePath", record.filePath)
            item.put("notes", record.notes ?: JSONObject.NULL)
            array.put(item)
        }
        root.put("recordings", array)
        return root.toString(2)
    }

    fun messagesCsv(messages: List<MessageEntity>): String = CsvEncoder.document(
        header = listOf(
            "tipo", "thread", "mittente", "direzione", "data_ora", "testo",
            "media", "nome_media", "sha256_media", "byte_media", "etichette", "import_id",
        ),
        rows = messages.map { message ->
            listOf(
                message.kind,
                message.threadTitle,
                message.sender,
                if (message.outgoing) "uscita" else "entrata",
                isoDateTime(message.sentAtEpochMs),
                message.body,
                if (message.media) "si" else "no",
                message.mediaName,
                message.mediaSha256,
                message.mediaBytes.toString(),
                message.labelList.joinToString(", "),
                message.importId.toString(),
            )
        },
    )

    fun messagesJson(messages: List<MessageEntity>): String {
        val root = JSONArray()
        messages.forEach { message ->
            root.put(
                JSONObject().apply {
                    put("kind", message.kind)
                    put("thread", message.threadTitle)
                    put("sender", message.sender ?: JSONObject.NULL)
                    put("outgoing", message.outgoing)
                    put("sent_at", isoDateTime(message.sentAtEpochMs))
                    put("body", message.body)
                    put("media", message.media)
                    put("media_name", message.mediaName ?: JSONObject.NULL)
                    put("media_kind", message.mediaKind ?: JSONObject.NULL)
                    put("media_mime", message.mediaMime ?: JSONObject.NULL)
                    put("media_sha256", message.mediaSha256 ?: JSONObject.NULL)
                    put("labels", JSONArray(message.labelList))
                    put("import_id", message.importId)
                },
            )
        }
        return root.toString(2)
    }

    private fun manifest(
        records: List<RecordingEntity>,
        includeAudio: Boolean,
        messages: List<MessageEntity> = emptyList(),
        batches: List<ImportBatchEntity> = emptyList(),
    ): String {
        // Il manifest dichiara solo cio' che parte davvero nell'archivio: un file assente
        // non deve comparire con un hash che non e' verificabile. (SR-05)
        val root = JSONObject()
        root.put("schema", "shiftrecorder.manifest.v1")
        root.put("generated_at", isoDateTime(System.currentTimeMillis()))
        root.put("audio_included", includeAudio)
        val items = JSONArray()
        val declared = if (includeAudio) records.filter { File(it.filePath).isFile } else records
        declared.forEach { record ->
            val item = JSONObject()
            item.put("sessionId", record.sessionId)
            item.put("fileName", File(record.filePath).name)
            item.put("sha256", record.sha256)
            item.put("sizeBytes", record.fileSizeBytes)
            items.put(item)
        }
        root.put("files", items)
        root.put("messages_count", messages.size)
        val media = JSONArray()
        messages.forEach { msg ->
            val path = msg.mediaPath ?: return@forEach
            val file = File(path)
            if (!file.isFile) return@forEach
            media.put(
                JSONObject().apply {
                    put("entry", mediaEntryName(msg, file))
                    put("sha256", msg.mediaSha256 ?: ForensicHasher.sha256(file))
                    put("sizeBytes", file.length())
                },
            )
        }
        root.put("media", media)
        val imports = JSONArray()
        batches.forEach { batch ->
            imports.put(
                JSONObject().apply {
                    put("kind", batch.kind)
                    put("source_name", batch.sourceName)
                    put("source_sha256", batch.sourceSha256)
                    put("source_bytes", batch.sourceBytes)
                    put("entries", batch.entryCount)
                    put("imported_at", isoDateTime(batch.importedAtEpochMs))
                },
            )
        }
        root.put("imports", imports)
        return root.toString(2)
    }

    private fun putText(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun isoDateTime(epochMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date(epochMs))
}
