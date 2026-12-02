package com.genoma.shiftrecorder.data.vault

/**
 * Encoder CSV minimale (RFC 4180): virgolette raddoppiate, campi con separatori
 * o newline racchiusi tra virgolette. Puro, cosi' e' verificabile con unit test JVM.
 */
object CsvEncoder {

    fun escape(value: String?): String {
        if (value == null) return ""
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' || it == ';' }
        val escaped = value.replace("\"", "\"\"")
        return if (needsQuotes) "\"$escaped\"" else escaped
    }

    fun row(values: List<String?>): String = values.joinToString(separator = ",") { escape(it) }

    fun document(header: List<String>, rows: List<List<String?>>): String = buildString {
        append(row(header))
        append("\r\n")
        rows.forEach { values ->
            append(row(values))
            append("\r\n")
        }
    }
}
