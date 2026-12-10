package com.genoma.shiftrecorder.data.vault

import java.io.File

/**
 * Segmenti rimasti su disco senza riga nel vault.
 *
 * Perche' esiste: la scrittura nel vault (cifratura, hash della catena, insert) e' stata spostata
 * fuori dal percorso critico della cattura per non far perdere una chiamata in arrivo (difetto
 * misurato il 2026-12-10). Se il processo muore in quella finestra il file resta in chiaro e senza
 * riga: qui si riconosce e si recupera, invece di lasciare audio invisibile nell'app.
 */
object OrphanRecordings {

    /** Bitrate di cattura: 64 kbit/s mono, cioe' 8000 byte al secondo. */
    private const val BYTES_PER_SECOND = 8_000L

    /**
     * File audio nella cartella che il vault non conosce. Ordine dal piu' vecchio: il recupero
     * li inserisce nello stesso ordine in cui sono stati registrati.
     */
    fun find(dir: File, indexedPaths: Set<String>): List<File> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val normalized = indexedPaths.mapNotNull { runCatching { File(it).absolutePath }.getOrNull() }.toSet()
        return dir.listFiles()
            ?.filter { it.isFile && it.extension.equals("m4a", ignoreCase = true) }
            ?.filter { it.absolutePath !in normalized }
            ?.sortedBy { it.lastModified() }
            ?: emptyList()
    }

    /** Durata stimata dal peso: serve a non dichiarare "0 secondi" un segmento vero. */
    fun estimatedDurationMs(bytes: Long): Long =
        if (bytes <= 0L) 0L else (bytes * 1000L) / BYTES_PER_SECOND
}