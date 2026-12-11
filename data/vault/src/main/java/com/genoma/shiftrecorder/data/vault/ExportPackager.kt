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
import java.util.zip.ZipFile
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

data class FascicoloSpec(
    val subject: String,
    val counterparty: String,
    val fromEpochMs: Long? = null,
    val toEpochMs: Long? = null,
    val producedAtEpochMs: Long = System.currentTimeMillis(),
)

private data class FascicoloElement(
    val index: Int,
    val timestampEpochMs: Long,
    val tieBreaker: String,
    val kind: String,
    val origin: String,
    val title: String,
    val metricLabel: String,
    val zipPath: String?,
    val mime: String,
    val bytes: Long,
    val sha256: String,
    val addedAtEpochMs: Long,
    val labels: List<String>,
)

/**
 * Export del vault verso un archivio ZIP autosufficiente:
 * CSV (foglio di calcolo), JSON (integrazione), manifest con gli hash, proof OpenTimestamps (.ots)
 * opzionale sul digest SHA-256 del manifest, fascicolo legale e audio/media originali.
 */
object ExportPackager {

    /** Percorso del log di cattura dentro lo ZIP: e' diagnostica, non prova forense. */
    const val DIAGNOSTICS_ENTRY = "diagnostica/capture.log"

    fun exportFascicolo(
        spec: FascicoloSpec,
        records: List<RecordingEntity>,
        messages: List<MessageEntity> = emptyList(),
        outputDir: File,
        baseName: String? = null,
        batches: List<ImportBatchEntity> = emptyList(),
        enableOpenTimestamps: Boolean = false,
        otsCalendars: List<String> = OpenTimestampsProver.DEFAULT_CALENDARS,
        otsTransport: ((calendarUrl: String, digest32: ByteArray) -> ByteArray?)? = null,
    ): File = export(
        records = records,
        outputDir = outputDir,
        includeAudio = true,
        baseName = baseName ?: ArchiveNaming.forContact(spec.counterparty),
        includeCsv = true,
        includeJson = true,
        includeManifest = true,
        messages = messages,
        batches = batches,
        filter = ExportFilter.DEFAULT_FILTER,
        enableOpenTimestamps = enableOpenTimestamps,
        otsCalendars = otsCalendars,
        otsTransport = otsTransport,
        fascicolo = spec,
    )

    /**
     * Esporta una segnalazione (`CaseEntity` + `CaseItemEntity` append-only) nello stesso formato
     * fascicolo ZIP (`FASCICOLO.txt` + `manifest.json` + `manifest.json.sha256` + file originali),
     * senza alcuna ricodifica o conversione dei file.
     */
    fun exportCaseFascicolo(
        caseEntity: CaseEntity,
        items: List<CaseItemEntity>,
        outputDir: File,
        subject: String = caseEntity.title,
        baseName: String? = null,
        enableOpenTimestamps: Boolean = false,
        otsCalendars: List<String> = OpenTimestampsProver.DEFAULT_CALENDARS,
        otsTransport: ((calendarUrl: String, digest32: ByteArray) -> ByteArray?)? = null,
    ): File {
        outputDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val prefix = baseName?.let { ArchiveNaming.sanitize(it) }
            ?: "testimone-segnalazione-${ArchiveNaming.sanitize(caseEntity.title)}-$stamp"
        var zipFile = File(outputDir, "$prefix.zip")
        var suffix = 1
        while (zipFile.exists()) {
            zipFile = File(outputDir, "$prefix-${suffix++}.zip")
        }

        val sortedItems = items.sortedWith(
            compareBy<CaseItemEntity> { it.addedAtEpochMs }.thenBy { it.id },
        )
        val producedAt = System.currentTimeMillis()
        val spec = FascicoloSpec(
            subject = subject,
            counterparty = "${caseEntity.target} (${caseEntity.id})",
            fromEpochMs = sortedItems.minOfOrNull { it.addedAtEpochMs },
            toEpochMs = sortedItems.maxOfOrNull { it.addedAtEpochMs },
            producedAtEpochMs = producedAt,
        )

        val resolvedEntries = sortedItems.mapIndexed { idx, item ->
            val index = idx + 1
            val sourceFile = File(item.sourceRef).takeIf { it.exists() && it.isFile }
            val zipPath = sourceFile?.let { caseItemEntryName(index, item, it) }
            val labels = buildList {
                item.label?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            }
            val title = buildString {
                append(item.label?.trim()?.takeIf { it.isNotEmpty() } ?: sourceFile?.name ?: item.sourceRef)
                item.notes?.trim()?.takeIf { it.isNotEmpty() }?.let { append(" — ").append(it) }
            }
            Triple(
                item,
                sourceFile,
                FascicoloElement(
                    index = index,
                    timestampEpochMs = item.addedAtEpochMs,
                    tieBreaker = "2:${caseEntity.id}:${item.id}:${item.sha256}",
                    kind = item.kind,
                    origin = "${item.origin}:${item.sourceRef}",
                    title = title,
                    metricLabel = "${item.bytes} B",
                    zipPath = zipPath,
                    mime = item.mime,
                    bytes = item.bytes,
                    sha256 = item.sha256,
                    addedAtEpochMs = item.addedAtEpochMs,
                    labels = labels,
                ),
            )
        }
        val elements = resolvedEntries.map { it.third }
        val chainDocument = buildChainForElements(spec, elements)

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zip ->
            putText(
                zip,
                "FASCICOLO.txt",
                fascicoloDocument(
                    spec = spec,
                    elements = elements,
                    recordsCount = elements.count { it.kind == CaseItemEntity.KIND_AUDIO },
                    messagesCount = elements.count { it.kind != CaseItemEntity.KIND_AUDIO },
                ),
            )
            putText(zip, "case_items.csv", caseItemsCsv(sortedItems))
            putText(zip, "case_items.json", caseItemsJson(caseEntity, resolvedEntries))
            putText(zip, "chain.json", ChainOfCustody.toJsonString(chainDocument))

            val manifestJson = caseManifest(
                caseEntity = caseEntity,
                spec = spec,
                elements = elements,
                chainDocument = chainDocument,
            )
            val manifestBytes = manifestJson.toByteArray(Charsets.UTF_8)
            putBytes(zip, "manifest.json", manifestBytes)


            val digestHex = ForensicHasher.sha256(manifestBytes)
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

            resolvedEntries.forEach { (_, sourceFile, element) ->
                val file = sourceFile ?: return@forEach
                val entryName = element.zipPath ?: return@forEach
                zip.putNextEntry(ZipEntry(entryName))
                file.inputStream().buffered().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return zipFile
    }

    private fun caseItemEntryName(index: Int, item: CaseItemEntity, file: File): String {
        val safeName = ArchiveNaming.sanitize(file.nameWithoutExtension)
        val ext = file.extension.trim().lowercase(Locale.ROOT)
        val suffix = if (ext.isEmpty()) "" else ".$ext"
        return String.format(Locale.US, "items/%03d-%s-%s%s", index, item.kind, safeName, suffix)
    }

    private fun caseItemsCsv(items: List<CaseItemEntity>): String = CsvEncoder.document(
        header = listOf(
            "indice", "id", "origin", "kind", "mime", "sha256",
            "bytes", "added_at", "source_ref", "label", "notes",
        ),
        rows = items.mapIndexed { idx, item ->
            listOf(
                (idx + 1).toString(),
                item.id.toString(),
                item.origin,
                item.kind,
                item.mime,
                item.sha256,
                item.bytes.toString(),
                isoDateTime(item.addedAtEpochMs),
                item.sourceRef,
                item.label,
                item.notes,
            )
        },
    )

    private fun caseItemsJson(
        caseEntity: CaseEntity,
        entries: List<Triple<CaseItemEntity, File?, FascicoloElement>>,
    ): String {
        val root = JSONObject().apply {
            put("schema", "shiftrecorder.case.v1")
            put("id", caseEntity.id)
            put("title", caseEntity.title)
            put("target", caseEntity.target)
            put("status", caseEntity.status)
            put("contactKey", caseEntity.contactKey ?: JSONObject.NULL)
            put("groupId", caseEntity.groupId ?: JSONObject.NULL)
            put("createdAtEpochMs", caseEntity.createdAtEpochMs)
            put("updatedAtEpochMs", caseEntity.updatedAtEpochMs)
        }
        val array = JSONArray()
        entries.forEach { (item, _, element) ->
            array.put(
                JSONObject().apply {
                    put("index", element.index)
                    put("id", item.id)
                    put("origin", item.origin)
                    put("kind", item.kind)
                    put("mime", item.mime)
                    put("sha256", item.sha256)
                    put("bytes", item.bytes)
                    put("addedAtEpochMs", item.addedAtEpochMs)
                    put("addedAt", isoDateTime(item.addedAtEpochMs))
                    put("sourceRef", item.sourceRef)
                    put("entry", element.zipPath ?: JSONObject.NULL)
                    put("label", item.label ?: JSONObject.NULL)
                    put("notes", item.notes ?: JSONObject.NULL)
                },
            )
        }
        root.put("items", array)
        return root.toString(2)
    }

    private fun caseManifest(
        caseEntity: CaseEntity,
        spec: FascicoloSpec,
        elements: List<FascicoloElement>,
        chainDocument: ChainOfCustody.ChainDocument,
    ): String {
        val root = JSONObject()
        root.put("schema", "shiftrecorder.manifest.v1")
        root.put("format", "fascicolo")
        root.put("generated_at", isoDateTime(spec.producedAtEpochMs))
        root.put("audio_included", true)
        root.put(
            "case",
            JSONObject().apply {
                put("id", caseEntity.id)
                put("title", caseEntity.title)
                put("target", caseEntity.target)
                put("status", caseEntity.status)
                put("contactKey", caseEntity.contactKey ?: JSONObject.NULL)
                put("groupId", caseEntity.groupId ?: JSONObject.NULL)
                put("createdAtEpochMs", caseEntity.createdAtEpochMs)
                put("updatedAtEpochMs", caseEntity.updatedAtEpochMs)
            },
        )
        root.put(
            "fascicolo",
            JSONObject().apply {
                put("subject", spec.subject)
                put("counterparty", spec.counterparty)
                put("from_epoch_ms", spec.fromEpochMs ?: JSONObject.NULL)
                put("to_epoch_ms", spec.toEpochMs ?: JSONObject.NULL)
                put("produced_at", isoDateTime(spec.producedAtEpochMs))
            },
        )
        val elementsArray = JSONArray()
        elements.forEach { el ->
            elementsArray.put(
                JSONObject().apply {
                    put("index", el.index)
                    put("path", el.zipPath ?: JSONObject.NULL)
                    put("kind", el.kind)
                    put("mime", el.mime)
                    put("bytes", el.bytes)
                    put("sha256", el.sha256)
                    put("addedAtEpochMs", el.addedAtEpochMs)
                    put("occurredAtEpochMs", el.timestampEpochMs)
                    put("origin", el.origin)
                    put("labels", JSONArray(el.labels))
                },
            )
        }
        root.put("elements", elementsArray)
        root.put("chain", ChainOfCustody.toJsonObject(chainDocument))
        root.put("chainRoot", chainDocument.chainRoot)
        root.put(
            "totals",
            JSONObject().apply {
                put("elements", elements.size)
                put("audio", elements.count { it.kind == CaseItemEntity.KIND_AUDIO })
                put("text", elements.count { it.kind == CaseItemEntity.KIND_TEXT })
                put("image", elements.count { it.kind == CaseItemEntity.KIND_IMAGE })
                put("video", elements.count { it.kind == CaseItemEntity.KIND_VIDEO })
                put("document", elements.count { it.kind == CaseItemEntity.KIND_DOCUMENT })
                put("bytes", elements.sumOf { it.bytes })
            },
        )
        return root.toString(2)
    }

    /**
     * Verifica offline la catena di custodia contenuta nello ZIP esportato (`chain.json`,
     * coerenza con `manifest.json` se presente e impronta SHA-256/dimensione di ciascun
     * file allegato nello ZIP), senza accesso al database ne' alla rete.
     */
    fun verifyFascicoloChain(zipFile: File): ChainOfCustody.ChainReport {
        if (!zipFile.exists() || !zipFile.isFile) {
            return ChainOfCustody.ChainReport(
                ok = false,
                checkedCount = 0,
                chainRoot = "",
                firstBrokenIndex = 0,
                reason = "archivio ZIP non trovato: ${zipFile.absolutePath}",
            )
        }

        return runCatching {
            ZipFile(zipFile).use { zip ->
                val chainEntry = zip.getEntry("chain.json")
                    ?: return@use ChainOfCustody.ChainReport(
                        ok = false,
                        checkedCount = 0,
                        chainRoot = "",
                        firstBrokenIndex = 0,
                        reason = "chain.json assente nell'archivio",
                    )
                val chainRaw = zip.getInputStream(chainEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val chainDoc = ChainOfCustody.fromJsonString(chainRaw)

                val baseReport = ChainOfCustody.verify(
                    entries = chainDoc.entries,
                    seed = chainDoc.seed,
                    expectedRoot = chainDoc.chainRoot,
                )
                if (!baseReport.ok) {
                    return@use baseReport
                }

                val manifestEntry = zip.getEntry("manifest.json")
                if (manifestEntry != null) {
                    val manifestRaw = zip.getInputStream(manifestEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val manifestJson = JSONObject(manifestRaw)
                    if (manifestJson.has("chainRoot")) {
                        val manifestRoot = manifestJson.optString("chainRoot", "").trim()
                        if (!manifestRoot.equals(chainDoc.chainRoot, ignoreCase = true)) {
                            return@use ChainOfCustody.ChainReport(
                                ok = false,
                                checkedCount = chainDoc.entries.size,
                                chainRoot = chainDoc.chainRoot,
                                firstBrokenIndex = (chainDoc.entries.size - 1).coerceAtLeast(0),
                                expectedHash = chainDoc.chainRoot,
                                actualHash = manifestRoot,
                                reason = "chainRoot in manifest.json diverso da chain.json",
                            )
                        }
                    }
                    if (manifestJson.has("chain") && !manifestJson.isNull("chain")) {
                        val embeddedDoc = ChainOfCustody.fromJsonObject(manifestJson.getJSONObject("chain"))
                        val embeddedReport = ChainOfCustody.verify(
                            entries = embeddedDoc.entries,
                            seed = embeddedDoc.seed,
                            expectedRoot = embeddedDoc.chainRoot,
                        )
                        if (!embeddedReport.ok) {
                            return@use embeddedReport
                        }
                        if (!embeddedDoc.chainRoot.equals(chainDoc.chainRoot, ignoreCase = true) ||
                            embeddedDoc.entries.size != chainDoc.entries.size
                        ) {
                            return@use ChainOfCustody.ChainReport(
                                ok = false,
                                checkedCount = chainDoc.entries.size,
                                chainRoot = chainDoc.chainRoot,
                                firstBrokenIndex = 0,
                                expectedHash = chainDoc.chainRoot,
                                actualHash = embeddedDoc.chainRoot,
                                reason = "catena in manifest.json incoerente con chain.json",
                            )
                        }
                    }
                }

                chainDoc.entries.forEachIndexed { idx, entry ->
                    val relPath = entry.path?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
                    val packedEntry = zip.getEntry(relPath)
                        ?: return@use ChainOfCustody.ChainReport(
                            ok = false,
                            checkedCount = idx,
                            chainRoot = entry.prevHash,
                            firstBrokenIndex = idx,
                            expectedHash = entry.sha256,
                            actualHash = "<missing:$relPath>",
                            reason = "file allegato mancante nello ZIP: $relPath",
                        )
                    val packedBytes = zip.getInputStream(packedEntry).use { it.readBytes() }
                    val actualFileSha = ForensicHasher.sha256(packedBytes)
                    if (!actualFileSha.equals(entry.sha256, ignoreCase = true)) {
                        return@use ChainOfCustody.ChainReport(
                            ok = false,
                            checkedCount = idx,
                            chainRoot = entry.prevHash,
                            firstBrokenIndex = idx,
                            expectedHash = entry.sha256,
                            actualHash = actualFileSha,
                            reason = "SHA-256 file nello ZIP non corrisponde alla catena per $relPath",
                        )
                    }
                    if (entry.bytes >= 0L && packedBytes.size.toLong() != entry.bytes) {
                        return@use ChainOfCustody.ChainReport(
                            ok = false,
                            checkedCount = idx,
                            chainRoot = entry.prevHash,
                            firstBrokenIndex = idx,
                            expectedHash = entry.bytes.toString(),
                            actualHash = packedBytes.size.toString(),
                            reason = "dimensione file nello ZIP non corrisponde alla catena per $relPath",
                        )
                    }
                }

                baseReport
            }
        }.getOrElse { err ->
            ChainOfCustody.ChainReport(
                ok = false,
                checkedCount = 0,
                chainRoot = "",
                firstBrokenIndex = 0,
                reason = "errore lettura ZIP/chain.json: ${err.message ?: err.javaClass.simpleName}",
            )
        }
    }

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
        fascicolo: FascicoloSpec? = null,
        diagnosticsLog: String? = null,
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
        val fascicoloElements = if (fascicolo != null) {
            buildFascicoloElements(
                records = filteredRecords,
                messages = filteredMessages,
                includeFiles = packMedia,
            )
        } else {
            emptyList()
        }
        val producedAt = fascicolo?.producedAtEpochMs ?: System.currentTimeMillis()
        val chainElements = if (fascicolo != null) {
            fascicoloElements
        } else {
            buildFascicoloElements(
                records = filteredRecords,
                messages = filteredMessages,
                includeFiles = packMedia,
            )
        }
        val chainSpec = fascicolo ?: FascicoloSpec(
            subject = "vault-export",
            counterparty = "${filter.source.wireValue}:${filter.type.wireValue}",
            producedAtEpochMs = producedAt,
        )
        val chainDocument = buildChainForElements(chainSpec, chainElements)

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zip ->
            if (fascicolo != null) {
                putText(
                    zip,
                    "FASCICOLO.txt",
                    fascicoloDocument(
                        spec = fascicolo,
                        elements = fascicoloElements,
                        recordsCount = filteredRecords.size,
                        messagesCount = filteredMessages.size,
                    ),
                )
            }
            if (filteredRecords.isNotEmpty() || filter.isDefault) {
                if (includeCsv) putText(zip, "recordings.csv", csv(filteredRecords))
                if (includeJson) putText(zip, "recordings.json", json(filteredRecords))
            }
            if (filteredMessages.isNotEmpty()) {
                if (includeCsv) putText(zip, "messages.csv", messagesCsv(filteredMessages))
                if (includeJson) putText(zip, "messages.json", messagesJson(filteredMessages))
            }
            if (includeManifest) {
                putText(zip, "chain.json", ChainOfCustody.toJsonString(chainDocument))
                val manifestJson = manifest(
                    records = filteredRecords,
                    includeAudio = packMedia,
                    messages = filteredMessages,
                    batches = filteredBatches,
                    filter = filter,
                    fascicolo = fascicolo,
                    fascicoloElements = fascicoloElements,
                    chainDocument = chainDocument,
                )
                val manifestBytes = manifestJson.toByteArray(Charsets.UTF_8)
                putBytes(zip, "manifest.json", manifestBytes)


                val digestHex = ForensicHasher.sha256(manifestBytes)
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

            // Log di cattura: viaggia fuori dal manifest forense (schema invariato) con la sua
            // impronta accanto, cosi' una chiamata non registrata si puo' diagnosticare senza root.
            if (!diagnosticsLog.isNullOrBlank()) {
                val logBytes = diagnosticsLog.toByteArray(Charsets.UTF_8)
                putBytes(zip, DIAGNOSTICS_ENTRY, logBytes)
                putText(
                    zip,
                    "$DIAGNOSTICS_ENTRY.sha256",
                    "${ForensicHasher.sha256(logBytes)}  capture.log\n",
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
                    put("thread_key", message.threadKey)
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

    private fun buildChainForElements(
        spec: FascicoloSpec,
        elements: List<FascicoloElement>,
    ): ChainOfCustody.ChainDocument {
        val seed = ChainOfCustody.seedFor(
            subject = spec.subject,
            counterparty = spec.counterparty,
            producedAtEpochMs = spec.producedAtEpochMs,
        )
        val inputs = elements.map { el ->
            ChainOfCustody.EntryInput(
                index = el.index,
                path = el.zipPath,
                sha256 = el.sha256,
                bytes = el.bytes,
                mime = el.mime,
                origin = el.origin,
                addedAtEpochMs = el.addedAtEpochMs,
            )
        }
        return ChainOfCustody.build(seed = seed, inputs = inputs)
    }

    private fun manifest(
        records: List<RecordingEntity>,
        includeAudio: Boolean,
        messages: List<MessageEntity> = emptyList(),
        batches: List<ImportBatchEntity> = emptyList(),
        filter: ExportFilter = ExportFilter.DEFAULT_FILTER,
        fascicolo: FascicoloSpec? = null,
        fascicoloElements: List<FascicoloElement> = emptyList(),
        chainDocument: ChainOfCustody.ChainDocument? = null,
    ): String {
        // Il manifest dichiara solo cio' che parte davvero nell'archivio: un file assente
        // non deve comparire con un hash che non e' verificabile. (SR-05)
        val root = JSONObject()
        root.put("schema", "shiftrecorder.manifest.v1")
        if (fascicolo != null) {
            root.put("format", "fascicolo")
        }
        root.put("generated_at", isoDateTime(fascicolo?.producedAtEpochMs ?: System.currentTimeMillis()))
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
        if (chainDocument != null) {
            root.put("chain", ChainOfCustody.toJsonObject(chainDocument))
            root.put("chainRoot", chainDocument.chainRoot)
        }
        if (fascicolo != null) {
            root.put(
                "fascicolo",
                JSONObject().apply {
                    put("subject", fascicolo.subject)
                    put("counterparty", fascicolo.counterparty)
                    put("from_epoch_ms", fascicolo.fromEpochMs ?: JSONObject.NULL)
                    put("to_epoch_ms", fascicolo.toEpochMs ?: JSONObject.NULL)
                    put("produced_at", isoDateTime(fascicolo.producedAtEpochMs))
                },
            )
            val elementsArray = JSONArray()
            fascicoloElements.forEach { el ->
                elementsArray.put(
                    JSONObject().apply {
                        put("index", el.index)
                        put("path", el.zipPath ?: JSONObject.NULL)
                        put("kind", el.kind)
                        put("mime", el.mime)
                        put("bytes", el.bytes)
                        put("sha256", el.sha256)
                        put("addedAtEpochMs", el.addedAtEpochMs)
                        put("occurredAtEpochMs", el.timestampEpochMs)
                        put("origin", el.origin)
                        put("labels", JSONArray(el.labels))
                    },
                )
            }
            root.put("elements", elementsArray)
            root.put(
                "totals",
                JSONObject().apply {
                    put("elements", fascicoloElements.size)
                    put("recordings", records.size)
                    put("messages", messages.size)
                    put("audio", fascicoloElements.count { it.kind == "audio" })
                    put("text", fascicoloElements.count { it.kind == "text" })
                    put("image", fascicoloElements.count { it.kind == "image" })
                    put("video", fascicoloElements.count { it.kind == "video" })
                    put("document", fascicoloElements.count { it.kind == "document" })
                    put("bytes", fascicoloElements.sumOf { it.bytes })
                    put("durationMs", records.sumOf { it.durationMs })
                },
            )
        }
        return root.toString(2)
    }


    private fun buildFascicoloElements(
        records: List<RecordingEntity>,
        messages: List<MessageEntity>,
        includeFiles: Boolean,
    ): List<FascicoloElement> {
        val raw = mutableListOf<FascicoloElement>()
        records.forEach { record ->
            val file = File(record.filePath)
            val hasFile = includeFiles && file.isFile
            val zipPath = if (hasFile) recordEntryName(record, file) else null
            val bytes = when {
                record.fileSizeBytes > 0L -> record.fileSizeBytes
                file.isFile -> file.length()
                else -> 0L
            }
            val sha = record.sha256.takeIf { it.isNotBlank() }
                ?: if (file.isFile) ForensicHasher.sha256(file) else ""
            val title = record.liveTitle?.takeIf { it.isNotBlank() }
                ?: record.contactName?.takeIf { it.isNotBlank() }
                ?: record.phoneNumber?.takeIf { it.isNotBlank() }
                ?: "Registrazione ${record.sessionId} (seg. ${record.segmentIndex + 1})"
            raw += FascicoloElement(
                index = 0,
                timestampEpochMs = record.startedAtEpochMs,
                tieBreaker = "0:${record.sessionId}:${record.segmentIndex}:${record.id}",
                kind = "audio",
                origin = "${record.source}/${record.engine}",
                title = title,
                metricLabel = "${record.durationMs} ms / $bytes B",
                zipPath = zipPath,
                mime = guessAudioMime(file.name),
                bytes = bytes,
                sha256 = sha,
                addedAtEpochMs = record.createdAtEpochMs,
                labels = Labels.parse(record.labels),
            )
        }
        messages.forEach { msg ->
            val mediaFile = msg.mediaPath?.let(::File)?.takeIf { it.isFile }
            val hasFile = includeFiles && mediaFile != null
            val zipPath = if (hasFile && mediaFile != null) mediaEntryName(msg, mediaFile) else null
            val bodyBytes = msg.body.toByteArray(Charsets.UTF_8)
            val bytes = when {
                mediaFile != null && msg.mediaBytes > 0L -> msg.mediaBytes
                mediaFile != null -> mediaFile.length()
                msg.mediaBytes > 0L -> msg.mediaBytes
                else -> bodyBytes.size.toLong()
            }
            val sha = when {
                !msg.mediaSha256.isNullOrBlank() -> msg.mediaSha256
                mediaFile != null -> ForensicHasher.sha256(mediaFile)
                msg.fingerprint.isNotBlank() -> msg.fingerprint
                else -> ForensicHasher.sha256(bodyBytes)
            }
            val effectiveKind = msg.effectiveMediaKind
            val mime = msg.mediaMime?.takeIf { it.isNotBlank() }
                ?: if (effectiveKind == "text") "text/plain; charset=utf-8" else "application/octet-stream"
            val direction = if (msg.outgoing) "uscita" else "entrata"
            val senderLabel = msg.sender?.takeIf { it.isNotBlank() } ?: msg.threadTitle
            val snippet = msg.body.replace('\n', ' ').trim().take(60)
            val title = if (msg.mediaName != null) {
                "${msg.mediaName} ($senderLabel, $direction)"
            } else {
                "$senderLabel ($direction): $snippet"
            }
            raw += FascicoloElement(
                index = 0,
                timestampEpochMs = msg.sentAtEpochMs,
                tieBreaker = "1:${msg.threadKey}:${msg.id}:${msg.fingerprint}",
                kind = effectiveKind,
                origin = "${msg.kind}:${msg.threadKey}",
                title = title,
                metricLabel = "$bytes B",
                zipPath = zipPath,
                mime = mime,
                bytes = bytes,
                sha256 = sha,
                addedAtEpochMs = msg.createdAtEpochMs,
                labels = Labels.parse(msg.labels),
            )
        }
        return raw
            .sortedWith(
                compareBy<FascicoloElement> { it.timestampEpochMs }
                    .thenBy { it.tieBreaker },
            )
            .mapIndexed { idx, el -> el.copy(index = idx + 1) }
    }

    private fun fascicoloDocument(
        spec: FascicoloSpec,
        elements: List<FascicoloElement>,
        recordsCount: Int,
        messagesCount: Int,
    ): String = buildString {
        val periodFrom = spec.fromEpochMs?.let(::isoDateTime)
            ?: elements.minOfOrNull { it.timestampEpochMs }?.let(::isoDateTime)
            ?: "n/d"
        val periodTo = spec.toEpochMs?.let(::isoDateTime)
            ?: elements.maxOfOrNull { it.timestampEpochMs }?.let(::isoDateTime)
            ?: "n/d"
        val totalBytes = elements.sumOf { it.bytes }

        appendLine("================================================================================")
        appendLine("FASCICOLO LEGALE — ARCHIVIO PROBATORIO SHIFTRECORDER")
        appendLine("================================================================================")
        appendLine()
        appendLine("COPERTINA")
        appendLine("---------")
        appendLine("Oggetto            : ${spec.subject}")
        appendLine("Controparte / Gruppo: ${spec.counterparty}")
        appendLine("Periodo            : $periodFrom -> $periodTo")
        appendLine("Totale elementi    : ${elements.size} (registrazioni: $recordsCount, messaggi: $messagesCount)")
        appendLine("Dimensione totale  : $totalBytes byte")
        appendLine("Data di produzione : ${isoDateTime(spec.producedAtEpochMs)}")
        appendLine()
        appendLine("INDICE NUMERATO")
        appendLine("---------------")
        if (elements.isEmpty()) {
            appendLine("(nessun elemento nel periodo selezionato)")
        } else {
            elements.forEach { el ->
                val pathLabel = el.zipPath ?: "(solo metadato/testo)"
                val tags = if (el.labels.isEmpty()) "" else " [${el.labels.joinToString(", ")}]"
                appendLine(
                    String.format(
                        Locale.US,
                        "%03d. [%s] %s | file=%s | sha256=%s%s",
                        el.index,
                        el.kind.uppercase(Locale.ROOT),
                        el.title,
                        pathLabel,
                        el.sha256,
                        tags,
                    ),
                )
            }
        }
        appendLine()
        appendLine("TIMELINE CRONOLOGICA")
        appendLine("--------------------")
        if (elements.isEmpty()) {
            appendLine("(nessun evento)")
        } else {
            elements.forEach { el ->
                val shortSha = el.sha256.take(16)
                appendLine(
                    String.format(
                        Locale.US,
                        "#%03d | %s | tipo=%-8s | origine=%s | %s | sha256=%s...",
                        el.index,
                        isoDateTime(el.timestampEpochMs),
                        el.kind,
                        el.origin,
                        el.metricLabel,
                        shortSha,
                    ),
                )
            }
        }
        appendLine()
        appendLine("NOTA DI VERIFICA INTEGRITA'")
        appendLine("--------------------------")
        appendLine("1. Ogni file allegato in audio/ e messages/media/ e' conservato bit-per-bit senza")
        appendLine("   ricodifica o conversione rispetto all'originale acquisito nel vault.")
        appendLine("2. Per verificare l'integrita' di ciascun elemento, ricalcolare l'impronta SHA-256")
        appendLine("   sul file estratto dallo ZIP (es. `sha256sum <path>` su Linux/macOS oppure")
        appendLine("   `Get-FileHash -Algorithm SHA256 <path>` su PowerShell) e confrontarla con il")
        appendLine("   campo `sha256` in `manifest.json` -> `elements[]` e nell'indice sopra.")
        appendLine("3. Verificare inoltre `manifest.json` contro `manifest.json.sha256` (e contro")
        appendLine("   `manifest.json.ots` tramite `ots verify manifest.json.ots`, se presente).")
    }

    private fun guessAudioMime(fileName: String): String =
        when (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "m4a", "mp4" -> "audio/mp4"
            "aac" -> "audio/aac"
            "mp3" -> "audio/mpeg"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "amr" -> "audio/amr"
            "3gp", "3ga" -> "audio/3gpp"
            "flac" -> "audio/flac"
            else -> "application/octet-stream"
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
