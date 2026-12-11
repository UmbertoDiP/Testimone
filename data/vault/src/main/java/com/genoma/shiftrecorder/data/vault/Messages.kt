package com.genoma.shiftrecorder.data.vault

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Un messaggio importato (WhatsApp o SMS). Non e' audio e non ha hash proprio: la prova
 * dell'integrita' e' il batch di import, che conserva lo SHA-256 del file consegnato da WhatsApp.
 */
@Entity(
    tableName = "messages",
    indices = [
        Index("sentAtEpochMs"),
        Index("threadKey"),
        Index("importId"),
        Index("kind"),
        Index(value = ["fingerprint"], unique = true),
    ],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** WHATSAPP oppure SMS. */
    val kind: String,
    val threadKey: String,
    val threadTitle: String,
    val sender: String?,
    val outgoing: Boolean,
    val body: String,
    val media: Boolean,
    /** Nome del media dentro l'esportazione (es. IMG-2024...-WA0001.jpg), se presente. */
    val mediaName: String? = null,
    /** Tipo del media: audio, video, image, document (null per testo o righe storiche). */
    val mediaKind: String? = null,
    /** MIME originale del file importato, mai dedotto per conversione. */
    val mediaMime: String? = null,
    /** Percorso del media copiato nel vault, null se il media non era nell'export. */
    val mediaPath: String? = null,
    val mediaSha256: String? = null,
    val mediaBytes: Long = 0,
    val system: Boolean,
    val sentAtEpochMs: Long,
    val importId: Long,
    /** Impronta stabile del messaggio: due import dello stesso file non creano doppioni. */
    val fingerprint: String,
    val labels: String = "",
    val createdAtEpochMs: Long,
    /**
     * Quando l'utente ha aperto il messaggio la prima volta (null = non letto). Il dato e' nostro:
     * non esiste nello export WhatsApp, quindi prima della migrazione 13->14 non c'era e il filtro
     * "solo non letti" non poteva esistere senza inventarlo.
     */
    val readAtEpochMs: Long? = null,
) {
    val labelList: List<String>
        get() = labels.split('|').map { it.trim() }.filter { it.isNotEmpty() }

    /** Tipo contenuto normalizzato per export filtrato: text, audio, video, image, document. */
    val effectiveMediaKind: String
        get() {
            val raw = mediaKind?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (raw != null) return raw
            if (!media && mediaName.isNullOrBlank() && mediaPath.isNullOrBlank()) return "text"
            val name = mediaName ?: mediaPath?.substringAfterLast('/')?.substringAfterLast('\\')
            if (!name.isNullOrBlank()) {
                val ext = name.substringAfterLast('.', "").lowercase()
                return when (ext) {
                    "opus", "ogg", "m4a", "mp3", "aac", "wav", "amr", "3ga", "flac" -> "audio"
                    "mp4", "3gp", "mov", "mkv", "webm", "avi" -> "video"
                    "jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp" -> "image"
                    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "rtf", "odt", "ods", "zip", "rar", "7z" -> "document"
                    else -> "document"
                }
            }
            return "text"
        }
}

/** Un'importazione con la sua impronta: dice sempre da quale file arriva il testo. */
@Entity(tableName = "import_batches")
data class ImportBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val sourceName: String,
    val sourceSha256: String,
    val sourceBytes: Long,
    val entryCount: Int,
    val importedAtEpochMs: Long,
)

data class MessageCountByThread(
    val threadKey: String,
    val threadTitle: String,
    val kind: String,
    val count: Int,
    val lastAtEpochMs: Long,
    val firstAtEpochMs: Long,
)

@Dao
interface MessageDao {

    @Insert
    suspend fun insertBatch(batch: ImportBatchEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(messages: List<MessageEntity>): List<Long>

    @Query("SELECT * FROM messages ORDER BY sentAtEpochMs DESC")
    fun observeAll(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE sentAtEpochMs >= :fromMs AND sentAtEpochMs < :toMs ORDER BY sentAtEpochMs ASC")
    suspend fun between(fromMs: Long, toMs: Long): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE kind = :kind AND sentAtEpochMs >= :fromMs AND sentAtEpochMs < :toMs ORDER BY sentAtEpochMs ASC")
    suspend fun betweenByKind(kind: String, fromMs: Long, toMs: Long): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE threadKey = :threadKey ORDER BY sentAtEpochMs ASC")
    suspend fun byThread(threadKey: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE threadKey = :threadKey ORDER BY sentAtEpochMs ASC")
    fun observeThread(threadKey: String): Flow<List<MessageEntity>>

    @Query(
        "SELECT threadKey, threadTitle, kind, COUNT(*) AS count, " +
            "MAX(sentAtEpochMs) AS lastAtEpochMs, MIN(sentAtEpochMs) AS firstAtEpochMs " +
            "FROM messages GROUP BY threadKey ORDER BY lastAtEpochMs DESC",
    )
    fun observeThreads(): Flow<List<MessageCountByThread>>

    @Query(
        "SELECT threadKey, threadTitle, kind, COUNT(*) AS count, " +
            "MAX(sentAtEpochMs) AS lastAtEpochMs, MIN(sentAtEpochMs) AS firstAtEpochMs " +
            "FROM messages WHERE sentAtEpochMs >= :fromMs AND sentAtEpochMs < :toMs " +
            "GROUP BY threadKey ORDER BY lastAtEpochMs DESC",
    )
    suspend fun threadsBetween(fromMs: Long, toMs: Long): List<MessageCountByThread>

    @Query("SELECT COUNT(*) FROM messages")
    suspend fun count(): Int

    /** Marca letto un messaggio: la prima lettura vince, non si riscrive il timestamp. */
    @Query("UPDATE messages SET readAtEpochMs = :atMs WHERE id = :id AND readAtEpochMs IS NULL")
    suspend fun markRead(id: Long, atMs: Long): Int

    @Query(
        "UPDATE messages SET readAtEpochMs = :atMs " +
            "WHERE threadKey = :threadKey AND readAtEpochMs IS NULL",
    )
    suspend fun markThreadRead(threadKey: String, atMs: Long): Int

    @Query("SELECT COUNT(*) FROM messages WHERE readAtEpochMs IS NULL")
    suspend fun countUnread(): Int

    @Query("SELECT COUNT(*) FROM messages WHERE kind = :kind AND readAtEpochMs IS NULL")
    suspend fun countUnreadByKind(kind: String): Int

    @Query("SELECT * FROM import_batches WHERE sourceSha256 = :sha LIMIT 1")
    suspend fun batchByHash(sha: String): ImportBatchEntity?

    @Query("SELECT COUNT(*) FROM messages WHERE kind = :kind")
    suspend fun countByKind(kind: String): Int

    @Query("SELECT * FROM import_batches ORDER BY importedAtEpochMs DESC")
    suspend fun batches(): List<ImportBatchEntity>

    @Query("DELETE FROM messages WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>): Int

    @Query("DELETE FROM messages WHERE threadKey = :threadKey")
    suspend fun deleteThread(threadKey: String): Int

    @Query("SELECT COALESCE(SUM(LENGTH(body)), 0) FROM messages")
    suspend fun totalBodyBytes(): Long
}
