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
 * Filtri espliciti per l'export forense per fonte e tipo contenuto.
 * Nessuna conversione: solo selezione coerente di metadati e file originali.
 */
enum class ExportSourceFilter(val wireValue: String) {
    ALL("all"),
    CALLS("calls"),
    WHATSAPP("whatsapp"),
    ;

    companion object {
        fun parse(raw: String?): ExportSourceFilter {
            val v = raw?.trim()?.lowercase(Locale.ROOT) ?: return ALL
            return when (v) {
                "", "all", "tutti", "tutte" -> ALL
                "calls", "call", "chiamate", "chiamata", "voce" -> CALLS
                "whatsapp", "wa", "chat" -> WHATSAPP
                else -> throw IllegalArgumentException("Filtro source non valido: $raw")
            }
        }
    }
}

enum class ExportContentTypeFilter(val wireValue: String) {
    ALL("all"),
    TEXT("text"),
    AUDIO("audio"),
    VIDEO("video"),
    IMAGE("image"),
    DOCUMENT("document"),
    ;

    companion object {
        fun parse(raw: String?): ExportContentTypeFilter {
            val v = raw?.trim()?.lowercase(Locale.ROOT) ?: return ALL
            return when (v) {
                "", "all", "tutti", "tutte" -> ALL
                "text", "testo", "txt" -> TEXT
                "audio", "voce" -> AUDIO
                "video" -> VIDEO
                "image", "images", "immagine", "immagini", "foto", "photo" -> IMAGE
                "document", "documents", "documento", "documenti", "doc", "file" -> DOCUMENT
                else -> throw IllegalArgumentException("Filtro type non valido: $raw")
            }
        }
    }
}

data class ExportFilter(
    val source: ExportSourceFilter = ExportSourceFilter.ALL,
    val type: ExportContentTypeFilter = ExportContentTypeFilter.ALL,
) {
    val isDefault: Boolean
        get() = source == ExportSourceFilter.ALL && type == ExportContentTypeFilter.ALL

    fun allowsCalls(): Boolean =
        (source == ExportSourceFilter.ALL || source == ExportSourceFilter.CALLS) &&
            (type == ExportContentTypeFilter.ALL || type == ExportContentTypeFilter.AUDIO)

    fun allowsWhatsApp(): Boolean =
        source == ExportSourceFilter.ALL || source == ExportSourceFilter.WHATSAPP

    fun matchesMessage(message: MessageEntity): Boolean {
        if (!allowsWhatsApp()) return false
        if (!message.kind.equals("WHATSAPP", ignoreCase = true)) return false
        if (type == ExportContentTypeFilter.ALL) return true
        return message.effectiveMediaKind == type.wireValue
    }

    fun includesMediaFiles(): Boolean =
        type != ExportContentTypeFilter.TEXT

    companion object {
        val DEFAULT_FILTER: ExportFilter = ExportFilter()
    }
}

/**
 * Export del vault verso un archivio ZIP autosufficiente:
 * CSV (foglio di calcolo), JSON (integrazione), manifest con gli hash, proof OpenTimestamps (.ots)
 * opzionale sul digest SHA-256 del manifest e audio/media originali.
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
        filter: ExportFilter = ExportFilter.DEFAULT_FILTER,
        enableOpenTimestamps: Boolean = true,
        otsCalendars: List<String> = OpenTimestampsProver.DEFAULT_CALENDARS,
        otsTransport: ((calendarUrl: String, digest32: ByteArray) -> ByteArray?)? = null,
    ): File {
        outputDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val prefix = baseName?.let { ArchiveNaming.sanitize(it) } ?: "shift-vault-$stamp"
        var zipFile = File(outputDir, "$prefix.zip")
        var suffix = 1
        while (zipFile.exists()) {
            zipFile = File(outputDir, "$prefix-${suffix++}.zip")
        }

        val filteredRecords = if (filter.allowsCalls()) records else emptyList()
        val filteredMessages = messages.filter { filter.matchesMessage(it) }
        val usedBatchIds = filteredMessages.map { it.importId }.toSet()
        val filteredBatches = if (filteredMessages.isEmpty()) {
            emptyList()
        } else {
            batches.filter { it.id in usedBatchIds }
        }
        val packMedia = includeAudio && filter.includesMediaFiles()

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zip ->
            if (filteredRecords.isNotEmpty() || filter.isDefault) {
                if (includeCsv) putText(zip, "recordings.csv", csv(filteredRecords))
                if (includeJson) putText(zip, "recordings.json", json(filteredRecords))
            }
            if (filteredMessages.isNotEmpty()) {
                if (includeCsv) putText(zip, "messages.csv", messagesCsv(filteredMessages))
                if (includeJson) putText(zip, "messages.json", messagesJson(filteredMessages))
            }
            if (includeManifest) {
                val manifestJson = manifest(
                    records = filteredRecords,
                    includeAudio = packMedia,
                    messages = filteredMessages,
                    batches = filteredBatches,
                    filter = filter,
                )
                val manifestBytes = manifestJson.toByteArray(Charsets.UTF_8)
                putBytes(zip, "manifest.json", manifestBytes)

                val digestHex = OpenTimestampsProver.sha256Hex(manifestBytes)
                putText(zip, "manifest.json.sha256", "$digestHex  manifest.json\n")

                val otsResult = if (enableOpenTimestamps) {
                    OpenTimestampsProver.stamp(
                        manifestBytes = manifestBytes,
                        calendars = otsCalendars,
                        transport = otsTransport,
                    )
                } else {
                    OpenTimestampsProver.StampResult(
                        ok = false,
                        digestHex = digestHex,
                        status = "disabled",
                        reason = "opentimestamps disabilitato",
                    )
                }
                if (otsResult.ok && otsResult.otsBytes != null) {
                    putBytes(zip, "manifest.json.ots", otsResult.otsBytes)
                }
                putText(
                    zip,
                    "VERIFICA-OPENTIMESTAMPS.txt",
                    OpenTimestampsProver.verificationReadme(
                        manifestEntry = "manifest.json",
                        otsEntry = "manifest.json.ots",
                        digestHex = digestHex,
                        status = otsResult.status,
                        calendarUrl = otsResult.calendarUrl,
                    ),
                )
            }

            if (packMedia) {
                filteredRecords.forEach { record ->
                    val audio = File(record.filePath)
                    if (!audio.exists() || !audio.isFile) return@forEach
                    val entryName = recordEntryName(record, audio)
                    zip.putNextEntry(ZipEntry(entryName))
                    audio.inputStream().buffered().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                val packed = HashSet<String>()
                filteredMessages.forEach { msg ->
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

    private fun recordEntryName(record: RecordingEntity, audio: File): String =
        "audio/" + buildString {
            append(record.sessionId)
            append("-s").append(record.segmentIndex + 1)
            append("-").append(audio.name)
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
                    put("id", message.id)
                    put("kind", message.kind)
                    put("thread", message.threadTitle)
                    put("sender", message.sender ?: JSONObject.NULL)
                    put("outgoing", message.outgoing)
                    put("sent_at", isoDateTime(message.sentAtEpochMs))
                    put("body", message.body)
                    put("media", message.media)
                    put("media_name", message.mediaName ?: JSONObject.NULL)
                    put("media_kind", message.effectiveMediaKind)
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
        filter: ExportFilter = ExportFilter.DEFAULT_FILTER,
    ): String {
        // Il manifest dichiara solo cio' che parte davvero nell'archivio: un file assente
        // non deve comparire con un hash che non e' verificabile. (SR-05)
        val root = JSONObject()
        root.put("schema", "shiftrecorder.manifest.v1")
        root.put("generated_at", isoDateTime(System.currentTimeMillis()))
        root.put("audio_included", includeAudio)
        root.put(
            "filter",
            JSONObject().apply {
                put("source", filter.source.wireValue)
                put("type", filter.type.wireValue)
            },
        )
        val items = JSONArray()
        val declared = if (includeAudio) records.filter { File(it.filePath).isFile } else records
        declared.forEach { record ->
            val audio = File(record.filePath)
            val item = JSONObject()
            item.put("sessionId", record.sessionId)
            item.put("fileName", audio.name)
            if (includeAudio && audio.isFile) {
                item.put("entry", recordEntryName(record, audio))
            }
            item.put("sha256", record.sha256)
            item.put("sizeBytes", record.fileSizeBytes)
            items.put(item)
        }
        root.put("files", items)
        root.put("recordings_count", records.size)
        root.put("messages_count", messages.size)
        val media = JSONArray()
        if (includeAudio) {
            val seenEntries = HashSet<String>()
            messages.forEach { msg ->
                val path = msg.mediaPath ?: return@forEach
                val file = File(path)
                if (!file.isFile) return@forEach
                val entry = mediaEntryName(msg, file)
                if (!seenEntries.add(entry)) return@forEach
                media.put(
                    JSONObject().apply {
                        put("entry", entry)
                        put("messageId", msg.id)
                        put("mediaKind", msg.effectiveMediaKind)
                        put("sha256", msg.mediaSha256 ?: ForensicHasher.sha256(file))
                        put("sizeBytes", file.length())
                    },
                )
            }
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
        putBytes(zip, name, content.toByteArray(Charsets.UTF_8))
    }

    private fun putBytes(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun isoDateTime(epochMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date(epochMs))
}
