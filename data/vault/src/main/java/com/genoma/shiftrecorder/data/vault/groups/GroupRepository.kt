package com.genoma.shiftrecorder.data.vault.groups

import kotlinx.coroutines.flow.Flow

/**
 * Gestione locale dei gruppi: analisi, auto-approvazione admin, conferma una tantum,
 * rifiuto permanente, rinomina libera e preparazione metadati per il sync (zero PII).
 */
class GroupRepository(private val dao: GroupDao) {

    fun observeActive(): Flow<List<GroupEntity>> = dao.observeActive()

    fun observeConfirmed(): Flow<List<GroupEntity>> = dao.observeConfirmed()

    fun observePendingSuggestions(): Flow<List<GroupEntity>> = dao.observePendingSuggestions()

    fun observeMembers(groupId: String): Flow<List<GroupMemberEntity>> = dao.observeMembers(groupId)

    /**
     * Esegue il classificatore locale sui thread/contatti e persiste le proposte.
     * - Admin: ogni gruppo suggerito viene salvato gia' confermato (`confirmed = true`, `autoApproved = true`).
     * - Utente normale: max 3 suggerimenti in attesa di conferma; i gruppi rifiutati restano esclusi per sempre.
     */
    suspend fun analyzeAndSave(
        threads: List<ThreadSignal>,
        contacts: List<ContactSignal>,
        isAdmin: Boolean,
        addressBookAvailable: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): ClassificationResult {
        val rejected = dao.rejectedFingerprints().toSet()
        val existing = dao.allNonDeleted()
        val existingNames = existing.filter { !it.rejected }.map { it.name }.toSet()

        val result = GroupClassifier.classify(
            threads = threads,
            contacts = contacts,
            rejectedFingerprints = rejected,
            existingGroupNames = existingNames,
            isAdmin = isAdmin,
            addressBookAvailable = addressBookAvailable,
        )

        for (suggestion in result.suggestions) {
            val prev = dao.byFingerprint(suggestion.fingerprint)
            if (prev != null && prev.rejected) continue

            val groupId = prev?.id ?: ("grp_" + suggestion.fingerprint.take(16))
            val shouldConfirm = isAdmin || (prev?.confirmed == true)
            val entity = GroupEntity(
                id = groupId,
                fingerprint = suggestion.fingerprint,
                name = prev?.name ?: suggestion.name,
                kind = suggestion.kind,
                confidence = suggestion.confidence,
                confirmed = shouldConfirm,
                rejected = false,
                autoApproved = isAdmin || (prev?.autoApproved == true),
                createdAtEpochMs = prev?.createdAtEpochMs ?: nowMs,
                updatedAtEpochMs = nowMs,
                deletedAtEpochMs = null,
            )
            dao.upsertGroup(entity)

            val members = suggestion.threadKeys.map { threadKey ->
                GroupMemberEntity(
                    groupId = groupId,
                    threadKey = threadKey,
                    confidence = suggestion.confidence,
                    confirmed = shouldConfirm,
                    updatedAtEpochMs = nowMs,
                    deletedAtEpochMs = null,
                )
            }
            dao.upsertMembers(members)
        }

        return result
    }

    suspend fun confirmGroup(groupId: String, nowMs: Long = System.currentTimeMillis()) {
        dao.confirm(groupId, nowMs)
        dao.confirmMembers(groupId, nowMs)
    }

    /** Rifiuto permanente: il gruppo non verra' mai piu' riproposto dal classificatore. */
    suspend fun rejectGroupPermanently(groupId: String, nowMs: Long = System.currentTimeMillis()) {
        dao.rejectPermanently(groupId, nowMs)
        dao.softDeleteMembers(groupId, nowMs)
    }

    suspend fun renameGroup(groupId: String, newName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val clean = GroupClassifier.cleanName(newName)
        if (clean.isEmpty()) return false
        dao.rename(groupId, clean, nowMs)
        return true
    }

    suspend fun createCustomGroup(
        name: String,
        kind: String = GroupRules.KIND_CUSTOM,
        nowMs: Long = System.currentTimeMillis(),
    ): GroupEntity? {
        val clean = GroupClassifier.cleanName(name)
        if (clean.isEmpty()) return null
        val fp = GroupClassifier.stableFingerprint("manual|$kind", listOf("$clean|$nowMs"))
        val entity = GroupEntity(
            id = "grp_" + fp.take(16),
            fingerprint = fp,
            name = clean,
            kind = kind,
            confidence = 1.0f,
            confirmed = true,
            rejected = false,
            autoApproved = false,
            createdAtEpochMs = nowMs,
            updatedAtEpochMs = nowMs,
        )
        dao.upsertGroup(entity)
        return entity
    }

    suspend fun deleteGroup(groupId: String, nowMs: Long = System.currentTimeMillis()) {
        dao.softDelete(groupId, nowMs)
        dao.softDeleteMembers(groupId, nowMs)
    }

    /**
     * Payload di sincronizzazione dei soli metadati (etichette, nomi gruppo, tombstone).
     * Nessun numero di telefono, nessun nome contatto, nessun testo di messaggio.
     */
    suspend fun syncMetadataSnapshot(): List<GroupSyncRecord> =
        dao.allIncludingDeleted()
            .filter { !it.rejected }
            .map { g ->
                GroupSyncRecord(
                    id = g.id,
                    name = g.name,
                    kind = g.kind,
                    confirmed = g.confirmed,
                    updatedAtEpochMs = g.updatedAtEpochMs,
                    deletedAtEpochMs = g.deletedAtEpochMs,
                )
            }
}

data class GroupSyncRecord(
    val id: String,
    val name: String,
    val kind: String,
    val confirmed: Boolean,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?,
)

