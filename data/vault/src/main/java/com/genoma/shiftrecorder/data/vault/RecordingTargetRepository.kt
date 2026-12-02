package com.genoma.shiftrecorder.data.vault

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class RecordingTargetRepository(private val dao: RecordingTargetDao) {

    fun observeAll(): Flow<List<RecordingTargetEntity>> = dao.observeAll()

    suspend fun all(): List<RecordingTargetEntity> = dao.all()

    suspend fun count(): Int = dao.count()

    suspend fun numbers(): Set<String> = dao.numbers().toSet()

    suspend fun add(number: String, displayName: String?, source: String): Boolean =
        withContext(Dispatchers.IO) {
            val normalized = NumberMatcher.normalize(number)
            if (normalized.length < 6) return@withContext false
            val inserted = insertDeduplicated(
                listOf(Triple(normalized, displayName, source)),
            )
            inserted > 0
        }

    suspend fun addAll(entries: List<Triple<String, String?, String>>): Int =
        withContext(Dispatchers.IO) { insertDeduplicated(entries) }

    /**
     * Inserisce solo i soggetti che non sono gia' presenti.
     *
     * Il confronto usa [NumberMatcher.matches] (suffisso da 8 cifre), non l'uguaglianza
     * del numero normalizzato: "+39 333 123 4567" e "3331234567" sono la stessa persona
     * e finivano in elenco due volte, contando doppioni anche nel riepilogo della UI.
     */
    private suspend fun insertDeduplicated(
        entries: List<Triple<String, String?, String>>,
    ): Int {
        val now = System.currentTimeMillis()
        val known = dao.numbers().toMutableList()
        val rows = entries.mapNotNull { (number, name, source) ->
            val normalized = NumberMatcher.normalize(number)
            if (normalized.length < 6) return@mapNotNull null
            if (known.any { NumberMatcher.matches(it, normalized) }) return@mapNotNull null
            known.add(normalized)
            RecordingTargetEntity(
                normalizedNumber = normalized,
                displayName = name?.takeIf { it.isNotBlank() },
                source = source,
                createdAtEpochMs = now,
            )
        }
        if (rows.isEmpty()) return 0
        return dao.insertAll(rows).count { it != -1L }
    }

    suspend fun removeByNumber(number: String) =
        withContext(Dispatchers.IO) { dao.deleteByNumber(NumberMatcher.normalize(number)) }

    suspend fun removeById(id: Long) = withContext(Dispatchers.IO) { dao.deleteById(id) }
}
