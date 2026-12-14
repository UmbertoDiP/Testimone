package com.genoma.shiftrecorder.engine.transcription

import com.genoma.shiftrecorder.data.vault.TranscriptReason
import java.text.Normalizer

/**
 * Soglia di pubblicazione di una trascrizione, la stessa misurata nel rapporto ASR
 * (`10-misc-experiments/asr-poc/gate.py`, 2026-12-14): durata minima, segnale presente,
 * testo abbastanza lungo, confidenza sufficiente. Fail-closed: nel dubbio si scarta,
 * perche' un verbale sbagliato costa piu' di un verbale mancante.
 */
object TranscriptQuality {

    const val MIN_AUDIO_MS = 3_000L

    /** Picco massimo per considerare il file muto: -72 dBFS su PCM 16 bit. */
    const val SILENT_PEAK = 8

    const val MIN_WORDS = 3
    const val MIN_CHARS = 12
    const val MIN_MEAN_CONFIDENCE = 0.55

    data class Verdict(
        val accepted: Boolean,
        val reason: String,
        val words: Int,
        val characters: Int,
    ) {
        val rejected: Boolean get() = !accepted
    }

    /**
     * [peak] null = non misurato: la soglia sul segnale non si applica e la decisione resta
     * sulle altre regole. [meanConfidence] null o negativa = il motore non la espone.
     */
    fun evaluate(
        text: String,
        durationMs: Long,
        peak: Int?,
        meanConfidence: Double? = null,
    ): Verdict {
        val clean = normalize(text)
        val words = if (clean.isEmpty()) emptyList() else clean.split(' ')
        if (durationMs < MIN_AUDIO_MS) {
            return Verdict(accepted = false, reason = TranscriptReason.TOO_SHORT_AUDIO, words = words.size, characters = clean.length)
        }
        if (peak != null && peak <= SILENT_PEAK) {
            return Verdict(accepted = false, reason = TranscriptReason.SILENT, words = words.size, characters = clean.length)
        }
        if (clean.length < MIN_CHARS || words.size < MIN_WORDS) {
            return Verdict(accepted = false, reason = TranscriptReason.TEXT_TOO_THIN, words = words.size, characters = clean.length)
        }
        val confidence = meanConfidence?.takeIf { it >= 0.0 }
        if (confidence != null && confidence < MIN_MEAN_CONFIDENCE) {
            return Verdict(accepted = false, reason = TranscriptReason.LOW_CONFIDENCE, words = words.size, characters = clean.length)
        }
        return Verdict(accepted = true, reason = TranscriptReason.OK, words = words.size, characters = clean.length)
    }

    /**
     * Stessa normalizzazione della misura: minuscole, accenti tolti, tutto cio' che non e'
     * lettera o cifra diventa spazio. Cosi' "Pronto, buonasera!" non e' piu' lungo di
     * "pronto buonasera" solo per la punteggiatura.
     */
    fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        val builder = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            when {
                Character.getType(ch) == Character.NON_SPACING_MARK.toInt() -> Unit
                ch.isLetterOrDigit() -> builder.append(ch)
                else -> builder.append(' ')
            }
        }
        return builder.toString().trim().split(Regex("\\s+")).joinToString(" ")
    }
}
