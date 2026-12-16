package com.genoma.shiftrecorder.engine.transcription

/**
 * Toglie le ripetizioni degenerative di whisper: quando il decodificatore non ha parlato
 * valido ripete lo stesso frammento per minuti, e il testo diventa inutilizzabile.
 *
 * Perche' serve oltre ai parametri (`temperature_inc`, `no_context`): quelli riducono il
 * fenomeno, non lo eliminano. Misurato il 2026-12-16 su 36 trascrizioni reali: 4 contenevano
 * un frammento ripetuto 3-4 volte di fila (es. "Siete le voce." x4 su 8 minuti).
 *
 * Regole, deliberatamente prudenti:
 * - frammento di 2+ parole ripetuto 3+ volte di fila -> resta una copia;
 * - parola singola ripetuta 6+ volte -> resta una copia (sotto quella soglia un "no no no"
 *   e' lingua vera, non degrado).
 * Non tocca il testo quando non c'e' nulla da togliere.
 */
object TranscriptLoopGuard {

    /** Frammenti piu' lunghi non sono mai un loop: sono testo che si ripete per caso. */
    const val MAX_NGRAM_WORDS = 12

    const val MIN_NGRAM_REPEATS = 3
    const val SINGLE_WORD_REPEATS = 6

    data class Guarded(
        val text: String,
        val removedRuns: Int = 0,
        val removedWords: Int = 0,
    )

    fun collapse(raw: String): Guarded {
        val words = raw.split(' ').filter { it.isNotBlank() }
        if (words.size < MIN_NGRAM_REPEATS) return Guarded(raw)

        val out = ArrayList<String>(words.size)
        var removedRuns = 0
        var removedWords = 0
        var index = 0

        while (index < words.size) {
            val match = longestRun(words, index)
            if (match == null) {
                out.add(words[index])
                index++
                continue
            }
            repeat(match.words) { out.add(words[index + it]) }
            removedRuns++
            removedWords += match.words * (match.repeats - 1)
            index += match.words * match.repeats
        }

        return Guarded(out.joinToString(" "), removedRuns, removedWords)
    }

    private data class Run(val words: Int, val repeats: Int)

    /** La ripetizione che toglie piu' parole da [start], o null se da qui non c'e' un loop. */
    private fun longestRun(words: List<String>, start: Int): Run? {
        val available = words.size - start
        val maxWords = minOf(MAX_NGRAM_WORDS, available / MIN_NGRAM_REPEATS)
        var best: Run? = null
        var bestRemoved = 0
        for (size in maxWords downTo 1) {
            val required = if (size == 1) SINGLE_WORD_REPEATS else MIN_NGRAM_REPEATS
            val repeats = countRepeats(words, start, size)
            if (repeats < required) continue
            val removed = size * (repeats - 1)
            // A parita' di parole tolte vince il frammento piu' piccolo: e' quello che
            // descrive il degrado vero ("e e e"), non una frase ripetuta per caso.
            if (removed > bestRemoved || (removed == bestRemoved && best != null && size < best.words)) {
                best = Run(size, repeats)
                bestRemoved = removed
            }
        }
        return best
    }

    private fun countRepeats(words: List<String>, start: Int, size: Int): Int {
        var repeats = 1
        var cursor = start + size
        while (cursor + size <= words.size) {
            var same = true
            for (offset in 0 until size) {
                if (words[cursor + offset] != words[start + offset]) {
                    same = false
                    break
                }
            }
            if (!same) break
            repeats++
            cursor += size
        }
        return repeats
    }
}
