package com.genoma.shiftrecorder.data.backup

/**
 * Indice locale di cio' che e' gia' nel cloud. Vive su file (non in memoria) perche'
 * un backup interrotto deve ripartire dal punto giusto anche dopo un riavvio.
 *
 * Contiene solo metadati tecnici e i dati che l'utente vede nella sua app (contatto,
 * numero, etichette): non e' mai pubblicato, viaggia cifrato nel manifest.
 */
data class CloudIndexEntry(
    val id: String,
    val path: String,
    val kind: String,
    val sizeBytes: Long,
    val sha256: String,
    val chunks: List<String>,
    val startedAtEpochMs: Long? = null,
    val contactName: String? = null,
    val phoneNumber: String? = null,
    val labels: List<String> = emptyList(),
    val importBatchSha256: String? = null,
    // T-213b: il verdetto sul contenuto viaggia col file, cosi' il pannello puo' dire
    // "silenzio" o "troppo corto" senza riscaricare l'audio.
    val durationMs: Long? = null,
    val quality: String? = null,
    val qualityBytesPerSecond: Int? = null,
)

object CloudIndex {

    private const val SCHEMA = "shiftrecorder.cloud.index.v1"

    fun toJson(entries: List<CloudIndexEntry>): String = MiniJson.obj(
        "schema" to SCHEMA,
        "files" to entries.map { entry ->
            MiniJson.Raw(
                MiniJson.obj(
                    "id" to entry.id,
                    "path" to entry.path,
                    "kind" to entry.kind,
                    "sizeBytes" to entry.sizeBytes,
                    "sha256" to entry.sha256,
                    "chunks" to entry.chunks,
                    "startedAtEpochMs" to entry.startedAtEpochMs,
                    "contactName" to entry.contactName,
                    "phoneNumber" to entry.phoneNumber,
                    "labels" to entry.labels,
                    "importBatchSha256" to entry.importBatchSha256,
                    "durationMs" to entry.durationMs,
                    "quality" to entry.quality,
                    "qualityBytesPerSecond" to entry.qualityBytesPerSecond,
                ),
            )
        },
    )

    fun parse(text: String?): List<CloudIndexEntry> {
        if (text.isNullOrBlank()) return emptyList()
        return try {
            val root = MiniJsonParser.parseObject(text)
            val files = root["files"] as? List<*> ?: return emptyList()
            files.mapNotNull { item ->
                val row = item as? Map<*, *> ?: return@mapNotNull null
                val id = row["id"] as? String ?: return@mapNotNull null
                val path = row["path"] as? String ?: return@mapNotNull null
                val sha = row["sha256"] as? String ?: return@mapNotNull null
                CloudIndexEntry(
                    id = id,
                    path = path,
                    kind = (row["kind"] as? String) ?: "file",
                    sizeBytes = (row["sizeBytes"] as? Number)?.toLong() ?: 0L,
                    sha256 = sha,
                    chunks = (row["chunks"] as? List<*>)
                        ?.mapNotNull { it as? String }
                        .orEmpty(),
                    startedAtEpochMs = (row["startedAtEpochMs"] as? Number)?.toLong(),
                    contactName = row["contactName"] as? String,
                    phoneNumber = row["phoneNumber"] as? String,
                    labels = (row["labels"] as? List<*>)
                        ?.mapNotNull { it as? String }
                        .orEmpty(),
                    importBatchSha256 = row["importBatchSha256"] as? String,
                    durationMs = (row["durationMs"] as? Number)?.toLong(),
                    quality = row["quality"] as? String,
                    qualityBytesPerSecond = (row["qualityBytesPerSecond"] as? Number)?.toInt(),
                )
            }
        } catch (_: Exception) {
            // Un indice illeggibile non deve fermare il backup: si ricarica tutto e
            // il server deduplica per id (stessa impronta, stesso id).
            emptyList()
        }
    }

    fun snapshot(
        entries: List<CloudIndexEntry>,
        batches: List<BackupBatchEntry>,
        epoch: Int,
        deviceId: String,
        createdAtEpochMs: Long,
        snapshotId: String,
        dedupSavedBytes: Long = 0L,
    ): BackupSnapshot = BackupSnapshot(
        snapshotId = snapshotId,
        deviceId = deviceId,
        epoch = epoch,
        files = entries.map { entry ->
            BackupFileEntry(
                path = entry.path,
                kind = entry.kind,
                sizeBytes = entry.sizeBytes,
                sha256 = entry.sha256,
                chunks = entry.chunks,
                startedAtEpochMs = entry.startedAtEpochMs,
                contactName = entry.contactName,
                phoneNumber = entry.phoneNumber,
                labels = entry.labels,
                importBatchSha256 = entry.importBatchSha256,
                durationMs = entry.durationMs,
                quality = entry.quality,
                qualityBytesPerSecond = entry.qualityBytesPerSecond,
            )
        },
        batches = batches,
        dedupSavedBytes = dedupSavedBytes,
        createdAtEpochMs = createdAtEpochMs,
    )
}
