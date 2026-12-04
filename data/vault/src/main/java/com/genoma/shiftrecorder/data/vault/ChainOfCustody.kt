package com.genoma.shiftrecorder.data.vault

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Motore puro e deterministico per la catena di custodia append-only dei fascicoli.
 *
 * Ogni voce calcola la propria impronta come SHA-256 della concatenazione canonica:
 * `prevHash + "\n" + canonicalPayload(entry)`.
 * Nessun I/O, nessuna dipendenza esterna oltre a [ForensicHasher] e `org.json`.
 */
object ChainOfCustody {

    const val SCHEMA = "shiftrecorder.chain.v1"
    const val SEED_PREFIX = "shiftrecorder-coc-v1"

    data class EntryInput(
        val index: Int,
        val path: String?,
        val sha256: String,
        val bytes: Long,
        val mime: String,
        val origin: String,
        val addedAtEpochMs: Long,
    )

    data class ChainEntry(
        val index: Int,
        val path: String?,
        val sha256: String,
        val bytes: Long,
        val mime: String,
        val origin: String,
        val addedAtEpochMs: Long,
        val prevHash: String,
        val hash: String,
    )

    data class ChainDocument(
        val seed: String,
        val entries: List<ChainEntry>,
        val chainRoot: String,
    )

    data class ChainReport(
        val ok: Boolean,
        val checkedCount: Int,
        val chainRoot: String,
        val firstBrokenIndex: Int? = null,
        val expectedHash: String? = null,
        val actualHash: String? = null,
        val reason: String? = null,
    )

    /** Calcola il seed iniziale deterministico per un fascicolo/segnalazione. */
    fun seedFor(subject: String, counterparty: String, producedAtEpochMs: Long): String {
        val canonicalSeedInput = listOf(
            SEED_PREFIX,
            subject.trim(),
            counterparty.trim(),
            producedAtEpochMs.toString(),
        ).joinToString("|")
        return ForensicHasher.sha256(canonicalSeedInput.toByteArray(Charsets.UTF_8))
    }

    /**
     * Calcola l'hash append-only di una singola voce collegata a [prevHash].
     * Funzione pura: `SHA-256(prevHash + canonical(entry))`.
     */
    fun append(prevHash: String, entry: EntryInput): String {
        val normalizedPrev = prevHash.trim().lowercase(Locale.ROOT)
        val payload = canonicalPayload(entry)
        val material = "$normalizedPrev\n$payload"
        return ForensicHasher.sha256(material.toByteArray(Charsets.UTF_8))
    }

    /** Costruisce l'intera catena append-only a partire da [seed] e dalle voci ordinate. */
    fun build(seed: String, inputs: List<EntryInput>): ChainDocument {
        val normalizedSeed = seed.trim().lowercase(Locale.ROOT)
        var cursor = normalizedSeed
        val built = ArrayList<ChainEntry>(inputs.size)
        inputs.forEachIndexed { idx, raw ->
            val expectedIndex = idx + 1
            val normalizedInput = raw.copy(
                index = if (raw.index > 0) raw.index else expectedIndex,
                path = raw.path?.trim()?.takeIf { it.isNotEmpty() },
                sha256 = raw.sha256.trim().lowercase(Locale.ROOT),
                mime = raw.mime.trim().ifEmpty { "application/octet-stream" },
                origin = raw.origin.trim(),
            )
            val hash = append(cursor, normalizedInput)
            built += ChainEntry(
                index = normalizedInput.index,
                path = normalizedInput.path,
                sha256 = normalizedInput.sha256,
                bytes = normalizedInput.bytes,
                mime = normalizedInput.mime,
                origin = normalizedInput.origin,
                addedAtEpochMs = normalizedInput.addedAtEpochMs,
                prevHash = cursor,
                hash = hash,
            )
            cursor = hash
        }
        return ChainDocument(
            seed = normalizedSeed,
            entries = built,
            chainRoot = cursor,
        )
    }

    /**
     * Verifica una lista di [ChainEntry] senza accesso a DB o rete.
     * Se [seed] e' fornito, verifica anche che la prima voce parta esattamente da [seed]
     * e che l'eventuale [expectedRoot] coincida con l'ultimo hash della catena.
     */
    fun verify(
        entries: List<ChainEntry>,
        seed: String? = null,
        expectedRoot: String? = null,
    ): ChainReport {
        val normalizedSeed = seed?.trim()?.lowercase(Locale.ROOT)
        if (entries.isEmpty()) {
            val root = normalizedSeed ?: ""
            if (expectedRoot != null && !expectedRoot.trim().equals(root, ignoreCase = true)) {
                return ChainReport(
                    ok = false,
                    checkedCount = 0,
                    chainRoot = root,
                    firstBrokenIndex = 0,
                    expectedHash = expectedRoot.trim().lowercase(Locale.ROOT),
                    actualHash = root,
                    reason = "chainRoot non corrisponde al seed su catena vuota",
                )
            }
            return ChainReport(
                ok = true,
                checkedCount = 0,
                chainRoot = root,
            )
        }

        var expectedPrev = normalizedSeed ?: entries.first().prevHash.trim().lowercase(Locale.ROOT)
        if (normalizedSeed == null && expectedPrev.isEmpty()) {
            return ChainReport(
                ok = false,
                checkedCount = 0,
                chainRoot = "",
                firstBrokenIndex = 0,
                expectedHash = "<seed>",
                actualHash = "",
                reason = "prevHash iniziale mancante",
            )
        }

        entries.forEachIndexed { idx, entry ->
            val expectedSeqIndex = idx + 1
            if (entry.index != expectedSeqIndex) {
                val recomputed = append(
                    expectedPrev,
                    EntryInput(
                        index = expectedSeqIndex,
                        path = entry.path,
                        sha256 = entry.sha256,
                        bytes = entry.bytes,
                        mime = entry.mime,
                        origin = entry.origin,
                        addedAtEpochMs = entry.addedAtEpochMs,
                    ),
                )
                return ChainReport(
                    ok = false,
                    checkedCount = idx,
                    chainRoot = expectedPrev,
                    firstBrokenIndex = idx,
                    expectedHash = recomputed,
                    actualHash = entry.hash.trim().lowercase(Locale.ROOT),
                    reason = "indice non sequenziale alla posizione $idx: atteso $expectedSeqIndex, trovato ${entry.index}",
                )
            }

            val actualPrev = entry.prevHash.trim().lowercase(Locale.ROOT)
            if (actualPrev != expectedPrev) {
                return ChainReport(
                    ok = false,
                    checkedCount = idx,
                    chainRoot = expectedPrev,
                    firstBrokenIndex = idx,
                    expectedHash = expectedPrev,
                    actualHash = actualPrev,
                    reason = "rottura collegamento prevHash all'indice $idx",
                )
            }

            val recomputedHash = append(
                expectedPrev,
                EntryInput(
                    index = entry.index,
                    path = entry.path,
                    sha256 = entry.sha256,
                    bytes = entry.bytes,
                    mime = entry.mime,
                    origin = entry.origin,
                    addedAtEpochMs = entry.addedAtEpochMs,
                ),
            )
            val actualHash = entry.hash.trim().lowercase(Locale.ROOT)
            if (recomputedHash != actualHash) {
                return ChainReport(
                    ok = false,
                    checkedCount = idx,
                    chainRoot = expectedPrev,
                    firstBrokenIndex = idx,
                    expectedHash = recomputedHash,
                    actualHash = actualHash,
                    reason = "hash voce non valido all'indice $idx",
                )
            }

            expectedPrev = recomputedHash
        }

        if (expectedRoot != null && !expectedRoot.trim().equals(expectedPrev, ignoreCase = true)) {
            return ChainReport(
                ok = false,
                checkedCount = entries.size,
                chainRoot = expectedPrev,
                firstBrokenIndex = entries.size - 1,
                expectedHash = expectedRoot.trim().lowercase(Locale.ROOT),
                actualHash = expectedPrev,
                reason = "chainRoot finale non corrisponde all'ultimo hash della catena",
            )
        }

        return ChainReport(
            ok = true,
            checkedCount = entries.size,
            chainRoot = expectedPrev,
        )
    }

    fun toJsonObject(document: ChainDocument): JSONObject {
        val entriesArray = JSONArray()
        document.entries.forEach { entry ->
            entriesArray.put(
                JSONObject().apply {
                    put("index", entry.index)
                    put("path", entry.path ?: JSONObject.NULL)
                    put("sha256", entry.sha256)
                    put("bytes", entry.bytes)
                    put("mime", entry.mime)
                    put("origin", entry.origin)
                    put("addedAtEpochMs", entry.addedAtEpochMs)
                    put("prevHash", entry.prevHash)
                    put("hash", entry.hash)
                },
            )
        }
        return JSONObject().apply {
            put("schema", SCHEMA)
            put("seed", document.seed)
            put("entries", entriesArray)
            put("chainRoot", document.chainRoot)
        }
    }

    fun toJsonString(document: ChainDocument): String = toJsonObject(document).toString(2)

    fun fromJsonString(rawJson: String): ChainDocument {
        val root = JSONObject(rawJson)
        return fromJsonObject(root)
    }

    fun fromJsonObject(root: JSONObject): ChainDocument {
        val seed = root.optString("seed", "").trim()
        val chainRoot = root.optString("chainRoot", "").trim()
        val array = root.optJSONArray("entries") ?: JSONArray()
        val entries = ArrayList<ChainEntry>(array.length())
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val rawPath = if (item.isNull("path")) null else item.optString("path", "").takeIf { it.isNotEmpty() }
            entries += ChainEntry(
                index = item.optInt("index", i + 1),
                path = rawPath,
                sha256 = item.optString("sha256", ""),
                bytes = item.optLong("bytes", -1L),
                mime = item.optString("mime", ""),
                origin = item.optString("origin", ""),
                addedAtEpochMs = item.optLong("addedAtEpochMs", 0L),
                prevHash = item.optString("prevHash", ""),
                hash = item.optString("hash", ""),
            )
        }
        return ChainDocument(
            seed = seed,
            entries = entries,
            chainRoot = chainRoot,
        )
    }

    private fun canonicalPayload(entry: EntryInput): String {
        val pathField = entry.path?.trim().orEmpty()
        val shaField = entry.sha256.trim().lowercase(Locale.ROOT)
        val mimeField = entry.mime.trim()
        val originField = entry.origin.trim()
        return listOf(
            "index=${entry.index}",
            "path=$pathField",
            "sha256=$shaField",
            "bytes=${entry.bytes}",
            "mime=$mimeField",
            "origin=$originField",
            "addedAtEpochMs=${entry.addedAtEpochMs}",
        ).joinToString("|")
    }
}
