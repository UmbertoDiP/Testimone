package com.genoma.shiftrecorder.data.vault

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Accesso alle trascrizioni. Una riga per registrazione (indice unico): chi riscrive
 * aggiorna la stessa riga, cosi' la UI non vede mai due trascrizioni dello stesso audio.
 */
@Dao
interface TranscriptDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TranscriptEntity): Long

    /**
     * Riscrive la trascrizione e azzera il riassunto: un riassunto del testo vecchio accanto
     * al testo nuovo sarebbe una bugia, quindi sparisce insieme al testo che l'ha prodotto.
     */
    @Query(
        "UPDATE transcripts SET text = :text, engine = :engine, modelVersion = :modelVersion, " +
            "meanConfidence = :meanConfidence, durationMs = :durationMs, status = :status, " +
            "reason = :reason, createdAtEpochMs = :createdAtEpochMs, summary = NULL, " +
            "summarySource = NULL, summaryUpdatedAt = NULL WHERE id = :id",
    )
    suspend fun update(
        id: Long,
        text: String,
        engine: String,
        modelVersion: String,
        meanConfidence: Double,
        durationMs: Long,
        status: String,
        reason: String,
        createdAtEpochMs: Long,
    ): Int

    @Query("SELECT * FROM transcripts WHERE recordingId = :recordingId ORDER BY createdAtEpochMs DESC LIMIT 1")
    suspend fun byRecording(recordingId: Long): TranscriptEntity?

    /**
     * Scrive il riassunto senza toccare il testo trascritto: il worker del riassunto e quello
     * della trascrizione possono finire in qualunque ordine e nessuno dei due cancella l'altro.
     */
    @Query(
        "UPDATE transcripts SET summary = :summary, summarySource = :source, " +
            "summaryUpdatedAt = :updatedAt WHERE recordingId = :recordingId",
    )
    suspend fun updateSummary(recordingId: Long, summary: String, source: String, updatedAt: Long): Int

    @Query("SELECT * FROM transcripts WHERE recordingId = :recordingId ORDER BY createdAtEpochMs DESC LIMIT 1")
    fun observeByRecording(recordingId: Long): Flow<TranscriptEntity?>

    @Query("SELECT * FROM transcripts ORDER BY createdAtEpochMs DESC LIMIT :limit")
    suspend fun latest(limit: Int): List<TranscriptEntity>

    /** Solo le trascrizioni pubblicabili: la lista mostra l'icona quando il testo esiste. */
    @Query("SELECT recordingId FROM transcripts WHERE status = 'OK'")
    fun observeReadyRecordingIds(): Flow<List<Long>>

    @Query("DELETE FROM transcripts WHERE recordingId = :recordingId")
    suspend fun deleteByRecording(recordingId: Long): Int

    @Query("DELETE FROM transcripts")
    suspend fun deleteAll(): Int

    /** Pulizia chirurgica: tutto quello che non e' stato prodotto dal motore indicato. */
    @Query("DELETE FROM transcripts WHERE engine != :engine")
    suspend fun deleteAllExceptEngine(engine: String): Int

    @Query("SELECT COUNT(*) FROM transcripts")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM transcripts WHERE status = :status")
    suspend fun countByStatus(status: String): Int
}
