package com.genoma.shiftrecorder.data.backup

/**
 * JSON minimo, senza dipendenze: il manifest e i progressi vanno scritti anche nei test JVM.
 * Supporta solo cio' che serve al backup (oggetti, liste, stringhe, numeri interi, booleani, null).
 * L'ordine delle chiavi e' quello di inserimento, cosi' il file e' leggibile e confrontabile.
 */
object MiniJson {

    /** Valore gia' serializzato: evita di riscriverlo come stringa. */
    class Raw(val json: String)

    fun obj(pairs: List<Pair<String, Any?>>): String {
        val out = StringBuilder("{")
        pairs.forEachIndexed { index, (key, value) ->
            if (index > 0) out.append(',')
            out.append('"').append(escape(key)).append("\":").append(value(value))
        }
        return out.append('}').toString()
    }

    fun obj(vararg pairs: Pair<String, Any?>): String = obj(pairs.toList())

    fun arr(items: List<Any?>): String =
        items.joinToString(prefix = "[", postfix = "]", separator = ",") { value(it) }

    fun value(value: Any?): String = when (value) {
        null -> "null"
        is Raw -> value.json
        is String -> "\"" + escape(value) + "\""
        is Boolean -> if (value) "true" else "false"
        is Int, is Long -> value.toString()
        is Map<*, *> -> obj(value.entries.map { it.key.toString() to it.value })
        is Iterable<*> -> arr(value.toList())
        else -> throw IllegalArgumentException("tipo non serializzabile: ${value::class.java.name}")
    }

    private fun escape(text: String): String {
        val out = StringBuilder(text.length + 8)
        for (char in text) {
            when (char) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                else -> if (char < ' ') {
                    out.append("\\u").append(char.code.toString(16).padStart(4, '0'))
                } else {
                    out.append(char)
                }
            }
        }
        return out.toString()
    }
}

/** Voce del manifest: un file con il suo hash (lo stesso che il vault ha gia') e i suoi chunk. */
data class BackupFileEntry(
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
    val durationMs: Long? = null,
    val quality: String? = null,
    val qualityBytesPerSecond: Int? = null,
)

/** Batch di import (esportazione WhatsApp) con la prova del file consegnato all'app. */
data class BackupBatchEntry(
    val kind: String,
    val sourceName: String,
    val sourceSha256: String,
    val entries: Int,
)

data class BackupSnapshot(
    val snapshotId: String,
    val deviceId: String,
    val epoch: Int,
    val files: List<BackupFileEntry>,
    val batches: List<BackupBatchEntry>,
    val dedupSavedBytes: Long,
    val createdAtEpochMs: Long,
)

/**
 * Manifest del backup: l'unica fonte di verita' per il ripristino selettivo.
 * Non promette mai file che non ci sono: si scrive solo a backup completato.
 */
object BackupManifest {

    const val SCHEMA = "shiftrecorder.backup.v1"

    fun toJson(snapshot: BackupSnapshot): String = MiniJson.obj(
        "schema" to SCHEMA,
        "snapshotId" to snapshot.snapshotId,
        "createdAtEpochMs" to snapshot.createdAtEpochMs,
        "deviceId" to snapshot.deviceId,
        "keyEpoch" to snapshot.epoch,
        "chunkSizeMax" to SrbkFormat.MAX_CHUNK,
        "state" to "complete",
        "files" to snapshot.files.map { file ->
            val fields = mutableListOf<Pair<String, Any?>>(
                "path" to file.path,
                "kind" to file.kind,
                "sizeBytes" to file.sizeBytes,
                "sha256" to file.sha256,
                "chunks" to file.chunks,
            )
            file.startedAtEpochMs?.let { fields += "startedAtEpochMs" to it }
            file.contactName?.let { fields += "contactName" to it }
            file.phoneNumber?.let { fields += "phoneNumber" to it }
            if (file.labels.isNotEmpty()) fields += "labels" to file.labels
            file.importBatchSha256?.let { fields += "importBatchSha256" to it }
            file.durationMs?.let { fields += "durationMs" to it }
            file.quality?.let { fields += "quality" to it }
            file.qualityBytesPerSecond?.let { fields += "qualityBytesPerSecond" to it }
            MiniJson.Raw(MiniJson.obj(fields))
        },
        "importBatches" to snapshot.batches.map { batch ->
            MiniJson.Raw(
                MiniJson.obj(
                    "kind" to batch.kind,
                    "sourceName" to batch.sourceName,
                    "sourceSha256" to batch.sourceSha256,
                    "entries" to batch.entries,
                ),
            )
        },
        "totals" to MiniJson.Raw(
            MiniJson.obj(
                "files" to snapshot.files.size,
                "bytes" to snapshot.files.sumOf { it.sizeBytes },
                "chunks" to snapshot.files.sumOf { it.chunks.size },
                "dedupSavedBytes" to snapshot.dedupSavedBytes,
            ),
        ),
    )

    /** Formattato su piu' righe: un manifest di una riga sola non si ispeziona. */
    fun pretty(snapshot: BackupSnapshot): String = prettyPrint(toJson(snapshot))

    private fun prettyPrint(compact: String): String {
        val out = StringBuilder(compact.length + compact.length / 4)
        var depth = 0
        var inString = false
        var escaped = false
        for (char in compact) {
            if (inString) {
                out.append(char)
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
                continue
            }
            when (char) {
                '"' -> {
                    inString = true
                    out.append(char)
                }
                '{', '[' -> {
                    out.append(char).append('\n')
                    depth++
                    out.append("  ".repeat(depth))
                }
                '}', ']' -> {
                    out.append('\n')
                    depth--
                    out.append("  ".repeat(depth)).append(char)
                }
                ',' -> out.append(",\n").append("  ".repeat(depth))
                ':' -> out.append(": ")
                else -> out.append(char)
            }
        }
        return out.toString()
    }
}

/** Stato di ripresa: scritto dopo ogni chunk, cosi' un backup interrotto riparte dal punto giusto. */
data class BackupProgressFile(
    val path: String,
    val sha256: String,
    val sizeBytes: Long,
    val chunks: List<String>,
    val uploaded: Int,
    val done: Boolean,
)

data class BackupProgress(
    val snapshotId: String,
    val epoch: Int,
    val files: List<BackupProgressFile>,
    val updatedAtEpochMs: Long,
) {
    val completedFiles: Int get() = files.count { it.done }

    fun toJson(): String = MiniJson.obj(
        "schema" to "shiftrecorder.backup.progress.v1",
        "snapshotId" to snapshotId,
        "keyEpoch" to epoch,
        "files" to files.map { file ->
            MiniJson.Raw(
                MiniJson.obj(
                    "path" to file.path,
                    "sha256" to file.sha256,
                    "sizeBytes" to file.sizeBytes,
                    "chunks" to file.chunks,
                    "uploaded" to file.uploaded,
                    "done" to file.done,
                ),
            )
        },
        "updatedAtEpochMs" to updatedAtEpochMs,
    )
}
