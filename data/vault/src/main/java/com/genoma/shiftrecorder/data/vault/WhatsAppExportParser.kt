package com.genoma.shiftrecorder.data.vault

import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * Un messaggio letto da un'esportazione WhatsApp. Il parser e' puro (zero Android):
 * la stessa logica si verifica su JVM con i formati reali di WhatsApp.
 */
data class ChatMessage(
    val sender: String?,
    val body: String,
    val sentAtEpochMs: Long,
    val outgoing: Boolean,
    val media: Boolean,
    val system: Boolean,
)

/**
 * Parser delle esportazioni WhatsApp ("Esporta chat").
 *
 * Forme del timestamp riconosciute (testate su fixture reali):
 *  - `[12/03/24, 14:05:33] Mario: testo`      (iPhone)
 *  - `12/03/24, 14:05 - Mario: testo`         (Android)
 *  - `3/12/24, 2:05 PM - Luke: testo`         (en-US, 12 ore)
 *  - `2024. 03. 27. 14:05 - Mario: testo`     (anno per primo)
 *  - `13.6.2018 klo 21.25.15 - Mario: ...`    (finlandese, ore col punto)
 *
 * L'ordine giorno/mese si deduce dal file; se non si puo' dedurre si usa gg/mm (prodotto italiano).
 */
object WhatsAppExportParser {

    data class Result(
        val chatName: String?,
        val messages: List<ChatMessage>,
        val dateOrder: String,
        val distinctSenders: Int,
        val unparsedLines: Int,
    )

    private const val HEADER =
        """^\[?(\d{1,4})[./-]\s?(\d{1,2})[./-]\s?(\d{1,4})\.?,?\s+(?:klo\s*|kl\.?\s*)?(\d{1,2})[:.](\d{2})(?:[:.](\d{2}))?\s*([AaPp]\.?\s?[Mm]\.?)?\]?\s*(?:[-–—]\s*)?(.*)$"""
    private val HEADER_RE = Regex(HEADER)

    private val ATTACHED = Regex(
        """<[^>]*?:\s*([^>]+?\.(?:jpe?g|png|webp|gif|mp4|3gp|opus|m4a|mp3|ogg|pdf|vcf|webm))>""",
        RegexOption.IGNORE_CASE,
    )
    private val ATTACHED_SUFFIX = Regex(
        """([\w\-. ()]+?\.(?:jpe?g|png|webp|gif|mp4|3gp|opus|m4a|mp3|ogg|pdf|vcf|webm))\s*\((?:file attached|allegato|adjunto|angehängt|pièce jointe)\)""",
        RegexOption.IGNORE_CASE,
    )
    private val OMITTED = listOf(
        "media omitted", "image omitted", "video omitted", "audio omitted", "sticker omitted",
        "document omitted", "gif omitted", "contact card omitted",
        "immagine omessa", "video omesso", "audio omesso", "file multimediale omesso",
        "imagen omitida", "média omis", "medien ausgelassen",
    )

    /** Nome del media citato nel testo (formato Android `<Allegato: file>` o iOS `file.jpg (file attached)`). */
    fun mediaName(body: String): String? =
        (ATTACHED.find(body) ?: ATTACHED_SUFFIX.find(body))
            ?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }

    fun isMedia(body: String): Boolean =
        mediaName(body) != null || OMITTED.any { body.contains(it, ignoreCase = true) }

    fun chatNameFromFileName(fileName: String): String? {
        val base = fileName.substringBeforeLast('.').trim()
        val prefixes = listOf(
            "WhatsApp Chat with ", "WhatsApp-Chat mit ", "Chat WhatsApp con ", "Chat de WhatsApp con ",
            "Conversa do WhatsApp com ", "WhatsApp-chat met ", "WhatsApp Chat mit ", "WhatsApp sohbeti ",
            "WhatsApp 聊天 ", "WhatsApp チャット ", "WhatsApp 채팅 ",
        )
        val hit = prefixes.firstOrNull { base.startsWith(it, ignoreCase = true) }
        return (hit?.let { base.drop(it.length) } ?: base).trim().ifBlank { null }
    }

    fun parse(text: String, chatName: String?, zone: ZoneId = ZoneId.systemDefault()): Result {
        // NBSP e NARROW NBSP sono normali nei formati europei: senza questa riga nessuna riga combacia.
        val clean = text.removePrefix("\uFEFF")
            .replace('\u00A0', ' ').replace('\u202F', ' ')
            .replace("\u200e", "").replace("\u200f", "")
        val lines = clean.split('\n')
        val order = detectOrder(lines)

        val drafts = mutableListOf<Draft>()
        var unparsed = 0
        lines.forEach { raw ->
            val line = raw.trimEnd('\r')
            val match = HEADER_RE.find(line)
            if (match == null) {
                val last = drafts.lastOrNull()
                if (last != null) {
                    // Anche le righe vuote fanno parte del messaggio: WhatsApp le conserva.
                    drafts[drafts.lastIndex] = last.copy(body = last.body + "\n" + line)
                } else if (line.isNotBlank()) {
                    unparsed++
                }
                return@forEach
            }
            val g = match.groupValues
            val first = g[1].toIntOrNull() ?: return@forEach
            val second = g[2].toIntOrNull() ?: return@forEach
            val third = g[3].toIntOrNull() ?: return@forEach
            var hour = g[4].toIntOrNull() ?: return@forEach
            val minute = g[5].toIntOrNull() ?: return@forEach
            val secondOfMinute = g[6].toIntOrNull() ?: 0
            val ampm = g[7].lowercase(Locale.ROOT).replace(".", "").replace(" ", "")
            val remainder = g[8]

            // L'ordine dedotto dal file decide chi e' il giorno: senza questo il 3/12 diventa sempre 3 dicembre.
            val year = if (order == "YYYY/MM/DD") first else third
            val (day, month) = when (order) {
                "MM/DD" -> second to first
                "YYYY/MM/DD" -> third to second
                else -> first to second
            }
            val fullYear = if (year < 100) 2000 + year else year
            if (ampm == "pm" && hour in 1..11) hour += 12
            if (ampm == "am" && hour == 12) hour = 0
            if (hour !in 0..23 || minute !in 0..59 || secondOfMinute !in 0..59) return@forEach

            val millis = runCatching {
                LocalDateTime.of(fullYear, month, day, hour, minute, secondOfMinute)
                    .atZone(zone).toInstant().toEpochMilli()
            }.getOrElse {
                unparsed++
                return@forEach
            }
            val (sender, body) = splitSender(remainder)
            drafts += Draft(millis, sender, body)
        }

        val senders = drafts.mapNotNull { it.sender }.distinct()
        val isGroup = senders.size > 1
        val messages = drafts.map { d ->
            ChatMessage(
                sender = d.sender,
                body = d.body.trim(),
                sentAtEpochMs = d.millis,
                outgoing = !isGroup && chatName != null && d.sender != null &&
                    !d.sender.equals(chatName, ignoreCase = true),
                media = isMedia(d.body),
                system = d.sender == null,
            )
        }.sortedBy { it.sentAtEpochMs }
        return Result(chatName, messages, order, senders.size, unparsed)
    }

    private fun splitSender(remainder: String): Pair<String?, String> {
        val idx = remainder.indexOf(": ")
        if (idx <= 0) return null to remainder
        val candidate = remainder.substring(0, idx).trim()
        val body = remainder.substring(idx + 2)
        val implausible = candidate.length > 60 || candidate.contains("http") ||
            candidate.contains("//") || candidate.contains('\n') || candidate.isEmpty()
        return if (implausible) null to remainder else candidate to body
    }

    private fun detectOrder(lines: List<String>): String {
        var dayFirst = false
        var monthFirst = false
        var yearFirst = false
        var twelveHour = false
        for (line in lines) {
            val m = HEADER_RE.find(line) ?: continue
            val a = m.groupValues[1].toIntOrNull() ?: continue
            val b = m.groupValues[2].toIntOrNull() ?: continue
            if (m.groupValues[7].isNotBlank()) twelveHour = true
            if (a > 31) { yearFirst = true; continue }
            if (a > 12) dayFirst = true
            if (b > 12) monthFirst = true
        }
        return when {
            yearFirst -> "YYYY/MM/DD"
            monthFirst && !dayFirst -> "MM/DD"
            // L'orologio a 12 ore e' tipico dei formati con mese prima (en-US): indizio, non certezza.
            twelveHour && !dayFirst -> "MM/DD"
            else -> "DD/MM"
        }
    }

    private data class Draft(val millis: Long, val sender: String?, val body: String)
}
