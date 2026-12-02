package com.genoma.shiftrecorder.data.vault

/** Una conversazione registrata dal vivo, composta da una o piu' parti salvate. */
data class LiveSession(
    val groupId: String,
    val title: String,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long,
    val durationMs: Long,
    val parts: Int,
    val bytes: Long,
)

/**
 * Raggruppa le righe del vault in sessioni libere. Vive qui (e non nel repository)
 * perche' e' pura: si prova senza database ne' telefono.
 */
object LiveSessionGrouper {

    fun group(records: List<RecordingEntity>): List<LiveSession> =
        records
            .filter { !it.liveGroupId.isNullOrBlank() }
            .groupBy { it.liveGroupId!! }
            .map { (groupId, rows) ->
                LiveSession(
                    groupId = groupId,
                    title = rows.firstNotNullOfOrNull { r -> r.liveTitle?.takeIf { it.isNotBlank() } }
                        ?: rows.firstNotNullOfOrNull { r -> r.contactName?.takeIf { it.isNotBlank() } }
                        ?: "",
                    startedAtEpochMs = rows.minOf { it.startedAtEpochMs },
                    endedAtEpochMs = rows.maxOf { it.endedAtEpochMs },
                    durationMs = rows.sumOf { it.durationMs },
                    parts = rows.size,
                    bytes = rows.sumOf { it.fileSizeBytes },
                )
            }
            .sortedByDescending { it.startedAtEpochMs }
}
