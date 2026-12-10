package com.genoma.shiftrecorder.data.vault

import java.text.Normalizer
import java.util.Locale

/**
 * Etichette di contatto: una sola regola per app, registratore e pannello.
 *
 * Precedenza: nome dalla rubrica, poi il numero, poi il titolo del thread o il nome del file
 * originale. Solo se non c'e' nulla si scrive "Numero sconosciuto". Un'etichetta generica
 * ("WhatsApp", "Chiamata", "Sconosciuto", "SIM") non e' un nome: se esiste un numero vince il numero.
 */
object ContactLabels {

    /** Ultima risorsa, quando davvero non si sa niente. */
    const val UNKNOWN = "Numero sconosciuto"

    private const val MAX_SLUG = 60

    private val GENERIC: Set<String> = setOf(
        "whatsapp",
        "whatsapp business",
        "chat",
        "contatto",
        "contact",
        "chiamata",
        "chiamata registrata",
        "call",
        "recorded call",
        "sconosciuto",
        "sconosciuta",
        "sconosciuti",
        "unknown",
        "unknown number",
        "numero sconosciuto",
        "sim",
        "voip",
        "rec",
        "messaggio",
        "message",
    )

    /** Vero quando la stringa non identifica nessuno (vuota o etichetta generica). */
    fun isGeneric(raw: String?): Boolean {
        val key = normalizeKey(raw) ?: return true
        if (key in GENERIC) return true
        // I package arrivano come nome quando la notifica non porta il titolo del thread.
        return key.startsWith("com ") || key.startsWith("org ")
    }

    /** Nome da mostrare: nome, poi numero, poi titolo; [UNKNOWN] se non resta niente. */
    fun display(
        contactName: String?,
        phoneNumber: String?,
        fallbackTitle: String?,
        unknown: String = UNKNOWN,
    ): String = displayOrNull(contactName, phoneNumber, fallbackTitle) ?: unknown

    /** Come [display] ma null quando non si sa niente: chi chiama decide l'etichetta localizzata. */
    fun displayOrNull(contactName: String?, phoneNumber: String?, fallbackTitle: String?): String? =
        useful(contactName) ?: useful(phoneNumber) ?: useful(fallbackTitle)

    /** Nome e numero insieme ("Luca Bianchi · +39 333 123 4567"): il numero non si perde. */
    fun displayWithNumber(
        contactName: String?,
        phoneNumber: String?,
        fallbackTitle: String?,
        unknown: String = UNKNOWN,
        separator: String = " · ",
    ): String {
        val name = useful(contactName)
        val number = useful(phoneNumber)
        return when {
            name != null && number != null -> name + separator + number
            name != null -> name
            number != null -> number
            else -> useful(fallbackTitle) ?: unknown
        }
    }

    /**
     * Nome del file: `Nome-Numero` quando si conoscono entrambi, cosi' il numero resta nel nome.
     * Senza nome e senza numero si usa il titolo (thread, file originale) o [UNKNOWN].
     */
    fun fileSlug(
        contactName: String?,
        phoneNumber: String?,
        fallbackTitle: String?,
        maxLength: Int = MAX_SLUG,
    ): String {
        val name = useful(contactName)
        val digits = phoneNumber.orEmpty().filter { it.isDigit() }
        val title = useful(fallbackTitle)
        return when {
            name != null && digits.isNotEmpty() -> {
                val room = (maxLength - digits.length - 1).coerceAtLeast(1)
                asciiSlug(name, room).ifEmpty { "contatto" } + "-" + digits
            }
            name != null -> asciiSlug(name, maxLength).ifEmpty { asciiSlug(UNKNOWN, maxLength) }
            digits.isNotEmpty() -> digits
            title != null -> asciiSlug(title, maxLength).ifEmpty { asciiSlug(UNKNOWN, maxLength) }
            else -> asciiSlug(UNKNOWN, maxLength)
        }
    }

    /** Slug portabile: accenti piegati, separatori in "-", niente caratteri di controllo. */
    fun asciiSlug(raw: String, maxLength: Int = MAX_SLUG): String {
        val folded = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        val slug = folded.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-', '.', '_')
        val truncated = if (slug.length > maxLength) slug.take(maxLength).trim('-') else slug
        return truncated
    }

    private fun useful(raw: String?): String? =
        raw?.trim()?.takeIf { it.isNotEmpty() && !isGeneric(it) }

    private fun normalizeKey(raw: String?): String? =
        raw?.trim()?.lowercase(Locale.ROOT)
            ?.replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            ?.trim()
            ?.ifEmpty { null }
}
