package com.genoma.shiftrecorder.data.vault

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DAO dei fascicoli in memoria: riproduce l'unicita' del DAO reale (id del fascicolo e
 * chiave folderId+contatto+kind), senza Room e senza Android.
 */
private class FakeFolderDao : FolderDao {

    private val folders = MutableStateFlow<List<FolderEntity>>(emptyList())
    private val links = MutableStateFlow<List<FolderContactEntity>>(emptyList())

    override fun observeActive(): Flow<List<FolderEntity>> =
        folders.map { list -> list.filterNot { it.archived }.sortedBy { it.createdAtEpochMs } }

    override suspend fun all(): List<FolderEntity> =
        folders.value.sortedWith(compareBy({ it.archived }, { it.createdAtEpochMs }))

    override suspend fun byId(id: String): FolderEntity? = folders.value.firstOrNull { it.id == id }

    override suspend fun allContacts(): List<FolderContactEntity> = links.value

    override suspend fun upsert(folder: FolderEntity) {
        folders.value = folders.value.filterNot { it.id == folder.id } + folder
    }

    override suspend fun rename(id: String, name: String, colorIndex: Int, reserved: Boolean, now: Long) {
        folders.value = folders.value.map { folder ->
            if (folder.id == id) {
                folder.copy(name = name, colorIndex = colorIndex, reserved = reserved, updatedAtEpochMs = now)
            } else {
                folder
            }
        }
    }

    override suspend fun archive(id: String, now: Long, defaultId: String) {
        if (id == defaultId) return
        folders.value = folders.value.map { folder ->
            if (folder.id == id) folder.copy(archived = true, updatedAtEpochMs = now) else folder
        }
    }

    override suspend fun contactLink(contactKey: String, contactKind: String): FolderContactEntity? =
        links.value.firstOrNull { it.contactKey == contactKey && it.contactKind == contactKind }

    override fun observeContacts(folderId: String): Flow<List<FolderContactEntity>> =
        links.map { list -> list.filter { it.folderId == folderId } }

    override suspend fun linkContact(link: FolderContactEntity) {
        links.value = links.value.filterNot {
            it.folderId == link.folderId && it.contactKey == link.contactKey && it.contactKind == link.contactKind
        } + link
    }

    override suspend fun unlinkContact(contactKey: String, contactKind: String) {
        links.value = links.value.filterNot { it.contactKey == contactKey && it.contactKind == contactKind }
    }

    override suspend fun archivedCount(): Int = folders.value.count { it.archived }

    /** Tutti i fascicoli che citano quel contatto: serve a provare che non nasce un doppione. */
    fun linkedFolderIds(contactKey: String, contactKind: String): List<String> =
        links.value.filter { it.contactKey == contactKey && it.contactKind == contactKind }
            .map { it.folderId }
}

/**
 * Fascicoli: creazione, rinomina, archiviazione e legame col contatto. La regola che conta
 * e' "un contatto vive in un solo fascicolo": qui la si blocca prima che un doppio legame
 * renda ambiguo il filtro del calendario.
 */
class FoldersRepositoryTest {

    @Test
    fun `creare ripulisce il nome, salva il colore e lo rende attivo`() = runBlocking {
        val dao = FakeFolderDao()
        val repository = FoldersRepository(dao)

        val folder = repository.create("  Cantiere   Nord  ", colorIndex = 3)

        assertEquals("Cantiere Nord", folder.name)
        assertEquals(3, folder.colorIndex)
        assertFalse(folder.reserved)
        assertFalse(folder.archived)
        assertEquals(listOf(folder.id), repository.observeActive().first().map { it.id })
    }

    @Test
    fun `il nome non supera i quaranta caratteri`() = runBlocking {
        val repository = FoldersRepository(FakeFolderDao())

        val folder = repository.create("x".repeat(60), colorIndex = 0)

        assertEquals(FoldersRepository.MAX_NAME, folder.name.length)
    }

    @Test
    fun `rinominare cambia nome e colore senza toccare il resto`() = runBlocking {
        val dao = FakeFolderDao()
        val repository = FoldersRepository(dao)
        val folder = repository.create("Studio", colorIndex = 2)

        repository.rename(folder.id, "  Studio Rossi  ", colorIndex = 5, reserved = true)

        val after = requireNotNull(dao.byId(folder.id))
        assertEquals("Studio Rossi", after.name)
        assertEquals(5, after.colorIndex)
        assertTrue("il flag riservato resta quello deciso dal chiamante", after.reserved)
        assertEquals(folder.createdAtEpochMs, after.createdAtEpochMs)
    }

    @Test
    fun `il predefinito si crea una volta sola`() = runBlocking {
        val dao = FakeFolderDao()
        val repository = FoldersRepository(dao)

        val first = repository.ensureDefault()
        val second = repository.ensureDefault()

        assertEquals(FolderDao.DEFAULT_FOLDER_ID, first.id)
        assertEquals(first.id, second.id)
        assertEquals(
            1,
            dao.all().count { it.id == FolderDao.DEFAULT_FOLDER_ID },
        )
    }

    @Test
    fun `archiviare il predefinito non fa nulla`() = runBlocking {
        val dao = FakeFolderDao()
        val repository = FoldersRepository(dao)
        val default = repository.ensureDefault()

        val archived = repository.archive(default.id)

        assertFalse("il predefinito non si archivia", archived)
        assertFalse(requireNotNull(dao.byId(default.id)).archived)
        assertTrue(repository.observeActive().first().any { it.id == default.id })
    }

    @Test
    fun `un fascicolo archiviato sparisce dagli attivi ma resta nel database`() = runBlocking {
        val dao = FakeFolderDao()
        val repository = FoldersRepository(dao)
        repository.ensureDefault()
        val other = repository.create("Cantiere", colorIndex = 4)

        assertTrue(repository.archive(other.id))

        assertFalse(repository.observeActive().first().any { it.id == other.id })
        assertTrue("archiviare non cancella", dao.all().any { it.id == other.id })
        assertEquals(1, dao.archivedCount())
    }

    @Test
    fun `il contatto assegnato si ritrova dalla sua chiave`() = runBlocking {
        val dao = FakeFolderDao()
        val repository = FoldersRepository(dao)
        val folder = repository.create("Cantiere", colorIndex = 1)

        repository.assign(folder.id, "+39 333 123 4567")

        assertEquals(folder.id, repository.folderOf("+39 333 123 4567"))
        assertEquals(1, repository.observeContacts(folder.id).first().size)
    }

    @Test
    fun `riassegnare il contatto non lo lascia in due fascicoli`() = runBlocking {
        val dao = FakeFolderDao()
        val repository = FoldersRepository(dao)
        val bar = repository.create("Bar", colorIndex = 1)
        val studio = repository.create("Studio", colorIndex = 2)

        repository.assign(bar.id, "3331234567")
        repository.assign(studio.id, "3331234567")

        assertEquals(studio.id, repository.folderOf("3331234567"))
        assertEquals(
            "un solo legame: niente doppioni tra i fascicoli",
            listOf(studio.id),
            dao.linkedFolderIds("3331234567", FoldersRepository.KIND_PHONE),
        )
        assertTrue(repository.observeContacts(bar.id).first().isEmpty())
        assertEquals(1, repository.observeContacts(studio.id).first().size)
    }

    @Test
    fun `togliere il contatto lo riporta senza fascicolo`() = runBlocking {
        val repository = FoldersRepository(FakeFolderDao())
        val folder = repository.create("Bar", colorIndex = 1)
        repository.assign(folder.id, "3331234567")

        repository.unassign("3331234567")

        assertNull(repository.folderOf("3331234567"))
        assertTrue(repository.observeContacts(folder.id).first().isEmpty())
    }

    @Test
    fun `una chiave vuota non crea un legame senza contatto`() = runBlocking {
        val repository = FoldersRepository(FakeFolderDao())
        val folder = repository.create("Bar", colorIndex = 1)

        repository.assign(folder.id, "   ")

        assertTrue(repository.observeContacts(folder.id).first().isEmpty())
    }
}
