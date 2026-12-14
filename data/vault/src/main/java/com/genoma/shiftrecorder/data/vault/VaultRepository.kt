package com.genoma.shiftrecorder.data.vault

import android.content.Context
import com.genoma.shiftrecorder.data.vault.crypto.SecureFileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

data class RecordingDraft(
    val sessionId: String,
    val shiftId: String,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long,
    val phoneNumber: String?,
    val contactName: String?,
    val contactSource: String?,
    val engine: String,
    val source: String,
    val segmentIndex: Int,
    val interrupted: Boolean,
    val notes: String?,
    val file: File,
    val labels: List<String> = emptyList(),
    val callType: String = "UNKNOWN",
    val simSlot: Int = -1,
    val phoneAccount: String? = null,
    val metadataJson: String = "{}",
    val liveGroupId: String? = null,
    val liveTitle: String? = null,
)

data class CaseDetail(
    val case: CaseEntity,
    val items: List<CaseItemEntity>,
)

sealed class CaseItemSource {
    data class LocalFile(val file: File) : CaseItemSource()
    data class RawBytes(val data: ByteArray) : CaseItemSource()
    data class TextContent(val text: String) : CaseItemSource()
}

data class CaseItemDraft(
    val origin: String,
    val kind: String,
    val mime: String,
    val sourceRef: String,
    val source: CaseItemSource,
    val addedAtEpochMs: Long = System.currentTimeMillis(),
    val label: String? = null,
    val notes: String? = null,
)

data class AddCaseItemResult(
    val item: CaseItemEntity,
    val inserted: Boolean,
)

/**
 * Punto unico di accesso al vault. L'hash viene calcolato qui, alla scrittura,
 * cosi' nessun chiamante puo' dimenticarlo.
 */
class VaultRepository(
    private val dao: RecordingDao,
    private val messageDao: MessageDao,
    private val appContext: Context,
    private val folderDao: FolderDao? = null,
    private val caseDao: CaseDao? = null,
    private val syncDao: SyncDao? = null,
) {

    private val folders: FolderDao
        get() = requireNotNull(folderDao) { "folderDao non collegato" }

    private val cases: CaseDao
        get() = requireNotNull(caseDao) { "caseDao non collegato" }

    // Le regole dei fascicoli vivono in FoldersRepository: qui solo l'accesso dal vault.
    private val folderStore: FoldersRepository by lazy { FoldersRepository(folders) }

    fun observeFolders(): Flow<List<FolderEntity>> = folderStore.observeActive()

    suspend fun allFolders(): List<FolderEntity> = folders.all()

    suspend fun allFolderContacts(): List<FolderContactEntity> = folders.allContacts()

    fun observeFolderContacts(folderId: String): Flow<List<FolderContactEntity>> =
        folderStore.observeContacts(folderId)

    suspend fun ensureDefaultFolder(defaultName: String? = null): FolderEntity =
        folderStore.ensureDefault(defaultName ?: FoldersRepository.DEFAULT_NAME)

    suspend fun createFolder(name: String, colorIndex: Int, reserved: Boolean = false): FolderEntity =
        folderStore.create(name, colorIndex, reserved)

    suspend fun renameFolder(id: String, name: String, colorIndex: Int, reserved: Boolean) =
        folderStore.rename(id, name, colorIndex, reserved)

    suspend fun archiveFolder(id: String): Boolean = folderStore.archive(id)

    suspend fun assignContact(folderId: String, contactKey: String, contactKind: String) =
        folderStore.assign(folderId, contactKey, contactKind)

    suspend fun unassignContact(contactKey: String, contactKind: String) =
        folderStore.unassign(contactKey, contactKind)

    suspend fun folderOfContact(contactKey: String, contactKind: String): String? =
        folderStore.folderOf(contactKey, contactKind)

    fun observeAll(): Flow<List<RecordingEntity>> = dao.observeAll()

    suspend fun all(): List<RecordingEntity> = dao.all()

    /**
     * Completa i nomi mancanti e rinomina i file con etichetta generica, senza riscrivere l'audio.
     *
     * `lookup` restituisce il nome dalla rubrica per un numero (null se il numero non c'e').
     * Idempotente: al secondo giro non trova piu' nulla da fare.
     */
    suspend fun enrichRecordingNames(lookup: suspend (String) -> String?): Int =
        withContext(Dispatchers.IO) {
            val names = mutableMapOf<String, String?>()
            var changed = 0
            for (record in dao.all()) {
                var rowChanged = false

                val known = record.contactName?.takeIf { !ContactLabels.isGeneric(it) }
                val number = record.phoneNumber
                val fromBook = if (known == null && !number.isNullOrBlank()) {
                    names.getOrPut(number) { runCatching { lookup(number) }.getOrNull() }
                        ?.takeIf { !ContactLabels.isGeneric(it) }
                } else {
                    null
                }
                val contact = known ?: fromBook
                if (fromBook != null && fromBook != record.contactName) {
                    dao.updateContact(record.id, fromBook, "rubrica")
                    rowChanged = true
                }

                val plan = RecordingRenamer.plan(
                    current = File(record.filePath),
                    contactName = contact,
                    phoneNumber = record.phoneNumber,
                    fallbackTitle = record.source,
                )
                if (plan != null) {
                    val outcome = RecordingRenamer.apply(plan, record.sha256) { file ->
                        if (SecureFileStore.isEncrypted(file)) {
                            SecureFileStore.sha256Plaintext(file)
                        } else {
                            ForensicHasher.sha256(file)
                        }
                    }
                    if (outcome.ok) {
                        dao.updateFilePath(record.id, outcome.file.absolutePath)
                        rowChanged = true
                    }
                }

                if (rowChanged) changed++
            }
            changed
        }

    suspend fun insert(draft: RecordingDraft): Long = withContext(Dispatchers.IO) {
        // Un segmento senza byte non e' una prova: si scarta (e si rimuove il residuo)
        // invece di creare una riga con hash del vuoto.
        if (!draft.file.exists() || draft.file.length() <= 0L) {
            runCatching { draft.file.delete() }
            return@withContext -1L
        }
        val plaintextSize = SecureFileStore.plaintextLength(draft.file)
        val hash = if (SecureFileStore.isEncrypted(draft.file)) {
            SecureFileStore.sha256Plaintext(draft.file)
        } else {
            val rawSha = ForensicHasher.sha256(draft.file)
            SecureFileStore.encryptInPlace(draft.file, rawSha)
            rawSha
        }
        val durationMs = (draft.endedAtEpochMs - draft.startedAtEpochMs).coerceAtLeast(0L)
        // T-213: la durata positiva non prova che ci sia segnale. Si misura qui, una volta sola,
        // cosi' ogni percorso (chiamata, sessione libera, import) ha lo stesso verdetto.
        val quality = RecordingQuality.classify(plaintextSize, durationMs)
        val notes = if (quality.needsAttention) {
            listOfNotNull(draft.notes?.takeIf { it.isNotBlank() }, RecordingQuality.describe(quality))
                .joinToString(" · ")
        } else {
            draft.notes
        }
        val entity = RecordingEntity(
            sessionId = draft.sessionId,
            shiftId = draft.shiftId,
            startedAtEpochMs = draft.startedAtEpochMs,
            endedAtEpochMs = draft.endedAtEpochMs,
            durationMs = durationMs,
            phoneNumber = draft.phoneNumber,
            contactName = draft.contactName,
            contactSource = draft.contactSource,
            engine = draft.engine,
            source = draft.source,
            filePath = draft.file.absolutePath,
            fileSizeBytes = plaintextSize,
            sha256 = hash,
            segmentIndex = draft.segmentIndex,
            interrupted = draft.interrupted,
            notes = notes,
            createdAtEpochMs = System.currentTimeMillis(),
            labels = Labels.canonical(draft.labels),
            callType = draft.callType,
            simSlot = draft.simSlot,
            phoneAccount = draft.phoneAccount,
            metadataJson = draft.metadataJson,
            liveGroupId = draft.liveGroupId,
            liveTitle = draft.liveTitle,
            quality = quality.verdict.name,
            qualityBytesPerSecond = quality.bytesPerSecond,
        )
        val id = dao.insert(entity)
        // Il pannello deve sapere che esiste una registrazione nuova entro secondi, non entro
        // 15 minuti: si accoda SOLO il metadato (mai numero, contatto o audio) e si chiede subito
        // il push. Se l'utente non ha attivato il cloud, l'outbox resta fermo e nessuno contatta
        // nessun server.
        enqueueRecordingSync(entity)
        // La trascrizione non blocca il salvataggio: il worker decide se e come, e il vault
        // resta la prova anche se il motore on-device non e' pronto.
        if (id > 0L) TranscriptionTrigger.requestTranscribe(appContext, id, durationMs)
        id
    }

    /**
     * Accoda l'operazione di sync per una registrazione appena scritta. Non solleva mai: il vault
     * e' il dato, il cloud e' un di piu', quindi un errore di sync non puo' perdere la prova.
     */
    private suspend fun enqueueRecordingSync(entity: RecordingEntity) {
        val sync = syncDao ?: return
        runCatching {
            val seed = SyncEnqueue.forRecording(
                opId = java.util.UUID.randomUUID().toString(),
                sessionId = entity.sessionId,
                segmentIndex = entity.segmentIndex,
                payloadSha256 = entity.sha256,
            )
            sync.enqueue(
                SyncOutboxEntity(
                    opId = seed.opId,
                    entity = seed.entity,
                    entityId = seed.entityId,
                    op = seed.op,
                    version = seed.version,
                    payloadSha256 = seed.payloadSha256,
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            )
            SyncTrigger.requestPush(appContext)
        }.onFailure {
            android.util.Log.w("VaultRepository", "sync non accodato: ${it.message}")
        }
    }

    suspend fun count(): Int = dao.count()

    /** Percorsi dei file gia' indicizzati: serve al recupero dei segmenti rimasti su disco. */
    suspend fun indexedPaths(): Set<String> = withContext(Dispatchers.IO) {
        dao.all().mapNotNull { it.filePath?.takeIf { path -> path.isNotBlank() } }.toSet()
    }

    /** Registrazioni di una finestra temporale (giorno o mese), dal piu' recente. */
    suspend fun between(fromMs: Long, toMs: Long): List<RecordingEntity> = dao.between(fromMs, toMs)

    suspend fun export(
        includeAudio: Boolean = true,
        source: String? = null,
        type: String? = null,
        includeDiagnostics: Boolean = true,
    ): File = withContext(Dispatchers.IO) {
        val filter = ExportFilter(
            source = ExportSourceFilter.parse(source),
            type = ExportContentTypeFilter.parse(type),
        )
        val records = if (filter.allowsCalls()) dao.all() else emptyList()
        val messages = if (filter.allowsWhatsApp()) {
            messageDao.betweenByKind("WHATSAPP", Long.MIN_VALUE, Long.MAX_VALUE).filter { filter.matchesMessage(it) }
        } else {
            emptyList()
        }
        ExportPackager.export(
            records = records,
            outputDir = File(appContext.cacheDir, "exports"),
            includeAudio = includeAudio,
            messages = messages,
            batches = if (messages.isEmpty()) emptyList() else messageDao.batches(),
            filter = filter,
            diagnosticsLog = if (includeDiagnostics) captureLogText() else null,
        )
    }

    /**
     * Il registro di cattura vive nei file privati dell'app: senza questo, su un telefono non
     * rootato una chiamata non registrata non si puo' spiegare. Esportato in `diagnostica/`.
     */
    private fun captureLogText(): String? = runCatching {
        val file = File(appContext.filesDir, "logs/capture.log")
        if (file.exists() && file.isFile) file.readText() else null
    }.getOrNull()

    /**
     * Export di un sottoinsieme (giorno, contatto, selezione) con nome leggibile e
     * contenuto scelto: l'utente decide cosa portare con se'.
     */
    suspend fun exportSelection(
        records: List<RecordingEntity>,
        baseName: String,
        includeAudio: Boolean = true,
        includeCsv: Boolean = true,
        includeJson: Boolean = true,
        includeManifest: Boolean = true,
        messages: List<MessageEntity> = emptyList(),
        source: String? = null,
        type: String? = null,
    ): File = withContext(Dispatchers.IO) {
        val filter = ExportFilter(
            source = ExportSourceFilter.parse(source),
            type = ExportContentTypeFilter.parse(type),
        )
        ExportPackager.export(
            records = records,
            outputDir = File(appContext.cacheDir, "exports"),
            includeAudio = includeAudio,
            baseName = baseName,
            includeCsv = includeCsv,
            includeJson = includeJson,
            includeManifest = includeManifest,
            messages = messages,
            batches = if (messages.isEmpty()) emptyList() else messageDao.batches(),
            filter = filter,
        )
    }

    /**
     * Export di un intervallo [fromMs, toMs] dal calendario: raccoglie registrazioni e messaggi del
     * periodo filtrati per fonte (calls/whatsapp/all) e tipo (text/audio/video/image/document/all)
     * e include sempre il manifest SHA-256. Null se il periodo filtrato e' vuoto.
     */
    suspend fun exportRange(
        fromMs: Long,
        toMs: Long,
        baseName: String,
        includeAudio: Boolean = true,
        source: String? = null,
        type: String? = null,
    ): File? = withContext(Dispatchers.IO) {
        if (toMs < fromMs) return@withContext null
        val filter = ExportFilter(
            source = ExportSourceFilter.parse(source),
            type = ExportContentTypeFilter.parse(type),
        )
        val records = if (filter.allowsCalls()) dao.between(fromMs, toMs) else emptyList()
        val rangeMessages = if (filter.allowsWhatsApp()) {
            messageDao.betweenByKind("WHATSAPP", fromMs, toMs).filter { filter.matchesMessage(it) }
        } else {
            emptyList()
        }
        if (records.isEmpty() && rangeMessages.isEmpty()) return@withContext null
        exportSelection(
            records = records,
            baseName = baseName,
            includeAudio = includeAudio,
            messages = rangeMessages,
            source = filter.source.wireValue,
            type = filter.type.wireValue,
        )
    }

    data class ContactIntervalItems(
        val counterparty: String,
        val records: List<RecordingEntity>,
        val messages: List<MessageEntity>,
    ) {
        val isEmpty: Boolean get() = records.isEmpty() && messages.isEmpty()
    }

    /**
     * Raccoglie registrazioni e messaggi di un singolo contatto (numero/nome o threadKey)
     * nell'intervallo [fromMs, toMs], riusando [RecordingGrouping] senza duplicare regole.
     */
    suspend fun itemsForContact(
        contactQuery: String,
        fromMs: Long = Long.MIN_VALUE,
        toMs: Long = Long.MAX_VALUE,
        threadKey: String? = null,
    ): ContactIntervalItems = withContext(Dispatchers.IO) {
        if (toMs < fromMs) {
            return@withContext ContactIntervalItems(contactQuery, emptyList(), emptyList())
        }
        val normalizedPhone = RecordingGrouping.normalizeNumber(contactQuery)
        val rangeRecords = dao.between(fromMs, toMs)
        val matchedRecords = if (normalizedPhone != null) {
            rangeRecords.filter { RecordingGrouping.normalizeNumber(it.phoneNumber) == normalizedPhone }
        } else {
            val grouped = RecordingGrouping.byContact(rangeRecords)
            val target = contactQuery.trim().lowercase(Locale.ROOT)
            grouped.firstOrNull { g ->
                g.key.nameKey == target || g.displayName?.trim()?.lowercase(Locale.ROOT) == target
            }?.recordings ?: RecordingGrouping.search(rangeRecords, contactQuery)
        }.sortedBy { it.startedAtEpochMs }

        val targetLower = contactQuery.trim().lowercase(Locale.ROOT)
        val matchedMessages = if (!threadKey.isNullOrBlank()) {
            messageDao.byThread(threadKey)
                .filter { it.sentAtEpochMs in fromMs until toMs }
        } else {
            messageDao.between(fromMs, toMs).filter { msg ->
                msg.threadKey.equals(contactQuery, ignoreCase = true) ||
                    msg.threadTitle.trim().lowercase(Locale.ROOT) == targetLower ||
                    msg.sender?.trim()?.lowercase(Locale.ROOT) == targetLower ||
                    (normalizedPhone != null && RecordingGrouping.normalizeNumber(msg.sender) == normalizedPhone)
            }
        }
        val label = RecordingGrouping.byContact(matchedRecords).firstOrNull()?.displayName
            ?: matchedMessages.firstOrNull()?.threadTitle
            ?: contactQuery
        ContactIntervalItems(
            counterparty = label,
            records = matchedRecords,
            messages = matchedMessages,
        )
    }

    /**
     * Raccoglie registrazioni e messaggi di un gruppo/cartella (folderId) o gruppo live
     * nell'intervallo [fromMs, toMs], incrociando i contatti assegnati al fascicolo.
     */
    suspend fun itemsForGroup(
        groupId: String,
        fromMs: Long = Long.MIN_VALUE,
        toMs: Long = Long.MAX_VALUE,
    ): ContactIntervalItems = withContext(Dispatchers.IO) {
        if (toMs < fromMs) {
            return@withContext ContactIntervalItems(groupId, emptyList(), emptyList())
        }
        val rangeRecords = dao.between(fromMs, toMs)
        val rangeMessages = messageDao.between(fromMs, toMs)
        val folder = folderDao?.all()?.firstOrNull { it.id == groupId }
        val assignedContacts = folderDao?.allContacts()?.filter { it.folderId == groupId }.orEmpty()

        if (assignedContacts.isEmpty()) {
            val liveRecords = rangeRecords
                .filter { it.liveGroupId == groupId }
                .sortedBy { it.startedAtEpochMs }
            val threadMessages = rangeMessages.filter { it.threadKey == groupId }
            val title = folder?.name
                ?: liveRecords.firstNotNullOfOrNull { it.liveTitle }
                ?: threadMessages.firstOrNull()?.threadTitle
                ?: groupId
            return@withContext ContactIntervalItems(
                counterparty = title,
                records = liveRecords,
                messages = threadMessages,
            )
        }

        val phoneKeys = assignedContacts
            .filter { it.contactKind.equals("PHONE", ignoreCase = true) }
            .mapNotNull { RecordingGrouping.normalizeNumber(it.contactKey) }
            .toSet()
        val nameKeys = assignedContacts
            .filter { !it.contactKind.equals("PHONE", ignoreCase = true) && !it.contactKind.equals("THREAD", ignoreCase = true) }
            .map { it.contactKey.trim().lowercase(Locale.ROOT) }
            .toSet()
        val threadKeys = assignedContacts
            .filter { it.contactKind.equals("THREAD", ignoreCase = true) }
            .map { it.contactKey.trim().lowercase(Locale.ROOT) }
            .toSet()

        val matchedRecords = rangeRecords.filter { rec ->
            val key = RecordingGrouping.keyOf(rec)
            (key.number != null && key.number in phoneKeys) ||
                (key.nameKey != null && key.nameKey in nameKeys) ||
                rec.liveGroupId == groupId
        }.sortedBy { it.startedAtEpochMs }

        val matchedMessages = rangeMessages.filter { msg ->
            msg.threadKey.lowercase(Locale.ROOT) in threadKeys ||
                msg.threadTitle.trim().lowercase(Locale.ROOT) in nameKeys ||
                (msg.sender != null && msg.sender.trim().lowercase(Locale.ROOT) in nameKeys) ||
                (msg.sender != null && RecordingGrouping.normalizeNumber(msg.sender) in phoneKeys)
        }

        ContactIntervalItems(
            counterparty = folder?.name ?: groupId,
            records = matchedRecords,
            messages = matchedMessages,
        )
    }

    /** Genera lo ZIP del fascicolo legale per un singolo contatto nell'intervallo [fromMs, toMs]. */
    suspend fun exportContactFascicolo(
        contactQuery: String,
        subject: String,
        fromMs: Long = Long.MIN_VALUE,
        toMs: Long = Long.MAX_VALUE,
        threadKey: String? = null,
        baseName: String? = null,
    ): File = withContext(Dispatchers.IO) {
        val items = itemsForContact(contactQuery, fromMs, toMs, threadKey)
        ExportPackager.exportFascicolo(
            spec = FascicoloSpec(
                subject = subject,
                counterparty = items.counterparty,
                fromEpochMs = fromMs.takeIf { it != Long.MIN_VALUE },
                toEpochMs = toMs.takeIf { it != Long.MAX_VALUE },
            ),
            records = items.records,
            messages = items.messages,
            outputDir = File(appContext.cacheDir, "exports"),
            baseName = baseName ?: ArchiveNaming.forContact(items.counterparty),
            batches = if (items.messages.isEmpty()) emptyList() else messageDao.batches(),
        )
    }

    /** Genera lo ZIP del fascicolo legale per un gruppo/cartella nell'intervallo [fromMs, toMs]. */
    suspend fun exportGroupFascicolo(
        groupId: String,
        subject: String,
        fromMs: Long = Long.MIN_VALUE,
        toMs: Long = Long.MAX_VALUE,
        baseName: String? = null,
    ): File = withContext(Dispatchers.IO) {
        val items = itemsForGroup(groupId, fromMs, toMs)
        ExportPackager.exportFascicolo(
            spec = FascicoloSpec(
                subject = subject,
                counterparty = items.counterparty,
                fromEpochMs = fromMs.takeIf { it != Long.MIN_VALUE },
                toEpochMs = toMs.takeIf { it != Long.MAX_VALUE },
            ),
            records = items.records,
            messages = items.messages,
            outputDir = File(appContext.cacheDir, "exports"),
            baseName = baseName ?: "testimone-gruppo-${ArchiveNaming.sanitize(items.counterparty)}",
            batches = if (items.messages.isEmpty()) emptyList() else messageDao.batches(),
        )
    }

    /** Genera lo ZIP del fascicolo legale per una segnalazione (`cases` + `case_items`). */
    suspend fun exportCaseFascicolo(
        caseId: String,
        subject: String? = null,
        baseName: String? = null,
    ): File = withContext(Dispatchers.IO) {
        val detail = requireNotNull(caseDetail(caseId)) { "Segnalazione non trovata: $caseId" }
        val resolvedSubject = subject?.trim()?.takeIf { it.isNotEmpty() } ?: detail.case.title
        ExportPackager.exportCaseFascicolo(
            caseEntity = detail.case,
            items = detail.items,
            subject = resolvedSubject,
            outputDir = File(appContext.cacheDir, "exports"),
            baseName = baseName ?: "testimone-segnalazione-${ArchiveNaming.sanitize(detail.case.title)}",
        )
    }

    // ---------------------------------------------------------------- segnalazioni append-only

    fun observeCases(): Flow<List<CaseEntity>> = cases.observeCases()

    suspend fun listCases(): List<CaseEntity> = withContext(Dispatchers.IO) {
        cases.listCases()
    }

    suspend fun caseDetail(caseId: String): CaseDetail? = withContext(Dispatchers.IO) {
        val entity = cases.caseById(caseId) ?: return@withContext null
        CaseDetail(
            case = entity,
            items = cases.itemsForCase(caseId),
        )
    }

    suspend fun itemsForCase(caseId: String): List<CaseItemEntity> = withContext(Dispatchers.IO) {
        cases.itemsForCase(caseId)
    }

    suspend fun createCase(
        title: String,
        target: String,
        contactKey: String? = null,
        groupId: String? = null,
        status: String = CaseEntity.STATUS_OPEN,
        id: String? = null,
    ): CaseEntity = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "Titolo segnalazione obbligatorio" }
        val cleanTarget = CaseEntity.normalizeTarget(target)
        val cleanStatus = status.trim().lowercase(Locale.ROOT).ifEmpty { CaseEntity.STATUS_OPEN }
        val now = System.currentTimeMillis()
        val entity = CaseEntity(
            id = id?.trim()?.takeIf { it.isNotEmpty() } ?: "case_${UUID.randomUUID()}",
            title = cleanTitle,
            target = cleanTarget,
            status = cleanStatus,
            contactKey = contactKey?.trim()?.takeIf { it.isNotEmpty() },
            groupId = groupId?.trim()?.takeIf { it.isNotEmpty() },
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        cases.insertCase(entity)
        entity
    }

    /**
     * Aggiunge in modo append-only un elemento alla segnalazione, calcolando lo SHA-256
     * tramite [ForensicHasher]. Se `(caseId, sha256)` esiste gia' nel caso, non inserisce
     * un duplicato e restituisce l'elemento esistente con `inserted = false`.
     */
    suspend fun addItem(caseId: String, draft: CaseItemDraft): AddCaseItemResult =
        withContext(Dispatchers.IO) {
            requireNotNull(cases.caseById(caseId)) { "Segnalazione non trovata: $caseId" }
            val origin = CaseItemEntity.normalizeOrigin(draft.origin)
            val kind = CaseItemEntity.normalizeKind(draft.kind)
            val mime = draft.mime.trim().ifEmpty { "application/octet-stream" }
            val sourceRef = draft.sourceRef.trim()
            require(sourceRef.isNotEmpty()) { "sourceRef obbligatorio" }

            val (sha256, bytes) = when (val src = draft.source) {
                is CaseItemSource.LocalFile -> {
                    require(src.file.exists() && src.file.isFile) {
                        "File sorgente inesistente: ${src.file.absolutePath}"
                    }
                    val logicalBytes = SecureFileStore.plaintextLength(src.file)
                    val digest = if (SecureFileStore.isEncrypted(src.file)) {
                        SecureFileStore.sha256Plaintext(src.file)
                    } else {
                        ForensicHasher.sha256(src.file)
                    }
                    digest to logicalBytes
                }

                is CaseItemSource.RawBytes -> {
                    ForensicHasher.sha256(src.data) to src.data.size.toLong()
                }

                is CaseItemSource.TextContent -> {
                    val raw = src.text.toByteArray(Charsets.UTF_8)
                    ForensicHasher.sha256(raw) to raw.size.toLong()
                }
            }

            cases.itemByHash(caseId, sha256)?.let { existing ->
                return@withContext AddCaseItemResult(item = existing, inserted = false)
            }

            val candidate = CaseItemEntity(
                caseId = caseId,
                origin = origin,
                kind = kind,
                mime = mime,
                sha256 = sha256,
                bytes = bytes,
                addedAtEpochMs = draft.addedAtEpochMs,
                sourceRef = sourceRef,
                label = draft.label?.trim()?.takeIf { it.isNotEmpty() },
                notes = draft.notes?.trim()?.takeIf { it.isNotEmpty() },
            )
            val rowId = cases.insertItem(candidate)
            if (rowId <= 0L) {
                val existing = requireNotNull(cases.itemByHash(caseId, sha256)) {
                    "Conflitto dedup non risolto per caseId=$caseId sha256=$sha256"
                }
                return@withContext AddCaseItemResult(item = existing, inserted = false)
            }

            cases.touchCase(caseId, System.currentTimeMillis())
            val saved = cases.itemById(rowId) ?: candidate.copy(id = rowId)
            AddCaseItemResult(item = saved, inserted = true)
        }

    /**
     * Aggiorna esclusivamente i metadati organizzativi (`label`, `notes`) di un item.
     * Non modifica mai `sha256`, `mime`, `sourceRef`, `bytes`, `kind`, `origin` o `addedAtEpochMs`.
     */
    suspend fun updateOrganizational(
        itemId: Long,
        label: String?,
        notes: String?,
    ): CaseItemEntity? = withContext(Dispatchers.IO) {
        val existing = cases.itemById(itemId) ?: return@withContext null
        val cleanLabel = label?.trim()?.takeIf { it.isNotEmpty() }
        val cleanNotes = notes?.trim()?.takeIf { it.isNotEmpty() }
        cases.updateOrganizational(itemId, cleanLabel, cleanNotes)
        cases.touchCase(existing.caseId, System.currentTimeMillis())
        cases.itemById(itemId)
    }

    suspend fun statsByYear(): List<YearStat> = dao.statsByYear()

    suspend fun totalBytes(): Long = dao.totalBytes()

    suspend fun byLabel(label: String): List<RecordingEntity> = dao.byLabel(Labels.normalize(label))

    /** Aggiunge un'etichetta senza toccare hash e audio. */
    suspend fun addLabel(id: Long, label: String): Boolean {
        val record = dao.all().firstOrNull { it.id == id } ?: return false
        val next = Labels.canonical(record.labelList + label)
        if (next == record.labels) return false
        dao.updateLabels(id, next)
        return true
    }

    suspend fun removeLabel(id: Long, label: String): Boolean {
        val record = dao.all().firstOrNull { it.id == id } ?: return false
        val next = Labels.canonical(record.labelList - Labels.normalize(label))
        dao.updateLabels(id, next)
        return true
    }

    /**
     * Cancellazione esplicita (mai automatica): rimuove righe e file audio.
     * Restituisce quante righe e quanti byte sono stati liberati davvero.
     */
    suspend fun deleteRecords(ids: Collection<Long>): Pair<Int, Long> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext 0 to 0L
        val targets = dao.all().filter { it.id in ids }
        var freed = 0L
        targets.forEach { record ->
            val file = File(record.filePath)
            if (file.exists() || SecureFileStore.sidecarFor(file).exists()) {
                freed += SecureFileStore.deleteSecurely(file)
            }
        }
        val removed = dao.deleteByIds(targets.map { it.id })
        removed to freed
    }

    /**
     * Migrazione idempotente at-rest di tutti i file esistenti nel vault (registrazioni e media
     * WhatsApp). Mantiene invariati path, dimensioni logiche e hash SHA-256 del plaintext.
     */
    suspend fun migrateVaultAtRest(): SecureFileStore.MigrationStats = withContext(Dispatchers.IO) {
        val targets = mutableListOf<Pair<File, String?>>()
        dao.all().forEach { rec ->
            targets += File(rec.filePath) to rec.sha256
        }
        messageDao.between(Long.MIN_VALUE, Long.MAX_VALUE).forEach { msg ->
            val path = msg.mediaPath?.takeIf { it.isNotBlank() }
            if (path != null) {
                targets += File(path) to msg.mediaSha256
            }
        }
        SecureFileStore.migrateFiles(targets)
    }

    /** Verifica che ogni audio dichiarato esista e che l'hash del plaintext corrisponda ancora. */
    suspend fun verifyIntegrity(): IntegrityReport = withContext(Dispatchers.IO) {
        val records = dao.all()
        var ok = 0
        var missing = 0
        var mismatch = 0
        records.forEach { record ->
            val file = File(record.filePath)
            val computedSha = runCatching { SecureFileStore.sha256Plaintext(file) }.getOrNull()
            when {
                !file.exists() -> missing++
                computedSha == null || !computedSha.equals(record.sha256, ignoreCase = true) -> mismatch++
                else -> ok++
            }
        }
        IntegrityReport(total = records.size, ok = ok, missing = missing, mismatch = mismatch)
    }

    // ---------------------------------------------------------------- messaggi (WhatsApp/SMS)

    fun observeMessages(): Flow<List<MessageEntity>> = messageDao.observeAll()

    fun observeThreads(): Flow<List<MessageCountByThread>> = messageDao.observeThreads()

    suspend fun messagesBetween(fromMs: Long, toMs: Long): List<MessageEntity> = messageDao.between(fromMs, toMs)

    suspend fun threadMessages(threadKey: String): List<MessageEntity> = messageDao.byThread(threadKey)

    suspend fun threadCountsBetween(fromMs: Long, toMs: Long): List<MessageCountByThread> =
        messageDao.threadsBetween(fromMs, toMs)

    suspend fun importBatches(): List<ImportBatchEntity> = messageDao.batches()

    suspend fun messageCount(): Int = messageDao.count()

    suspend fun messageBytes(): Long = messageDao.totalBodyBytes()

    /** Il messaggio e' stato aperto: il "non letto" e' un fatto dell'utente, non una deduzione. */
    suspend fun markMessageRead(id: Long, atMs: Long = System.currentTimeMillis()): Int =
        messageDao.markRead(id, atMs)

    suspend fun markThreadRead(threadKey: String, atMs: Long = System.currentTimeMillis()): Int =
        messageDao.markThreadRead(threadKey, atMs)

    suspend fun unreadMessages(kind: String? = null): Int =
        if (kind == null) messageDao.countUnread() else messageDao.countUnreadByKind(kind)

    /**
     * Import di un'esportazione WhatsApp (testo o ZIP con i media). Lo SHA-256 del file
     * importato resta nel batch: se lo stesso file viene reimportato non nasce un doppione.
     */
    suspend fun importWhatsApp(file: File, displayName: String? = null): ImportSummary =
        withContext(Dispatchers.IO) {
            val sha = ForensicHasher.sha256(file)
            messageDao.batchByHash(sha)?.let { existing ->
                return@withContext ImportSummary(
                    kind = existing.kind,
                    sourceName = existing.sourceName,
                    sourceSha256 = sha,
                    batchId = existing.id,
                    inserted = 0,
                    skippedDuplicates = existing.entryCount,
                    media = 0,
                    system = 0,
                    firstAtEpochMs = null,
                    lastAtEpochMs = null,
                )
            }

            val mediaDir = File(appContext.filesDir, "vault/messages/${System.currentTimeMillis()}")
            val extracted = WhatsAppArchive.extract(file, mediaDir)
            // Mai "WhatsApp": si usa il nome del contatto scelto, quello nel file, o il file stesso.
            val chatName = displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: WhatsAppExportParser.chatNameFromFileName(file.name)
                ?: file.name.substringBeforeLast('.').trim().ifBlank { ContactLabels.UNKNOWN }
            val parsed = WhatsAppExportParser.parse(extracted.text, chatName)
            val threadKey = "wa:" + chatName.lowercase(Locale.ROOT)

            // Cifra at-rest tutti i media estratti nello storage locale mantenendo invariati path e SHA-256
            extracted.media.values.distinctBy { it.file.absolutePath }.forEach { extractedMedia ->
                if (extractedMedia.file.exists() && extractedMedia.file.length() > 0L) {
                    SecureFileStore.encryptInPlace(extractedMedia.file, extractedMedia.sha256)
                }
            }

            val imported = parsed.messages.map { message ->
                // Il nome si cerca sempre: su iOS il media e' citato come "file.jpg (file attached)".
                val mediaName = WhatsAppArchive.mediaName(message.body)
                val media = mediaName?.let { extracted.media[WhatsAppArchive.mediaKey(it)] }
                ImportedMessage(
                    threadKey = threadKey,
                    threadTitle = chatName,
                    sender = message.sender,
                    outgoing = message.outgoing,
                    body = message.body,
                    media = message.media,
                    mediaName = mediaName,
                    mediaKind = (media?.file?.name ?: mediaName)?.let { MediaKinds.fromName(it)?.kind },
                    mediaMime = (media?.file?.name ?: mediaName)?.let { MediaKinds.fromName(it)?.mime },
                    mediaPath = media?.file?.absolutePath,
                    mediaSha256 = media?.sha256,
                    mediaBytes = media?.bytes ?: 0L,
                    system = message.system,
                    sentAtEpochMs = message.sentAtEpochMs,
                )
            }
            insertMessages("WHATSAPP", file.name, sha, extracted.sourceBytes, imported)
        }

    /** Import generico (SMS): il chiamante fornisce gia' thread e direzione. */
    suspend fun importMessages(
        kind: String,
        sourceName: String,
        sourceSha256: String,
        sourceBytes: Long,
        messages: List<ImportedMessage>,
    ): ImportSummary = withContext(Dispatchers.IO) {
        messageDao.batchByHash(sourceSha256)?.let { existing ->
            return@withContext ImportSummary(
                kind = existing.kind,
                sourceName = existing.sourceName,
                sourceSha256 = sourceSha256,
                batchId = existing.id,
                inserted = 0,
                skippedDuplicates = existing.entryCount,
                media = 0,
                system = 0,
                firstAtEpochMs = null,
                lastAtEpochMs = null,
            )
        }
        insertMessages(kind, sourceName, sourceSha256, sourceBytes, messages)
    }

    private suspend fun insertMessages(
        kind: String,
        sourceName: String,
        sourceSha256: String,
        sourceBytes: Long,
        messages: List<ImportedMessage>,
    ): ImportSummary {
        val now = System.currentTimeMillis()
        val batchId = messageDao.insertBatch(
            ImportBatchEntity(
                kind = kind,
                sourceName = sourceName,
                sourceSha256 = sourceSha256,
                sourceBytes = sourceBytes,
                entryCount = messages.size,
                importedAtEpochMs = now,
            ),
        )
        val rows = messages.map { message ->
            MessageEntity(
                kind = kind,
                threadKey = message.threadKey,
                threadTitle = message.threadTitle,
                sender = message.sender,
                outgoing = message.outgoing,
                body = message.body,
                media = message.media,
                mediaName = message.mediaName,
                mediaKind = message.mediaKind,
                mediaMime = message.mediaMime,
                mediaPath = message.mediaPath,
                mediaSha256 = message.mediaSha256,
                mediaBytes = message.mediaBytes,
                system = message.system,
                sentAtEpochMs = message.sentAtEpochMs,
                importId = batchId,
                fingerprint = ForensicHasher.sha256(
                    (
                        "$kind|${message.threadKey}|${message.sentAtEpochMs}|" +
                            "${message.sender.orEmpty()}|${message.outgoing}|${message.body}"
                        ).toByteArray(Charsets.UTF_8),
                ),
                labels = "",
                createdAtEpochMs = now,
            )
        }
        val inserted = messageDao.insertAll(rows).count { it > 0L }
        if (inserted > 0) enqueueMessageSync(sourceSha256)
        return ImportSummary(
            kind = kind,
            sourceName = sourceName,
            sourceSha256 = sourceSha256,
            batchId = batchId,
            inserted = inserted,
            skippedDuplicates = rows.size - inserted,
            media = rows.count { it.mediaPath != null },
            system = rows.count { it.system },
            firstAtEpochMs = rows.minOfOrNull { it.sentAtEpochMs },
            lastAtEpochMs = rows.maxOfOrNull { it.sentAtEpochMs },
        )
    }

    /**
     * Un solo metadato per import, non uno per messaggio: il pannello deve sapere che e' arrivato
     * un blocco di messaggi, non ricostruire il testo (che resta nel vault e nel ciphertext).
     */
    private suspend fun enqueueMessageSync(sourceSha256: String) {
        val sync = syncDao ?: return
        runCatching {
            sync.enqueue(
                SyncOutboxEntity(
                    opId = java.util.UUID.randomUUID().toString(),
                    entity = "message_meta",
                    entityId = "import:$sourceSha256".take(128),
                    op = "upsert",
                    version = 1,
                    payloadSha256 = sourceSha256.takeIf { it.length == 64 },
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            )
            SyncTrigger.requestPush(appContext)
        }.onFailure {
            android.util.Log.w("VaultRepository", "sync messaggi non accodato: ${it.message}")
        }
    }

    suspend fun delete(id: Long) = dao.deleteById(id)
}
