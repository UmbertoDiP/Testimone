package com.genoma.shiftrecorder.cloud

import com.genoma.shiftrecorder.data.backup.CloudRestoreEngine
import com.genoma.shiftrecorder.data.backup.MiniJsonParser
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
 */
object VaultRestore {

    data class Summary(
        val recordings: Int = 0,
        val recordingsSkipped: Int = 0,
        val messages: Int = 0,
        val messagesSkipped: Int = 0,
        val folders: Int = 0,
        val media: Int = 0,
        val missing: Int = 0,
    )

    suspend fun apply(
        vault: VaultRepository,
        filesDir: File,
        restored: List<CloudRestoreEngine.RestoredFile>,
    ): Summary {
        val byPath = restored.associateBy { it.path }
        val bySha = restored.groupBy { it.sha256.lowercase() }
        val existing = vault.all().map { it.sha256.lowercase() }.toHashSet()

        var recordings = 0
        var recordingsSkipped = 0
        var missing = 0

        val records = readJson(byPath["metadata/recordings.json"])
        val items = records?.get("recordings") as? List<*> ?: emptyList<Any?>()
        for (item in items) {
            val row = item as? Map<*, *> ?: continue
            val sha = (row["sha256"] as? String)?.lowercase()?.takeIf { it.length == 64 } ?: continue
            if (sha in existing) {
                recordingsSkipped += 1
                continue
            }
            val source = bySha[sha]?.firstOrNull()
            if (source == null) {
                missing += 1
                continue
            }
            val sessionId = row["sessionId"] as? String ?: continue
            val fileName = File(source.path).name
            val dest = File(filesDir, "recordings/$sessionId-$fileName")
            if (!dest.isFile || dest.length() != source.file.length()) {
                dest.parentFile?.mkdirs()
                source.file.copyTo(dest, overwrite = true)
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
                    segmentIndex = (row["segmentIndex"] as? Number)?.toInt() ?: 0,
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
                }
            }
            imported += ImportedMessage(
                threadKey = threadKey(row),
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

        val folders = restoreFolders(vault, readJson(byPath["metadata/folders.json"]))

        return Summary(
            recordings = recordings,
            recordingsSkipped = recordingsSkipped,
            messages = messagesInserted,
            messagesSkipped = messagesSkipped,
            folders = folders,
            media = media,
            missing = missing,
        )
    }

    private suspend fun restoreFolders(vault: VaultRepository, root: Map<String, Any?>?): Int {
        if (root == null) return 0
        val existing = vault.allFolders().associateBy { it.name.lowercase() }.toMutableMap()
        val mapping = HashMap<String, String>()
        var created = 0
        val rows = root["folders"] as? List<*> ?: emptyList<Any?>()
        for (item in rows) {
            val row = item as? Map<*, *> ?: continue
            val oldId = row["id"] as? String ?: continue
            if (row["archived"] as? Boolean == true) continue
            val name = (row["name"] as? String)?.trim().orEmpty()
            if (name.isEmpty()) continue
            val folder = existing[name.lowercase()] ?: run {
                val fresh = vault.createFolder(
                    name = name,
                    colorIndex = (row["colorIndex"] as? Number)?.toInt() ?: 1,
                    reserved = row["reserved"] as? Boolean ?: false,
                )
                existing[name.lowercase()] = fresh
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
            // Se il contatto e' gia' assegnato, la scelta dell'utente resta quella.
            if (vault.folderOfContact(key, kind) == null) vault.assignContact(folderId, key, kind)
        }
        return created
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
