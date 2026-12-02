package com.genoma.shiftrecorder.data.vault

import kotlinx.coroutines.flow.Flow

/**
 * Fascicoli: creazione, rinomina, archiviazione e legame col contatto.
 *
 * Sta fuori da [VaultRepository] perche' non tocca ne' audio ne' Android: cosi' si prova
 * sulla JVM con un DAO in memoria. La riassegnazione **scollega prima di collegare**: la
 * chiave del DAO e' folderId+contatto, quindi senza lo scollegamento il vecchio legame
 * resterebbe e il contatto finirebbe in due fascicoli.
 */
class FoldersRepository(private val dao: FolderDao) {

    companion object {
        /** I contatti si legano per numero: la stessa chiave del registro. */
        const val KIND_PHONE = "CALL"
        const val DEFAULT_NAME = "Lavoro principale"
        const val MAX_NAME = 40

        private val spaces = Regex("\\s+")
    }

    fun observeActive(): Flow<List<FolderEntity>> = dao.observeActive()

    suspend fun all(): List<FolderEntity> = dao.all()

    /**
     * Crea il fascicolo predefinito se manca. Serve agli avvii "nuovi" (Room crea lo
     * schema v6 senza eseguire la migrazione): senza, nessuna voce avrebbe una casa.
     */
    suspend fun ensureDefault(defaultName: String = DEFAULT_NAME): FolderEntity {
        dao.byId(FolderDao.DEFAULT_FOLDER_ID)?.let { return it }
        val now = System.currentTimeMillis()
        val folder = FolderEntity(
            id = FolderDao.DEFAULT_FOLDER_ID,
            name = normalizeName(defaultName).ifEmpty { DEFAULT_NAME },
            colorIndex = 1,
            reserved = false,
            archived = false,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        dao.upsert(folder)
        return folder
    }

    suspend fun create(name: String, colorIndex: Int, reserved: Boolean = false): FolderEntity {
        val now = System.currentTimeMillis()
        val folder = FolderEntity(
            id = "folder_" + now.toString(16) + "_" + (0..999).random(),
            name = normalizeName(name).ifEmpty { DEFAULT_NAME },
            colorIndex = colorIndex,
            reserved = reserved,
            archived = false,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        dao.upsert(folder)
        return folder
    }

    suspend fun rename(id: String, name: String, colorIndex: Int, reserved: Boolean) {
        val existing = dao.byId(id) ?: return
        dao.rename(
            id = id,
            name = normalizeName(name).ifEmpty { existing.name },
            colorIndex = colorIndex,
            reserved = reserved,
            now = System.currentTimeMillis(),
        )
    }

    /** Il predefinito non si archivia mai: le voci non assegnate devono avere una casa. */
    suspend fun archive(id: String): Boolean {
        val existing = dao.byId(id) ?: return false
        if (existing.id == FolderDao.DEFAULT_FOLDER_ID) return false
        dao.archive(id, System.currentTimeMillis())
        return true
    }

    suspend fun assign(folderId: String, contactKey: String, contactKind: String = KIND_PHONE) {
        val key = contactKey.trim()
        if (key.isEmpty()) return
        dao.unlinkContact(key, contactKind)
        dao.linkContact(
            FolderContactEntity(
                folderId = folderId,
                contactKey = key,
                contactKind = contactKind,
                createdAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun unassign(contactKey: String, contactKind: String = KIND_PHONE) {
        dao.unlinkContact(contactKey.trim(), contactKind)
    }

    suspend fun folderOf(contactKey: String, contactKind: String = KIND_PHONE): String? =
        dao.contactLink(contactKey.trim(), contactKind)?.folderId

    fun observeContacts(folderId: String): Flow<List<FolderContactEntity>> = dao.observeContacts(folderId)

    /** Nome leggibile: spazi compattati e tetto di 40 caratteri (la UI non tronca da sola). */
    fun normalizeName(raw: String): String = raw.trim().replace(spaces, " ").take(MAX_NAME)
}
