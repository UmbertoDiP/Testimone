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
    /** [TranscriptEngineName]: oggi WHISPER; MLKIT e VOSK restano solo per le righe storiche. */
    val engine: String,
    /** Versione del motore o nome del modello usato: serve a sapere chi ha scritto il testo. */
    val modelVersion: String,
    /** Media delle confidenze per parola; -1 quando il motore non la espone. */
    val meanConfidence: Double,
    val durationMs: Long,
    val createdAtEpochMs: Long,
    /** [TranscriptStatus]: OK, VUOTA, ERRORE, SCARTATA. */
    val status: String,
    /** [TranscriptReason]: perche' e' stata accettata o scartata, mai un'etichetta generica. */
    val reason: String = TranscriptReason.OK,
    /** Punti del riassunto, uno per riga. Null finche' nessuno l'ha generato. */
    val summary: String? = null,
    /** [TranscriptSummarySource]: chi ha scritto il riassunto, mai un'etichetta vuota. */
    val summarySource: String? = null,
    val summaryUpdatedAt: Long? = null,
) {
    val isReady: Boolean get() = status == TranscriptStatus.OK

    /** I pallini salvati, gia' puliti dal prefisso: la UI non deve conoscere il formato. */
    val summaryBullets: List<String> get() = SummaryBullets.parse(summary)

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
    const val WHISPER = "WHISPER"
}

/**
 * Chi ha prodotto il riassunto: il modello di testo del cloud oppure la selezione
 * deterministica fatta sul telefono. La UI traduce il codice, il codice non si traduce.
 */
object TranscriptSummarySource {
    const val DEEPSEEK = "deepseek"
    const val LOCAL = "locale"

    val ALL = listOf(DEEPSEEK, LOCAL)
}

/**
 * Formato dei pallini, in un solo posto: la risposta del modello, il riassunto locale e il
 * testo mostrato devono essere la stessa cosa. Accetta "-", "*", "- " e liste numerate.
 */
object SummaryBullets {
    const val MAX = 9

    private val PREFIX = Regex("^\\s*(?:[-*•]|\\d+[.)])\\s*")

    fun parse(raw: String?): List<String> =
        raw.orEmpty()
            .lineSequence()
            .map { it.replace(PREFIX, "").trim() }
            .filter { it.isNotEmpty() }
            .take(MAX)
            .toList()

    /** Il testo da salvare nel database e da esportare: un punto per riga, prefisso "- ". */
    fun render(bullets: List<String>): String =
        bullets.asSequence()
            .map { it.replace(PREFIX, "").trim() }
            .filter { it.isNotEmpty() }
            .take(MAX)
            .joinToString("\n") { "- $it" }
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
 * Le tre colonne del riassunto sono nullable e la migrazione 15 -> 16 le aggiunge solo
 * se mancano: un database creato da una build nuova ma dichiarato vecchio non si rompe.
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
        "`reason` TEXT NOT NULL, " +
        "`summary` TEXT, " +
        "`summarySource` TEXT, " +
        "`summaryUpdatedAt` INTEGER)"

    const val CREATE_INDEX = "CREATE UNIQUE INDEX IF NOT EXISTS `$INDEX_RECORDING` " +
        "ON `$TABLE` (`recordingId`)"

    /** Colonne del riassunto, con la definizione esatta che Room si aspetta. */
    val SUMMARY_COLUMNS = listOf(
        "summary" to "TEXT",
        "summarySource" to "TEXT",
        "summaryUpdatedAt" to "INTEGER",
    )
}
