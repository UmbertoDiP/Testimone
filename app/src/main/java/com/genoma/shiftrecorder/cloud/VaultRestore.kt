package com.genoma.shiftrecorder.cloud

import com.genoma.shiftrecorder.data.backup.CloudRestoreEngine
import com.genoma.shiftrecorder.data.backup.MiniJsonParser
import com.genoma.shiftrecorder.data.backup.SyncOpWire
import com.genoma.shiftrecorder.data.vault.ForensicHasher
import com.genoma.shiftrecorder.data.vault.ImportedMessage
import com.genoma.shiftrecorder.data.vault.RecordingDraft
import com.genoma.shiftrecorder.data.vault.VaultRepository
import java.io.File
import java.time.OffsetDateTime

/**
 * Rimette nel vault cio' che il ripristino ha scaricato.
 *
 * Regola: un file che c'e' gia' (stessa impronta) non si reinserisce, quindi un
 * ripristino ripetuto non duplica le voci. Se un file del manifest non e' stato
 * scaricato, la voce non si inventa: si conta come mancante.
 * I tombstone ricevuti dal sync impediscono alle entita' eliminate di risorgere.
 */
object VaultRestore {

    data class TombstoneIndex(
        val recordings: Set<String> = emptySet(),
        val messages: Set<String> = emptySet(),
        val folders: Set<String> = emptySet(),
        val groups: Set<String> = emptySet(),
        val groupMembers: Set<String> = emptySet(),
        val assignments: Set<String> = emptySet(),
    ) {
        fun isEmpty(): Boolean =
            recordings.isEmpty() &&
                messages.isEmpty() &&
                folders.isEmpty() &&
                groups.isEmpty() &&
                groupMembers.isEmpty() &&
                assignments.isEmpty()

        companion object {
            fun fromOps(ops: List<SyncOpWire>): TombstoneIndex {
                val rec = LinkedHashSet<String>()
                val msg = LinkedHashSet<String>()
                val fld = LinkedHashSet<String>()
                val grp = LinkedHashSet<String>()
                val mbr = LinkedHashSet<String>()
                val asn = LinkedHashSet<String>()
                for (op in ops) {
                    if (!op.op.equals("delete", ignoreCase = true)) continue
                    val id = op.entityId.trim()
                    if (id.isEmpty()) continue
                    when (op.entity.trim().lowercase()) {
                        "recording_meta", "recording" -> rec += id.lowercase()
                        "message_meta", "message" -> msg += id.lowercase()
                        "folder" -> fld += id.lowercase()
                        "group" -> grp += id.lowercase()
                        "group_member" -> mbr += id.lowercase()
                        "assignment" -> asn += id.lowercase()
                    }
                }
                return TombstoneIndex(
                    recordings = rec,
                    messages = msg,
                    folders = fld,
                    groups = grp,
                    groupMembers = mbr,
                    assignments = asn,
                )
            }
        }
    }

    data class RestoreSignals(
        val rowsRestored: Int,
        val mediaPlayed: Boolean,
        val firstMediaPath: String?,
    )

    data class Summary(
        val recordings: Int = 0,
        val recordingsSkipped: Int = 0,
        val messages: Int = 0,
        val messagesSkipped: Int = 0,
        val folders: Int = 0,
        val media: Int = 0,
        val missing: Int = 0,
        val tombstonesSkipped: Int = 0,
        val restoredMediaPaths: List<String> = emptyList(),
        val signals: RestoreSignals = RestoreSignals(rowsRestored = 0, mediaPlayed = false, firstMediaPath = null),
    ) {
        val totalRowsRestored: Int get() = recordings + messages + folders
    }

    suspend fun apply(
        vault: VaultRepository,
        filesDir: File,
        restored: List<CloudRestoreEngine.RestoredFile>,
        tombstones: TombstoneIndex = TombstoneIndex(),
        mediaPlaybackProbe: ((File) -> Boolean)? = null,
    ): Summary {
        val byPath = restored.associateBy { it.path }
        val bySha = restored.groupBy { it.sha256.lowercase() }
        val existing = vault.all().map { it.sha256.lowercase() }.toHashSet()

        var recordings = 0
        var recordingsSkipped = 0
        var missing = 0
        var tombstonesSkipped = 0
        val restoredMediaPaths = LinkedHashSet<String>()

        val records = readJson(byPath["metadata/recordings.json"])
        val items = records?.get("recordings") as? List<*> ?: emptyList<Any?>()
        for (item in items) {
            val row = item as? Map<*, *> ?: continue
            val sha = (row["sha256"] as? String)?.lowercase()?.takeIf { it.length == 64 } ?: continue
            val sessionId = row["sessionId"] as? String ?: continue
            val segmentIndex = (row["segmentIndex"] as? Number)?.toInt() ?: 0
            val recKeys = listOf(
                sha,
                sessionId.lowercase(),
                "${sessionId.lowercase()}:$segmentIndex",
            )
            if (recKeys.any { it in tombstones.recordings }) {
                tombstonesSkipped += 1
                continue
            }
            if (sha in existing) {
                recordingsSkipped += 1
                continue
            }
            val source = bySha[sha]?.firstOrNull()
            if (source == null) {
                missing += 1
                continue
            }
            val fileName = File(source.path).name
            val dest = File(filesDir, "recordings/$sessionId-$fileName")
            if (!dest.isFile || dest.length() != source.file.length()) {
                dest.parentFile?.mkdirs()
                source.file.copyTo(dest, overwrite = true)
            }
            if (dest.isFile && dest.length() > 0L) {
                restoredMediaPaths += dest.absolutePath
            }
            val startedAt = isoToEpoch(row["startedAt"]) ?: continue
            val endedAt = isoToEpoch(row["endedAt"]) ?: startedAt
            val id = vault.insert(
                RecordingDraft(
                    sessionId = sessionId,
                    shiftId = (row["shiftId"] as? String) ?: sessionId,
                    startedAtEpochMs = startedAt,
                    endedAtEpochMs = endedAt,
                    phoneNumber = row["phoneNumber"] as? String,
                    contactName = row["contactName"] as? String,
                    contactSource = row["contactSource"] as? String,
                    engine = (row["engine"] as? String) ?: "RESTORE",
                    source = (row["source"] as? String) ?: "restore",
                    segmentIndex = segmentIndex,
                    interrupted = row["interrupted"] as? Boolean ?: false,
                    notes = row["notes"] as? String,
                    file = dest,
                    labels = (row["labels"] as? List<*>)
                        ?.mapNotNull { it as? String }
                        .orEmpty(),
                ),
            )
            if (id > 0) {
                recordings += 1
                existing += sha
            }
        }

        // I media si copiano nel vault prima dei messaggi, cosi' il messaggio punta a un file vero.
        val mediaRoot = File(filesDir, "vault/messages/restored")
        var media = 0
        val messages = readArray(byPath["metadata/messages.json"])
        val imported = ArrayList<ImportedMessage>(messages.size)
        for (item in messages) {
            val row = item as? Map<*, *> ?: continue
            val mediaSha = (row["media_sha256"] as? String)?.lowercase()
            val msgId = (row["id"] as? String)?.trim()?.lowercase()
            val tKey = threadKey(row)
            val msgKeys = buildList {
                if (!msgId.isNullOrEmpty()) add(msgId)
                if (!mediaSha.isNullOrEmpty()) add(mediaSha)
                add(tKey.lowercase())
            }
            if (msgKeys.any { it in tombstones.messages }) {
                tombstonesSkipped += 1
                continue
            }
            var mediaPath: String? = null
            if (mediaSha != null) {
                val source = bySha[mediaSha]?.firstOrNull()
                if (source != null) {
                    mediaRoot.mkdirs()
                    val dest = File(mediaRoot, File(source.path).name)
                    if (!dest.isFile) {
                        source.file.copyTo(dest, overwrite = false)
                        media += 1
                    }
                    mediaPath = dest.absolutePath
                    if (dest.isFile && dest.length() > 0L) {
                        restoredMediaPaths += dest.absolutePath
                    }
                } else if (row["media"] as? Boolean == true) {
                    missing += 1
                }
            }
            imported += ImportedMessage(
                threadKey = tKey,
                threadTitle = (row["thread"] as? String) ?: "Ripristino",
                sender = row["sender"] as? String,
                outgoing = row["outgoing"] as? Boolean ?: false,
                body = (row["body"] as? String) ?: "",
                media = row["media"] as? Boolean ?: false,
                mediaName = row["media_name"] as? String,
                mediaKind = (row["media_kind"] as? String)
                    ?: (row["media_name"] as? String)?.let { com.genoma.shiftrecorder.data.vault.MediaKinds.fromName(it)?.kind },
                mediaMime = (row["media_mime"] as? String)
                    ?: (row["media_name"] as? String)?.let { com.genoma.shiftrecorder.data.vault.MediaKinds.fromName(it)?.mime },
                mediaPath = mediaPath,
                mediaSha256 = mediaSha,
                mediaBytes = if (mediaPath == null) 0L else File(mediaPath).length(),
                system = (row["kind"] as? String)?.uppercase() == "SYSTEM",
                sentAtEpochMs = isoToEpoch(row["sent_at"]) ?: 0L,
            )
        }
        var messagesInserted = 0
        var messagesSkipped = 0
        val messagesFile = byPath["metadata/messages.json"]?.file
        if (imported.isNotEmpty() && messagesFile != null) {
            val summary = vault.importMessages(
                kind = "RESTORE",
                sourceName = "Ripristino cloud",
                sourceSha256 = ForensicHasher.sha256(messagesFile),
                sourceBytes = messagesFile.length(),
                messages = imported,
            )
            messagesInserted = summary.inserted
            messagesSkipped = summary.skippedDuplicates
        }

        val folderResult = restoreFolders(vault, readJson(byPath["metadata/folders.json"]), tombstones)
        tombstonesSkipped += folderResult.tombstonesSkipped

        val mediaList = restoredMediaPaths.toList()
        val firstPlayable = mediaList.map { File(it) }.firstOrNull { candidate ->
            if (!candidate.isFile || candidate.length() <= 0L) return@firstOrNull false
            mediaPlaybackProbe?.invoke(candidate) ?: defaultMediaProbe(candidate)
        }
        val rowsRestored = recordings + messagesInserted + folderResult.created
        val signals = RestoreSignals(
            rowsRestored = rowsRestored,
            mediaPlayed = firstPlayable != null,
            firstMediaPath = firstPlayable?.absolutePath,
        )

        return Summary(
            recordings = recordings,
            recordingsSkipped = recordingsSkipped,
            messages = messagesInserted,
            messagesSkipped = messagesSkipped,
            folders = folderResult.created,
            media = media,
            missing = missing,
            tombstonesSkipped = tombstonesSkipped,
            restoredMediaPaths = mediaList,
            signals = signals,
        )
    }

    private fun defaultMediaProbe(file: File): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        return runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(16)
                input.read(header) > 0
            }
        }.getOrDefault(false)
    }

    private data class FolderRestoreOutcome(val created: Int, val tombstonesSkipped: Int)

    private suspend fun restoreFolders(
        vault: VaultRepository,
        root: Map<String, Any?>?,
        tombstones: TombstoneIndex,
    ): FolderRestoreOutcome {
        if (root == null) return FolderRestoreOutcome(0, 0)
        val existing = vault.allFolders().associateBy { it.name.lowercase() }.toMutableMap()
        val mapping = HashMap<String, String>()
        var created = 0
        var tombSkipped = 0
        val rows = root["folders"] as? List<*> ?: emptyList<Any?>()
        for (item in rows) {
            val row = item as? Map<*, *> ?: continue
            val oldId = row["id"] as? String ?: continue
            val name = (row["name"] as? String)?.trim().orEmpty()
            val idLow = oldId.trim().lowercase()
            val nameLow = name.lowercase()
            if (idLow in tombstones.folders || idLow in tombstones.groups ||
                (nameLow.isNotEmpty() && (nameLow in tombstones.folders || nameLow in tombstones.groups))
            ) {
                tombSkipped += 1
                continue
            }
            if (row["archived"] as? Boolean == true) continue
            if (name.isEmpty()) continue
            val folder = existing[nameLow] ?: run {
                val fresh = vault.createFolder(
                    name = name,
                    colorIndex = (row["colorIndex"] as? Number)?.toInt() ?: 1,
                    reserved = row["reserved"] as? Boolean ?: false,
                )
                existing[nameLow] = fresh
                created += 1
                fresh
            }
            mapping[oldId] = folder.id
        }
        val links = root["contacts"] as? List<*> ?: emptyList<Any?>()
        for (item in links) {
            val row = item as? Map<*, *> ?: continue
            val oldFolder = row["folderId"] as? String ?: continue
            val folderId = mapping[oldFolder] ?: continue
            val key = (row["contactKey"] as? String)?.trim().orEmpty()
            val kind = (row["contactKind"] as? String) ?: "CALL"
            if (key.isEmpty()) continue
            val assignKey = "${oldFolder.lowercase()}:${key.lowercase()}"
            if (key.lowercase() in tombstones.groupMembers ||
                key.lowercase() in tombstones.assignments ||
                assignKey in tombstones.assignments
            ) {
                tombSkipped += 1
                continue
            }
            // Se il contatto e' gia' assegnato, la scelta dell'utente resta quella.
            if (vault.folderOfContact(key, kind) == null) vault.assignContact(folderId, key, kind)
        }
        return FolderRestoreOutcome(created, tombSkipped)
    }

    private fun threadKey(row: Map<*, *>): String {
        val kind = (row["kind"] as? String)?.lowercase() ?: "message"
        val thread = (row["thread"] as? String)?.trim()?.lowercase() ?: "senza-thread"
        return "$kind|$thread"
    }

    private fun readJson(entry: CloudRestoreEngine.RestoredFile?): Map<String, Any?>? {
        val file = entry?.file?.takeIf { it.isFile } ?: return null
        return try {
            MiniJsonParser.parseObject(file.readText())
        } catch (_: Exception) {
            null
        }
    }

    private fun readArray(entry: CloudRestoreEngine.RestoredFile?): List<Any?> {
        val file = entry?.file?.takeIf { it.isFile } ?: return emptyList()
        return try {
            MiniJsonParser.parse(file.readText()) as? List<*> ?: emptyList<Any?>()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Le date dell'export sono ISO con offset: un formato diverso non si interpreta a caso. */
    fun isoToEpoch(value: Any?): Long? {
        val text = value as? String ?: return null
        return try {
            OffsetDateTime.parse(text).toInstant().toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }
}
