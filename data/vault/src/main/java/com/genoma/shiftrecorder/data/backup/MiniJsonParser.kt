package com.genoma.shiftrecorder.data.backup

/**
 * Parser JSON minimo per le risposte del worker.
 *
 * Perche' non org.json: le risposte vanno lette anche nei test JVM, dove le classi
 * Android sono stub. Qui non servono dipendenze e il comportamento e' verificabile.
 * Ogni errore di sintassi e' esplicito: una risposta troncata non deve sembrare vuota.
 */
object MiniJsonParser {

    fun parse(text: String): Any? {
        val reader = Reader(text)
        val value = reader.value()
        reader.skipSpaces()
        if (!reader.done()) throw MiniJsonException("contenuto dopo il valore alla posizione ${reader.position()}")
        return value
    }

    @Suppress("UNCHECKED_CAST")
    fun parseObject(text: String): Map<String, Any?> =
        (parse(text) as? Map<String, Any?>) ?: throw MiniJsonException("atteso un oggetto JSON")

    class MiniJsonException(message: String) : Exception(message)

    private class Reader(private val text: String) {
        private var index = 0

        fun position(): Int = index
        fun done(): Boolean = index >= text.length

        fun skipSpaces() {
            while (index < text.length && text[index].isWhitespace()) index++
        }

        fun value(): Any? {
            skipSpaces()
            if (done()) throw MiniJsonException("fine inattesa del JSON")
            return when (val char = text[index]) {
                '{' -> obj()
                '[' -> array()
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (char == '-' || char.isDigit()) number() else {
                    throw MiniJsonException("carattere '$char' inatteso alla posizione $index")
                }
            }
        }

        private fun obj(): Map<String, Any?> {
            expect('{')
            val out = LinkedHashMap<String, Any?>()
            skipSpaces()
            if (peek() == '}') {
                index++
                return out
            }
            while (true) {
                skipSpaces()
                val key = string()
                skipSpaces()
                expect(':')
                out[key] = value()
                skipSpaces()
                when (peek()) {
                    ',' -> index++
                    '}' -> {
                        index++
                        return out
                    }
                    else -> throw MiniJsonException("attesi ',' o '}' alla posizione $index")
                }
            }
        }

        private fun array(): List<Any?> {
            expect('[')
            val out = ArrayList<Any?>()
            skipSpaces()
            if (peek() == ']') {
                index++
                return out
            }
            while (true) {
                out.add(value())
                skipSpaces()
                when (peek()) {
                    ',' -> index++
                    ']' -> {
                        index++
                        return out
                    }
                    else -> throw MiniJsonException("attesi ',' o ']' alla posizione $index")
                }
            }
        }

        private fun string(): String {
            expect('"')
            val out = StringBuilder()
            while (index < text.length) {
                val char = text[index++]
                when (char) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (index >= text.length) throw MiniJsonException("escape incompleto")
                        val escaped = text[index++]
                        when (escaped) {
                            '"', '\\', '/' -> out.append(escaped)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (index + 4 > text.length) throw MiniJsonException("\\u incompleto")
                                val hex = text.substring(index, index + 4)
                                index += 4
                                out.append(hex.toInt(16).toChar())
                            }
                            else -> throw MiniJsonException("escape '\\$escaped' non valido")
                        }
                    }
                    else -> out.append(char)
                }
            }
            throw MiniJsonException("stringa non chiusa")
        }

        private fun number(): Number {
            val start = index
            if (peek() == '-') index++
            while (index < text.length && text[index].isDigit()) index++
            var isDouble = false
            if (index < text.length && text[index] == '.') {
                isDouble = true
                index++
                while (index < text.length && text[index].isDigit()) index++
            }
            if (index < text.length && (text[index] == 'e' || text[index] == 'E')) {
                isDouble = true
                index++
                if (index < text.length && (text[index] == '+' || text[index] == '-')) index++
                while (index < text.length && text[index].isDigit()) index++
            }
            val raw = text.substring(start, index)
            return if (isDouble) raw.toDouble() else raw.toLongOrNull() ?: raw.toDouble()
        }

        private fun literal(word: String, value: Any?): Any? {
            if (!text.startsWith(word, index)) throw MiniJsonException("atteso '$word' alla posizione $index")
            index += word.length
            return value
        }

        private fun peek(): Char? = if (index < text.length) text[index] else null

        private fun expect(char: Char) {
            if (index >= text.length || text[index] != char) {
                throw MiniJsonException("atteso '$char' alla posizione $index")
            }
            index++
        }
    }
}
