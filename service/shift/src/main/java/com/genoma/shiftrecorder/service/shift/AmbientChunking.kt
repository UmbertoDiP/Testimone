package com.genoma.shiftrecorder.service.shift

/**
 * Un ambient lasciato acceso produceva UN file solo: il 2026-12-11 un segmento e' arrivato a 44 MB
 * e la cifratura e' andata in OutOfMemory, quindi il chunk non entrava nemmeno nel vault.
 * Qui vive la regola (pura, testabile) che spezza la registrazione ambientale in parti.
 */
object AmbientChunking {

    /** Durata di una parte: 30 minuti, circa 14 MB a 16 kHz mono (misurato: 488 KB/minuto). */
    const val CHUNK_MS: Long = 30L * 60L * 1000L

    /**
     * Una parte si chiude e se ne apre subito un'altra solo se era davvero ambient:
     * una sessione libera ha gia' il suo spezzatino (`LIVE_CHUNK_MS`) e una chiamata non si tocca.
     */
    fun shouldRotate(
        kind: ActiveKind?,
        liveGroupId: String?,
        elapsedMs: Long,
        chunkMs: Long = CHUNK_MS,
    ): Boolean = kind == ActiveKind.AMBIENT && liveGroupId == null && elapsedMs >= chunkMs
}