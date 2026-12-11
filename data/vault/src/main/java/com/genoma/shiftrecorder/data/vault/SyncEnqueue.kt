package com.genoma.shiftrecorder.data.vault

/**
 * Cosa finisce nell'outbox di sync quando una registrazione entra nel vault.
 *
 * Il server accetta solo metadati immutabili (`recording_meta`): qui non passa ne' il numero,
 * ne' il contatto, ne' il testo. L'identita' dell'operazione e' la sessione di cattura piu' il
 * segmento, cosi' due telefoni che sincronizzano lo stesso file parlano dello stesso oggetto.
 */
data class SyncOpSeed(
    val opId: String,
    val entity: String,
    val entityId: String,
    val op: String,
    val version: Int,
    val payloadSha256: String?,
)

object SyncEnqueue {

    const val ENTITY_RECORDING_META = "recording_meta"

    /** L'id deve passare la validazione del worker: [A-Za-z0-9_.:-]{1,128}. */
    fun recordingEntityId(sessionId: String, segmentIndex: Int): String {
        val safe = sessionId.trim().replace(Regex("[^A-Za-z0-9_.:-]"), "-").take(100)
        return "$safe:s${segmentIndex.coerceAtLeast(0)}"
    }

    fun forRecording(
        opId: String,
        sessionId: String,
        segmentIndex: Int,
        payloadSha256: String?,
    ): SyncOpSeed = SyncOpSeed(
        opId = opId,
        entity = ENTITY_RECORDING_META,
        entityId = recordingEntityId(sessionId, segmentIndex),
        op = "upsert",
        version = 1,
        payloadSha256 = payloadSha256?.takeIf { it.length == 64 },
    )
}