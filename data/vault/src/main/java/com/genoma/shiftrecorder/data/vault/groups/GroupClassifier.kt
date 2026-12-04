package com.genoma.shiftrecorder.data.vault.groups

import java.security.MessageDigest
import java.util.Locale

/**
 * Input locale per il classificatore: metadati di un thread WhatsApp/SMS.
 * Nessun testo di messaggio o PII lascia il dispositivo.
 */
data class ThreadSignal(
    val threadKey: String,
    val threadTitle: String,
    val messageCount: Int,
    val isWhatsAppGroup: Boolean = false,
    val recentDaysActive: Int = 0,
    val sampleKeywords: List<String> = emptyList(),
)

/**
 * Input locale opzionale dalla rubrica (usato solo se READ_CONTACTS e' concesso).
 */
data class ContactSignal(
    val displayName: String,
    val normalizedNumber: String? = null,
    val company: String? = null,
    val groupLabel: String? = null,
)

/**
 * Proposta prodotta dal classificatore locale puro.
 */
data class GroupSuggestion(
    val fingerprint: String,
    val name: String,
    val kind: String,
    val confidence: Float,
    val threadKeys: List<String>,
    val autoApproved: Boolean,
    val reason: String,
)

/**
 * Risultato completo di un giro di analisi locale.
 */
data class ClassificationResult(
    val suggestions: List<GroupSuggestion>,
    val usedAddressBook: Boolean,
    val skippedRejectedCount: Int,
    val totalCandidatesFound: Int,
)

/**
 * Motore puro di classificazione locale (zero rete, zero terze parti, deterministico).
 *
 * Regole vincolanti:
 * - I tre contenitori (work/family/friends) possono avere nomi sensati e multipli
 *   (es. "Lavoro 1", "Lavoro 2", "Famiglia", "Amici", oppure il nome del gruppo WhatsApp reale).
 * - Per gli utenti normali: max 3 suggerimenti per giro; i gruppi rifiutati sono esclusi per sempre.
 * - Per l'admin (`isAdmin = true`): TUTTI i gruppi rilevati sono auto-approvati senza tetto di 3.
 * - Se la rubrica non e' disponibile (`contacts.isEmpty()` / permesso negato), lavora sui soli
 *   metadati WhatsApp dichiarando `usedAddressBook = false`.
 */
object GroupClassifier {

    private val tokenSplit = Regex("[^\\p{L}\\p{Nd}]+")

    fun classify(
        threads: List<ThreadSignal>,
        contacts: List<ContactSignal> = emptyList(),
        rejectedFingerprints: Set<String> = emptySet(),
        existingGroupNames: Set<String> = emptySet(),
        isAdmin: Boolean = false,
        addressBookAvailable: Boolean = contacts.isNotEmpty(),
    ): ClassificationResult {
        if (threads.isEmpty()) {
            return ClassificationResult(
                suggestions = emptyList(),
                usedAddressBook = addressBookAvailable,
                skippedRejectedCount = 0,
                totalCandidatesFound = 0,
            )
        }

        val contactByName = contacts
            .filter { it.displayName.isNotBlank() }
            .associateBy { normalize(it.displayName) }

        data class ScoredThread(
            val thread: ThreadSignal,
            val kind: String,
            val confidence: Float,
            val preferredName: String?,
            val reason: String,
        )

        val scored = threads.mapNotNull { thread ->
            scoreThread(thread, contactByName)?.let { (kind, conf, preferredName, reason) ->
                if (conf >= GroupRules.MIN_CONFIDENCE) {
                    ScoredThread(thread, kind, conf, preferredName, reason)
                } else {
                    null
                }
            }
        }

        // Raggruppa per (kind, bucket): i gruppi WhatsApp reali con nome distintivo diventano
        // gruppi autonomi (es. "Lavoro - Turni Nord" o "Calcetto Giovedi"), mentre le chat 1:1
        // dello stesso contenitore vengono raccolte nel contenitore o suddivise per azienda.
        val buckets = linkedMapOf<String, MutableList<ScoredThread>>()
        for (item in scored) {
            val bucketKey = when {
                item.thread.isWhatsAppGroup -> "${item.kind}|wa:${normalize(item.thread.threadTitle)}"
                !item.preferredName.isNullOrBlank() -> "${item.kind}|ctx:${normalize(item.preferredName)}"
                else -> "${item.kind}|default"
            }
            buckets.getOrPut(bucketKey) { mutableListOf() }.add(item)
        }

        val usedNames = existingGroupNames.map { normalize(it) }.toMutableSet()
        val kindCounters = mutableMapOf<String, Int>()
        val rawCandidates = mutableListOf<GroupSuggestion>()
        var skippedRejected = 0

        for ((_, items) in buckets) {
            val primary = items.maxByOrNull { it.confidence } ?: continue
            val kind = primary.kind
            val threadKeys = items.map { it.thread.threadKey }.distinct().sorted()
            val fingerprint = stableFingerprint(kind, threadKeys)

            if (fingerprint in rejectedFingerprints) {
                skippedRejected++
                continue
            }

            val proposedName = chooseSensibleName(
                kind = kind,
                items = items.map { it.thread },
                preferredName = primary.preferredName,
                usedNames = usedNames,
                kindCounters = kindCounters,
            )
            usedNames.add(normalize(proposedName))

            val avgConfidence = (items.sumOf { it.confidence.toDouble() } / items.size)
                .toFloat()
                .coerceIn(0f, 1f)

            rawCandidates.add(
                GroupSuggestion(
                    fingerprint = fingerprint,
                    name = proposedName,
                    kind = kind,
                    confidence = avgConfidence,
                    threadKeys = threadKeys,
                    autoApproved = isAdmin,
                    reason = primary.reason,
                ),
            )
        }

        val ordered = rawCandidates.sortedWith(
            compareByDescending<GroupSuggestion> { it.confidence }
                .thenByDescending { it.threadKeys.size }
                .thenBy { it.name },
        )

        val finalList = if (isAdmin) {
            ordered
        } else {
            ordered.take(GroupRules.MAX_SUGGESTIONS_PER_ROUND)
        }

        return ClassificationResult(
            suggestions = finalList,
            usedAddressBook = addressBookAvailable,
            skippedRejectedCount = skippedRejected,
            totalCandidatesFound = rawCandidates.size,
        )
    }

    private fun scoreThread(
        thread: ThreadSignal,
        contactByName: Map<String, ContactSignal>,
    ): ScoredMatch? {
        val titleTokens = tokenize(thread.threadTitle)
        val extraTokens = thread.sampleKeywords.flatMap { tokenize(it) }
        val allTokens = titleTokens + extraTokens

        val contact = contactByName[normalize(thread.threadTitle)]
        val company = contact?.company?.trim()?.takeIf { it.isNotEmpty() }
        val contactGroup = contact?.groupLabel?.trim()?.takeIf { it.isNotEmpty() }
        val contactTokens = buildList {
            company?.let { addAll(tokenize(it)) }
            contactGroup?.let { addAll(tokenize(it)) }
        }

        var bestKind: String? = null
        var bestScore = 0f
        var bestReason = ""

        for (spec in GroupRules.SPECS) {
            var score = 0f
            val reasons = mutableListOf<String>()

            val titleHits = titleTokens.count { it in spec.keywords }
            if (titleHits > 0) {
                score += (0.45f + (titleHits - 1) * 0.12f).coerceAtMost(0.68f)
                reasons.add("titolo chat")
            }

            val keywordHits = extraTokens.count { it in spec.keywords }
            if (keywordHits > 0) {
                score += (0.20f + (keywordHits - 1) * 0.08f).coerceAtMost(0.35f)
                reasons.add("parole chiave")
            }

            val contactHits = contactTokens.count { it in spec.contactNoteKeywords || it in spec.keywords }
            if (contactHits > 0) {
                score += 0.35f
                reasons.add("rubrica")
            }

            if (spec.kind == GroupRules.KIND_WORK && company != null && titleHits == 0) {
                score += 0.48f
                reasons.add("azienda in rubrica")
            }

            // Frequenza e gruppi WhatsApp reali alzano la confidenza se c'e' gia' un segnale semantico.
            if (score > 0f) {
                if (thread.isWhatsAppGroup) {
                    score += 0.12f
                    reasons.add("gruppo WhatsApp")
                }
                if (thread.messageCount >= 20 || thread.recentDaysActive >= 5) {
                    score += 0.08f
                    reasons.add("frequenza")
                }
            }

            val bounded = score.coerceAtMost(0.99f)
            if (bounded > bestScore) {
                bestScore = bounded
                bestKind = spec.kind
                bestReason = reasons.distinct().joinToString(", ")
            }
        }

        // Un gruppo WhatsApp reale con alta frequenza ma nessuna parola chiave nota diventa `custom`
        // (mai inventare un mittente o forzare una categoria sbagliata).
        if (bestKind == null && thread.isWhatsAppGroup && thread.messageCount >= 10) {
            return ScoredMatch(
                kind = GroupRules.KIND_CUSTOM,
                confidence = 0.55f,
                preferredName = cleanName(thread.threadTitle),
                reason = "gruppo WhatsApp attivo",
            )
        }

        val kind = bestKind ?: return null
        val preferredName = when {
            thread.isWhatsAppGroup -> cleanName(thread.threadTitle)
            kind == GroupRules.KIND_WORK && company != null -> cleanName("${GroupRules.baseLabelFor(kind)} - $company")
            else -> null
        }

        return ScoredMatch(
            kind = kind,
            confidence = bestScore,
            preferredName = preferredName,
            reason = bestReason.ifEmpty { "euristica locale" },
        )
    }

    private fun chooseSensibleName(
        kind: String,
        items: List<ThreadSignal>,
        preferredName: String?,
        usedNames: Set<String>,
        kindCounters: MutableMap<String, Int>,
    ): String {
        val base = GroupRules.baseLabelFor(kind)
        val candidate = preferredName?.takeIf { it.isNotBlank() }
            ?: items.firstOrNull { it.isWhatsAppGroup }?.threadTitle?.let { cleanName(it) }
            ?: base

        if (normalize(candidate) !in usedNames) {
            if (normalize(candidate) == normalize(base)) {
                kindCounters[kind] = (kindCounters[kind] ?: 0) + 1
            }
            return candidate.take(GroupRules.MAX_NAME_LENGTH)
        }

        var idx = (kindCounters[kind] ?: 1)
        while (true) {
            idx++
            val numbered = "$base $idx".take(GroupRules.MAX_NAME_LENGTH)
            if (normalize(numbered) !in usedNames) {
                kindCounters[kind] = idx
                return numbered
            }
        }
    }

    fun stableFingerprint(kind: String, threadKeys: List<String>): String {
        val canonical = kind + "|" + threadKeys.distinct().sorted().joinToString(",")
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun cleanName(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").take(GroupRules.MAX_NAME_LENGTH)

    private fun tokenize(text: String): List<String> =
        text.lowercase(Locale.ROOT)
            .split(tokenSplit)
            .map { it.trim() }
            .filter { it.length >= 2 }

    private fun normalize(text: String): String =
        text.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private data class ScoredMatch(
        val kind: String,
        val confidence: Float,
        val preferredName: String?,
        val reason: String,
    )
}

