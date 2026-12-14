package com.genoma.shiftrecorder.data.vault

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Trascrizione di una registrazione, prodotta sul telefono. Il testo resta in chiaro nella
 * tabella (il vault e' gia' cifrato at-rest): una riga per registrazione, l'ultima vince.
 */
@Entity(
    tableName = TranscriptSchema.TABLE,
    indices = [Index(value = ["recordingId"], unique = true)],
)
data class TranscriptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordingId: Long,
    val text: String,
    /** [TranscriptEngineName]: MLKIT oppure VOSK. */
    val engine: String,
    /** Versione del motore o nome del modello usato: serve a sapere chi ha scritto il testo. */
    val modelVersion: String,
    /** Media delle confidenze per parola; -1 quando il motore non la espone (ML Kit). */
    val meanConfidence: Double,
    val durationMs: Long,
    val createdAtEpochMs: Long,
    /** [TranscriptStatus]: OK, VUOTA, ERRORE, SCARTATA. */
    val status: String,
    /** [TranscriptReason]: perche' e' stata accettata o scartata, mai un'etichetta generica. */
    val reason: String = TranscriptReason.OK,
) {
    val isReady: Boolean get() = status == TranscriptStatus.OK

    /** Confidenza dichiarata solo se il motore l'ha misurata davvero. */
    val confidenceOrNull: Double? get() = meanConfidence.takeIf { it >= 0.0 }
}

object TranscriptStatus {
    const val OK = "OK"
    const val VUOTA = "VUOTA"
    const val ERRORE = "ERRORE"
    const val SCARTATA = "SCARTATA"

    val ALL = listOf(OK, VUOTA, ERRORE, SCARTATA)
}

object TranscriptEngineName {
    const val MLKIT = "MLKIT"
    const val VOSK = "VOSK"
}

object TranscriptReason {
    const val OK = "OK"

    /** Audio sotto i 3 secondi: non c'e' abbastanza voce per un testo utile. */
    const val TOO_SHORT_AUDIO = "TOO_SHORT_AUDIO"

    /** Picco sotto la soglia: il file e' digitale muto, come la chiamata del 2026-12-12. */
    const val SILENT = "SILENT"

    /** Poche parole o pochi caratteri: il motore ha restituito rumore, non una frase. */
    const val TEXT_TOO_THIN = "TEXT_TOO_THIN"

    /** Confidenza media misurata sotto 0,55. */
    const val LOW_CONFIDENCE = "LOW_CONFIDENCE"

    /** Il motore ha risposto senza testo. */
    const val EMPTY_TEXT = "EMPTY_TEXT"

    /** Nessun motore disponibile e modello di riserva assente: serve il download. */
    const val NEED_MODEL = "NEED_MODEL"

    /** La chiamata al motore e' fallita (errore o crash dell'SDK). */
    const val ENGINE_FAILED = "ENGINE_FAILED"

    /** Il motore non ha risposto entro il timeout. */
    const val TIMEOUT = "TIMEOUT"
}

/**
 * DDL unica della tabella `transcripts`: la usano la migrazione Room e il test JVM che
 * confronta colonna per colonna con [TranscriptEntity]. Due copie divergono, una no.
 */
object TranscriptSchema {
    const val TABLE = "transcripts"
    const val INDEX_RECORDING = "index_transcripts_recordingId"

    const val CREATE_TABLE = "CREATE TABLE IF NOT EXISTS `transcripts` (" +
        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`recordingId` INTEGER NOT NULL, " +
        "`text` TEXT NOT NULL, " +
        "`engine` TEXT NOT NULL, " +
        "`modelVersion` TEXT NOT NULL, " +
        "`meanConfidence` REAL NOT NULL, " +
        "`durationMs` INTEGER NOT NULL, " +
        "`createdAtEpochMs` INTEGER NOT NULL, " +
        "`status` TEXT NOT NULL, " +
        "`reason` TEXT NOT NULL)"

    const val CREATE_INDEX = "CREATE UNIQUE INDEX IF NOT EXISTS `$INDEX_RECORDING` " +
        "ON `$TABLE` (`recordingId`)"
}
