package com.genoma.shiftrecorder.live

import java.security.MessageDigest
import java.util.Locale

/**
 * Regole pure dell'acquisizione continua: impronte, chiavi dei thread e riconoscimento
 * delle chiamate WhatsApp. Stanno qui per essere testabili senza Android.
 */
object LiveKeys {

    /** Un SMS compare una volta sola: la stessa impronta non crea doppioni. */
    fun smsFingerprint(address: String, dateMs: Long, body: String): String =
        sha256(listOf("sms", address.trim(), dateMs.toString(), body.trim()))

    /**
     * La stessa notifica puo' ripetersi (aggiornamenti del gruppo): il minuto fa da finestra
     * e lo stesso testo nello stesso minuto non entra due volte.
     */
    fun whatsAppFingerprint(thread: String, text: String, postedAtMs: Long): String {
        val bucket = postedAtMs / 60_000L
        return sha256(listOf("wa", thread.trim(), bucket.toString(), text.trim()))
    }

    /** Numero normalizzato per la chiave del thread: solo cifre e un eventuale + iniziale. */
    fun normalizeNumber(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "unknown"
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return "unknown"
        return if (trimmed.startsWith("+")) "+$digits" else digits
    }

    fun smsThreadKey(address: String): String = "sms:" + normalizeNumber(address)

    /** Nome del thread WhatsApp: un gruppo o un contatto, mai vuoto. */
    fun whatsAppThreadKey(thread: String): String {
        val clean = thread.trim().replace(Regex("\\s+"), " ")
        return "wa:" + (clean.ifEmpty { "WhatsApp" }.lowercase(Locale.ROOT))
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "unknown" }
    }

    /**
     * Le notifiche di chiamata WhatsApp arrivano come testo ("Chiamata persa", "Chiamata in
     * corso") oppure con categoria di chiamata: sono eventi, non messaggi di testo.
     */
    fun isWhatsAppCall(text: String, category: String?): Boolean {
        if (category == "call") return true
        val lower = text.lowercase(Locale.ROOT)
        return lower.contains("chiamata") &&
            (lower.contains("persa") || lower.contains("in arrivo") ||
                lower.contains("in uscita") || lower.contains("in corso") ||
                lower.contains("non risposta"))
    }

    /** Direzione della chiamata WhatsApp, per il campo outgoing. */
    fun isOutgoingCall(text: String): Boolean =
        text.lowercase(Locale.ROOT).contains("in uscita")

    fun sha256(parts: List<String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(parts.joinToString("|").toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(bytes.size * 2)
        for (b in bytes) hex.append(String.format(Locale.US, "%02x", b))
        return hex.toString()
    }
}
