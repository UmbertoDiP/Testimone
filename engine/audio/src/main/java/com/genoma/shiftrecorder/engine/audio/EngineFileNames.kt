package com.genoma.shiftrecorder.engine.audio

import java.io.File

/**
 * Nomi dei segmenti audio. Una sessione puo' essere composta da piu' segmenti quando
 * il motore Enhanced cade e si passa allo Standalone: la chiamata non si interrompe,
 * il file continua in un segmento successivo.
 */
object EngineFileNames {

    fun withExtension(base: File, extension: String): File {
        val name = base.name
        val dot = name.lastIndexOf('.')
        val bare = if (dot <= 0) name else name.substring(0, dot)
        return File(base.parentFile, "$bare.${extension.removePrefix(".")}")
    }

    fun segment(base: File, index: Int): File {
        if (index <= 0) return base
        val name = base.name
        val dot = name.lastIndexOf('.')
        val numbered = if (dot <= 0) {
            "$name-s${index + 1}"
        } else {
            "${name.substring(0, dot)}-s${index + 1}${name.substring(dot)}"
        }
        return File(base.parentFile, numbered)
    }

    fun sanitize(raw: String, maxLength: Int = 60): String {
        val cleaned = raw.trim()
            .replace(Regex("[^A-Za-z0-9._-]+"), "-")
            .trim('-', '.', '_')
        val truncated = if (cleaned.length > maxLength) cleaned.take(maxLength) else cleaned
        return truncated.ifBlank { "rec" }
    }
}
