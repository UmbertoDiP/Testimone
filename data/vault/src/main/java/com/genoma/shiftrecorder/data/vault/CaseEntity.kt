package com.genoma.shiftrecorder.data.vault

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Segnalazione (fascicolo istruttorio append-only): raccoglie prove eterogenee
 * destinate a un interlocutore (`ispettorato`, `avvocato`, `altro`).
 */
@Entity(
    tableName = "cases",
    indices = [
        Index("status"),
        Index("target"),
        Index("contactKey"),
        Index("groupId"),
        Index("updatedAtEpochMs"),
    ],
)
data class CaseEntity(
    @PrimaryKey val id: String,
    val title: String,
    /** Descrizione libera del caso (testo dell'utente, mai interpretata). */
    @ColumnInfo(defaultValue = "")
    val description: String = "",
    /** `ispettorato` | `avvocato` | `altro` */
    val target: String,
    /** Stato organizzativo modificabile (es. `open`, `ready`, `exported`, `archived`). */
    val status: String = STATUS_OPEN,
    val contactKey: String? = null,
    val groupId: String? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    companion object {
        const val TARGET_ISPETTORATO = "ispettorato"
        const val TARGET_AVVOCATO = "avvocato"
        const val TARGET_ALTRO = "altro"

        const val STATUS_OPEN = "open"
        const val STATUS_READY = "ready"
        const val STATUS_EXPORTED = "exported"
        const val STATUS_ARCHIVED = "archived"

        val ALLOWED_TARGETS = setOf(TARGET_ISPETTORATO, TARGET_AVVOCATO, TARGET_ALTRO)

        fun normalizeTarget(raw: String): String {
            val v = raw.trim().lowercase()
            require(v in ALLOWED_TARGETS) { "Target segnalazione non valido: $raw" }
            return v
        }
    }
}

/**
 * Singolo elemento probatorio allegato a una segnalazione in modalita' append-only.
 * I campi di contenuto (`origin`, `kind`, `mime`, `sha256`, `bytes`, `addedAtEpochMs`, `sourceRef`)
 * sono immutabili dopo l'inserimento; solo i metadati organizzativi (`label`, `notes`) possono
 * essere aggiornati.
 *
 * Unicita' garantita su `(caseId, sha256)` per evitare duplicati identici nello stesso caso.
 */
@Entity(
    tableName = "case_items",
    foreignKeys = [
        ForeignKey(
            entity = CaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["caseId"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index("caseId"),
        Index("addedAtEpochMs"),
        Index(value = ["caseId", "sha256"], unique = true),
    ],
)
data class CaseItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val caseId: String,
    /** `phone` | `web` | `pc` */
    val origin: String,
    /** `audio` | `video` | `image` | `document` | `text` */
    val kind: String,
    val mime: String,
    val sha256: String,
    val bytes: Long,
    val addedAtEpochMs: Long,
    val sourceRef: String,
    val label: String? = null,
    val notes: String? = null,
) {
    companion object {
        const val ORIGIN_PHONE = "phone"
        const val ORIGIN_WEB = "web"
        const val ORIGIN_PC = "pc"

        const val KIND_AUDIO = "audio"
        const val KIND_VIDEO = "video"
        const val KIND_IMAGE = "image"
        const val KIND_DOCUMENT = "document"
        const val KIND_TEXT = "text"

        val ALLOWED_ORIGINS = setOf(ORIGIN_PHONE, ORIGIN_WEB, ORIGIN_PC)
        val ALLOWED_KINDS = setOf(KIND_AUDIO, KIND_VIDEO, KIND_IMAGE, KIND_DOCUMENT, KIND_TEXT)

        fun normalizeOrigin(raw: String): String {
            val v = raw.trim().lowercase()
            require(v in ALLOWED_ORIGINS) { "Origin item non valido: $raw" }
            return v
        }

        fun normalizeKind(raw: String): String {
            val v = raw.trim().lowercase()
            require(v in ALLOWED_KINDS) { "Kind item non valido: $raw" }
            return v
        }
    }
}
