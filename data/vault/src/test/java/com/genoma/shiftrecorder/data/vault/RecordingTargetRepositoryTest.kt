package com.genoma.shiftrecorder.data.vault

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DAO in memoria: il repository dei soggetti si prova senza Room e senza dispositivo.
 * Riproduce la stessa unicita' del DAO reale (chiave = numero normalizzato).
 */
private class FakeTargetDao : RecordingTargetDao {

    private val state = MutableStateFlow<List<RecordingTargetEntity>>(emptyList())
    private var nextId = 1L

    override suspend fun insertAll(items: List<RecordingTargetEntity>): List<Long> {
        val ids = mutableListOf<Long>()
        items.forEach { row ->
            if (state.value.any { it.normalizedNumber == row.normalizedNumber }) {
                ids.add(-1L)
            } else {
                val id = nextId++
                state.value = state.value + row.copy(id = id)
                ids.add(id)
            }
        }
        return ids
    }

    override fun observeAll(): Flow<List<RecordingTargetEntity>> = state

    override suspend fun all(): List<RecordingTargetEntity> = state.value

    override suspend fun numbers(): List<String> = state.value.map { it.normalizedNumber }

    override suspend fun count(): Int = state.value.size

    override suspend fun deleteByNumber(normalizedNumber: String) {
        state.value = state.value.filterNot { it.normalizedNumber == normalizedNumber }
    }

    override suspend fun deleteById(id: Long) {
        state.value = state.value.filterNot { it.id == id }
    }
}

class RecordingTargetRepositoryTest {

    @Test
    fun `lo stesso numero con prefisso internazionale non entra due volte`() = runBlocking {
        val repository = RecordingTargetRepository(FakeTargetDao())

        assertTrue(repository.add("3331234567", "Mario", "MANUAL"))
        assertFalse(
            "il prefisso non cambia la persona: il secondo inserimento va rifiutato",
            repository.add("+39 333 123 4567", "Mario", "MANUAL"),
        )
        assertEquals(1, repository.all().size)
        assertEquals(setOf("3331234567"), repository.numbers())
    }

    @Test
    fun `l import massivo non duplica varianti ne righe gia presenti`() = runBlocking {
        val repository = RecordingTargetRepository(FakeTargetDao())

        repository.add("3331234567", "Mario", "MANUAL")
        val inserted = repository.addAll(
            listOf(
                Triple("+39 333 123 4567", "Mario", "CONTACT"),
                Triple("333 123 4567", "Mario Rossi", "CONTACT"),
                Triple("3398887777", "Anna", "CONTACT"),
                Triple("0039 339 888 7777", "Anna", "CONTACT"),
            ),
        )

        assertEquals("solo Anna e' nuova", 1, inserted)
        assertEquals(2, repository.all().size)
    }

    @Test
    fun `un numero troppo corto non viene accettato`() = runBlocking {
        val repository = RecordingTargetRepository(FakeTargetDao())
        assertFalse(repository.add("12345", null, "MANUAL"))
        assertEquals(0, repository.all().size)
    }

    @Test
    fun `la rimozione toglie solo il soggetto indicato`() = runBlocking {
        val repository = RecordingTargetRepository(FakeTargetDao())
        repository.add("3331234567", "Mario", "MANUAL")
        repository.add("3398887777", "Anna", "MANUAL")

        repository.removeByNumber("3331234567")

        assertEquals(listOf("3398887777"), repository.numbers().toList())
    }
}
