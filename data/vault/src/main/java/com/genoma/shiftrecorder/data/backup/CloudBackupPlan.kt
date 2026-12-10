package com.genoma.shiftrecorder.data.backup

/**
 * Candidato al backup: un file del vault con la sua impronta.
 * [path] e' il nome logico dentro l'archivio (non il percorso del telefono), cosi' il
 * manifest resta leggibile anche se il vault cambia cartella.
 */
data class CloudCandidate(
    val path: String,
    val kind: String,
    val sourcePath: String,
    val sizeBytes: Long,
    val sha256: String,
    val startedAtEpochMs: Long? = null,
    val contactName: String? = null,
    val phoneNumber: String? = null,
    val labels: List<String> = emptyList(),
    val importBatchSha256: String? = null,
    val durationMs: Long? = null,
    val quality: String? = null,
    val qualityBytesPerSecond: Int? = null,
)

/**
 * Decide cosa caricare. Il criterio e' l'impronta del contenuto: lo stesso file
 * (anche copiato o rinominato) non si carica due volte.
 */
object CloudBackupPlan {

    /** I file nuovi, nell'ordine dei candidati, senza duplicati ne' gia' caricati. */
    fun select(candidates: List<CloudCandidate>, uploaded: Set<String>): List<CloudCandidate> {
        val seen = HashSet<String>(uploaded)
        val out = ArrayList<CloudCandidate>(candidates.size)
        for (candidate in candidates) {
            if (candidate.sha256.isBlank()) continue
            if (candidate.sizeBytes <= 0L) continue
            if (!seen.add(candidate.sha256.lowercase())) continue
            out += candidate
        }
        return out
    }

    /**
     * Id del manifest: coincide con il chunkId (base64url) del suo unico chunk, cosi' chi
     * scarica il manifest puo' decifrarlo senza indovinare l'impronta.
     */
    fun manifestId(chunkId: String): String {
        val clean = chunkId.trim().filter { it in "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-" }
        require(clean.length in 8..62) { "chunkId non valido per l'id del manifest" }
        return "m-" + clean
    }

    /** Id del worker: 8-64 caratteri, solo lettere, cifre, trattino e underscore. */
    fun remoteId(prefix: String, sha256: String): String {
        val cleanPrefix = prefix.trim().filter { it in "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_" }
        require(cleanPrefix.isNotEmpty()) { "prefisso backup mancante" }
        val clean = sha256.lowercase().filter { it in "0123456789abcdef" }.take(56)
        require(clean.length >= 6) { "sha256 insufficiente per generare id valido" }
        return (cleanPrefix + "-" + clean).take(64)
    }
}
