package com.genoma.shiftrecorder.data.vault

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Una riga per segmento registrato. Una singola chiamata puo' avere piu' segmenti
 * quando il motore Enhanced cade e si continua con lo Standalone: [sessionId] li lega.
 */
@Entity(
    tableName = "recordings",
    indices = [
        Index("sessionId"),
        Index("startedAtEpochMs"),
        Index("shiftId"),
    ],
)
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val shiftId: String,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long,
    val durationMs: Long,
    val phoneNumber: String?,
    val contactName: String?,
    val contactSource: String?,
    val engine: String,
    val source: String,
    val filePath: String,
    val fileSizeBytes: Long,
    val sha256: String,
    val segmentIndex: Int,
    val interrupted: Boolean,
    val notes: String?,
    val createdAtEpochMs: Long,
    /** Etichette canoniche in forma "|turno|riunione|": vuoto = nessuna. */
    val labels: String = "",
    /** INCOMING, OUTGOING, MISSED, REJECTED, UNKNOWN (metadato della chiamata). */
    val callType: String = "UNKNOWN",
    /** Slot della SIM che ha gestito la chiamata, -1 se non determinabile. */
    val simSlot: Int = -1,
    /** Account telefonico (Telecom, WhatsApp via CallLog, doppia SIM), null se ignoto. */
    val phoneAccount: String? = null,
    /** Tutto il resto che Android espone, in JSON: nessun metadato si perde. */
    val metadataJson: String = "{}",
    /** Sessione del registratore libero: lega le parti della stessa conversazione. */
    val liveGroupId: String? = null,
    /** Nome scelto per la sessione libera (es. "Colloquio con il capo"). */
    val liveTitle: String? = null,
    /**
     * Verdetto misurato alla chiusura del file: OK / TOO_SMALL / TOO_SHORT / LOW_SIGNAL / UNKNOWN.
     * Vuoto = righe scritte prima di questo controllo (non si inventa un giudizio retroattivo).
     */
    val quality: String = "",
    /** Byte al secondo misurati: rende il verdetto leggibile senza rifare il conto. */
    val qualityBytesPerSecond: Int = 0,
) {
    val labelList: List<String>
        get() = labels.split('|').map { it.trim() }.filter { it.isNotEmpty() }

    /** Indica se il file su disco e' cifrato at-rest con sidecar `.enc`. */
    val isEncryptedAtRest: Boolean
        get() = com.genoma.shiftrecorder.data.vault.crypto.SecureFileStore.isEncrypted(
            java.io.File(filePath),
        )
}
