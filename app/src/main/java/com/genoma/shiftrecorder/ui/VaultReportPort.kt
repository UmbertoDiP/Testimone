package com.genoma.shiftrecorder.ui

import android.content.Context
import android.net.Uri
import com.genoma.shiftrecorder.data.vault.CaseDao
import com.genoma.shiftrecorder.data.vault.CaseEntity
import com.genoma.shiftrecorder.data.vault.CaseItemEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.UUID

/**
 * Porta reale delle Segnalazioni sul database append-only (`cases` + `case_items`).
 * Il fascicolo sopravvive al riavvio: niente stato solo in memoria.
 */
class VaultReportPort(
    private val dao: CaseDao,
    private val context: Context,
) : ReportVaultPort {

    override fun listCases(): Flow<List<ReportCaseRecord>> =
        combine(dao.observeCases(), dao.observeItemCounts()) { cases, counts ->
            val byId = counts.associate { it.caseId to it.count }
            cases.map { entity ->
                ReportCaseRecord(
                    id = entity.id,
                    title = entity.title,
                    description = entity.description,
                    createdAtEpochMs = entity.createdAtEpochMs,
                    itemCount = byId[entity.id] ?: 0,
                )
            }
        }

    override suspend fun createCase(title: String, description: String): ReportCaseRecord =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val entity = CaseEntity(
                id = UUID.randomUUID().toString(),
                title = title.trim(),
                description = description.trim(),
                target = CaseEntity.TARGET_ALTRO,
                status = CaseEntity.STATUS_OPEN,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            )
            dao.insertCase(entity)
            ReportCaseRecord(
                id = entity.id,
                title = entity.title,
                description = entity.description,
                createdAtEpochMs = entity.createdAtEpochMs,
                itemCount = 0,
            )
        }

    override fun itemsForCase(caseId: String): Flow<List<ReportTimelineItem>> =
        dao.observeItemsForCase(caseId).map { items -> items.map(::toTimeline) }

    override suspend fun addItem(
        caseId: String,
        kind: ReportEvidenceKind,
        title: String,
        origin: String,
        sizeBytes: Long,
        noteBody: String?,
        sourceUri: String?,
    ): ReportTimelineItem = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val hash = when {
            !noteBody.isNullOrBlank() -> sha256(noteBody.toByteArray(Charsets.UTF_8))
            sourceUri != null -> hashUri(Uri.parse(sourceUri))
                ?: sha256("$sourceUri|$sizeBytes|$now".toByteArray(Charsets.UTF_8))
            else -> sha256("$caseId|$kind|$now".toByteArray(Charsets.UTF_8))
        }
        val entity = CaseItemEntity(
            caseId = caseId,
            origin = origin,
            kind = kindCode(kind),
            mime = mimeFor(kind),
            sha256 = hash,
            bytes = sizeBytes.coerceAtLeast(0L),
            addedAtEpochMs = now,
            sourceRef = sourceUri ?: "note:$caseId",
            label = title,
            notes = noteBody,
        )
        val inserted = dao.insertItem(entity)
        if (inserted > 0) {
            dao.touchCase(caseId, now)
            toTimeline(entity.copy(id = inserted))
        } else {
            val existing = dao.itemByHash(caseId, hash)
            if (existing != null) {
                toTimeline(existing)
            } else {
                toTimeline(entity)
            }
        }
    }

    private fun toTimeline(entity: CaseItemEntity): ReportTimelineItem =
        ReportTimelineItem(
            id = entity.id.toString(),
            caseId = entity.caseId,
            kind = kindOf(entity.kind),
            title = entity.label ?: entity.sourceRef.substringAfterLast('/'),
            origin = entity.origin,
            sizeBytes = entity.bytes,
            createdAtEpochMs = entity.addedAtEpochMs,
            noteBody = entity.notes,
            sourceUri = entity.sourceRef.takeIf { it.startsWith("content://") || it.startsWith("file://") },
        )

    private fun hashUri(uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    }.getOrNull()

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun kindCode(kind: ReportEvidenceKind): String = when (kind) {
        ReportEvidenceKind.AUDIO -> CaseItemEntity.KIND_AUDIO
        ReportEvidenceKind.VIDEO -> CaseItemEntity.KIND_VIDEO
        ReportEvidenceKind.IMAGE -> CaseItemEntity.KIND_IMAGE
        ReportEvidenceKind.DOCUMENT -> CaseItemEntity.KIND_DOCUMENT
        ReportEvidenceKind.TEXT -> CaseItemEntity.KIND_TEXT
    }

    private fun kindOf(code: String): ReportEvidenceKind = when (code) {
        CaseItemEntity.KIND_AUDIO -> ReportEvidenceKind.AUDIO
        CaseItemEntity.KIND_VIDEO -> ReportEvidenceKind.VIDEO
        CaseItemEntity.KIND_IMAGE -> ReportEvidenceKind.IMAGE
        CaseItemEntity.KIND_TEXT -> ReportEvidenceKind.TEXT
        else -> ReportEvidenceKind.DOCUMENT
    }

    private fun mimeFor(kind: ReportEvidenceKind): String = when (kind) {
        ReportEvidenceKind.AUDIO -> "audio/*"
        ReportEvidenceKind.VIDEO -> "video/*"
        ReportEvidenceKind.IMAGE -> "image/*"
        ReportEvidenceKind.DOCUMENT -> "application/octet-stream"
        ReportEvidenceKind.TEXT -> "text/plain"
    }
}
