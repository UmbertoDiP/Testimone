package com.genoma.shiftrecorder.engine.transcription

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * I modelli whisper.cpp (MIT) che l'app scarica a runtime. Stanno in `filesDir` come quello
 * di Vosk, mai nell'APK: il piccolo pesa 190 MB, il medio 539 MB.
 *
 * Perche' due: il piccolo (q5_1) e' il default e sul telefono misura RTF 0,72-0,79; il medio
 * (q5_0) sbaglia meno parole ma costa 2,27x la durata, quindi si accende solo su richiesta.
 * SHA-256 misurati il 2026-12-15 sui file ufficiali di ggerganov/whisper.cpp.
 */
object WhisperModelStore {

    const val ROOT_DIR = "models/whisper"

    enum class Variant(
        val id: String,
        val fileName: String,
        val url: String,
        val bytes: Long,
        val sha256: String,
    ) {
        SMALL(
            id = "whisper-small-q5_1",
            fileName = "ggml-small-q5_1.bin",
            url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin",
            bytes = 190_085_487L,
            sha256 = "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb",
        ),
        MEDIUM(
            id = "whisper-medium-q5_0",
            fileName = "ggml-medium-q5_0.bin",
            url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-medium-q5_0.bin",
            bytes = 539_212_467L,
            sha256 = "19fea4b380c3a618ec4723c3eef2eb785ffba0d0538cf43f8f235e7b3b34220f",
        ),
        ;

        companion object {
            fun fromId(id: String?): Variant = entries.firstOrNull { it.id == id } ?: SMALL
        }
    }

    private const val BUFFER_BYTES = 128 * 1024

    fun root(filesDir: File): File = File(filesDir, ROOT_DIR)

    fun modelFile(filesDir: File, variant: Variant): File = File(root(filesDir), variant.fileName)

    fun partialFile(filesDir: File, variant: Variant): File =
        File(root(filesDir), variant.fileName + ".part")

    fun isInstalled(filesDir: File, variant: Variant): Boolean {
        val file = modelFile(filesDir, variant)
        return file.isFile && file.length() == variant.bytes
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verify(file: File, variant: Variant): Boolean {
        if (!file.isFile || file.length() != variant.bytes) return false
        return sha256(file).equals(variant.sha256, ignoreCase = true)
    }

    /**
     * Scarica il modello in un file parziale e lo sposta solo dopo la verifica SHA-256.
     * Un download interrotto non lascia mai un modello "quasi buono": quello e' il caso in cui
     * whisper produce testo inventato senza dichiarare l'errore.
     */
    @Throws(IOException::class)
    fun download(
        filesDir: File,
        variant: Variant,
        onProgress: (Float) -> Unit = {},
    ): File {
        val root = root(filesDir).apply { mkdirs() }
        val partial = partialFile(filesDir, variant)
        if (partial.exists()) partial.delete()

        val connection = (URL(variant.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Testimone/whisper-download")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("download modello: HTTP $code")
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: variant.bytes
            var written = 0L
            connection.inputStream.use { input ->
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        written += read
                        onProgress((written.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f))
                    }
                }
            }
        } finally {
            connection.disconnect()
        }

        if (!verify(partial, variant)) {
            partial.delete()
            throw IOException("SHA-256 del modello whisper non corrispondente")
        }
        val dest = modelFile(filesDir, variant)
        if (dest.exists()) dest.delete()
        if (!partial.renameTo(dest)) {
            partial.delete()
            throw IOException("installazione del modello whisper non riuscita")
        }
        onProgress(1f)
        return dest
    }

    /** Libera lo spazio di un modello che non si vuole piu' tenere. */
    fun remove(filesDir: File, variant: Variant) {
        runCatching { modelFile(filesDir, variant).delete() }
        runCatching { partialFile(filesDir, variant).delete() }
    }

    fun cleanup(filesDir: File) {
        root(filesDir).listFiles()?.forEach { candidate ->
            if (candidate.name.endsWith(".part")) runCatching { candidate.delete() }
        }
    }
}
