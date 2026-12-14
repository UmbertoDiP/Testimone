package com.genoma.shiftrecorder.engine.transcription

import org.json.JSONObject

/**
 * Vosk risponde con JSON: `{"text": "..."}` per i segmenti e, con `setWords(true)`,
 * `{"result":[{"conf":0.87,"word":"..."}],"text":"..."}`. Qui si estraggono testo e
 * confidenze vere; se il JSON e' rotto non si inventa nulla.
 */
object VoskResultParser {

    data class Parsed(
        val text: String,
        val confidences: List<Double>,
    ) {
        val meanConfidence: Double
            get() = if (confidences.isEmpty()) CONFIDENCE_UNKNOWN else confidences.average()
    }

    fun parse(json: String): Parsed {
        if (json.isBlank()) return Parsed("", emptyList())
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return Parsed("", emptyList())
        val text = root.optString("text", "").trim()
        val words = root.optJSONArray("result") ?: root.optJSONArray("partial")
        val confidences = buildList {
            if (words != null) {
                for (index in 0 until words.length()) {
                    val item = words.optJSONObject(index) ?: continue
                    if (item.has("conf")) {
                        val conf = item.optDouble("conf", Double.NaN)
                        if (!conf.isNaN()) add(conf)
                    }
                }
            }
        }
        return Parsed(text, confidences)
    }

    /** Unisce i segmenti in una frase sola: Vosk li separa ma il verbale e' uno. */
    fun join(parts: List<String>): String =
        parts.map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
