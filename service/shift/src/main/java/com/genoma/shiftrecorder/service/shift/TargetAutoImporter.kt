package com.genoma.shiftrecorder.service.shift

import com.genoma.shiftrecorder.data.vault.RecordingTargetRepository

/**
 * Popola i soggetti da registrare al primo avvio: prima i contatti WhatsApp,
 * altrimenti la rubrica intera (fallback dichiarato nella UI).
 */
class TargetAutoImporter(
    private val settings: ShiftSettings,
    private val directory: ContactDirectory,
    private val targets: RecordingTargetRepository,
) {

    suspend fun runIfNeeded(): Int {
        if (!settings.autoImportWhatsApp()) return 0
        if (targets.count() > 0) return 0

        val whatsApp = runCatching { directory.whatsAppContacts() }.getOrDefault(emptyList())
        val source = if (whatsApp.isNotEmpty()) "WHATSAPP" else "CONTACT"
        val entries = (if (whatsApp.isNotEmpty()) whatsApp else directory.contacts())
            .map { Triple(it.number, it.displayName, source) }

        val inserted = targets.addAll(entries)
        settings.markAutoImportAt()
        return inserted
    }
}
