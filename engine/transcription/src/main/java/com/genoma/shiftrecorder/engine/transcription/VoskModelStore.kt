package com.genoma.shiftrecorder.engine.transcription

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Il modello italiano di Vosk: dove vive, come si verifica e come si installa senza lasciare
 * installazioni a meta'. Sta in `filesDir` (mai in cache: Android puo' svuotarla) e arriva da
 * un unico URL con SHA-256 pinnato. La verifica non si salta: un modello corrotto produce
 * testo plausibile e sbagliato, che in un verbale e' peggio di un errore.
 */
object VoskModelStore {

    const val ROOT_DIR = "models/vosk-it"
    const val MODEL_DIR_NAME = "vosk-model-small-it-0.22"
    const val MODEL_VERSION = MODEL_DIR_NAME
    const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-it-0.22.zip"

    /** HEAD verificato il 2026-12-14: 200, application/zip, 49.665.141 byte. */
    const val MODEL_ZIP_BYTES = 49_665_141L

    /** SHA-256 del pacchetto ufficiale, misurato il 2026-12-14. */
    const val MODEL_SHA256 = "9ec65e75861d1c6c2e457cccd932705340dcdf233f5b239f00733b4de0bf3267"

    private const val DOWNLOAD_FILE = "model.zip.part"
    private const val BUFFER_BYTES = 64 * 1024

    fun root(filesDir: File): File = File(filesDir, ROOT_DIR)

    fun modelDir(filesDir: File): File = File(root(filesDir), MODEL_DIR_NAME)

    fun downloadPart(filesDir: File): File = File(root(filesDir), DOWNLOAD_FILE)

    /** Vero solo se il modello c'e' e ha la struttura che Vosk si aspetta di trovare. */
    fun isInstalled(filesDir: File): Boolean = hasModelLayout(modelDir(filesDir))

    fun hasModelLayout(dir: File): Boolean {
        if (!dir.isDirectory) return false
        return listOf("am", "conf", "graph").all { name -> File(dir, name).isDirectory }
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

    fun verifySha256(file: File, expected: String = MODEL_SHA256): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        return sha256(file).equals(expected.trim(), ignoreCase = true)
    }

    /**
     * Verifica e installa il pacchetto. L'ordine e' quello che rende l'operazione sicura:
     * si scompatta in una cartella di staging, si controlla la struttura, poi si sostituisce
     * il modello precedente con una rinomina. Se qualcosa va storto il vecchio modello resta.
     */
    @Throws(IOException::class)
    fun install(zipFile: File, filesDir: File, expectedSha256: String = MODEL_SHA256): File {
        if (!verifySha256(zipFile, expectedSha256)) throw IOException("SHA-256 del modello Vosk non corrispondente")
        val root = root(filesDir).apply { mkdirs() }
        val staging = File(root, ".staging-${UUID.randomUUID()}")
        try {
            unzipInto(zipFile, staging)
            val source = pickModelRoot(staging)
                ?: throw IOException("il pacchetto non contiene la cartella del modello")
            val dest = modelDir(filesDir)
            val previous = File(root, ".previous-${UUID.randomUUID()}")
            if (dest.exists() && !dest.renameTo(previous)) {
                throw IOException("impossibile spostare il modello precedente")
            }
            val moved = try {
                Files.move(
                    source.toPath(),
                    dest.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
                true
            } catch (t: Throwable) {
                false
            }
            if (!moved) {
                if (previous.exists()) previous.renameTo(dest)
                throw IOException("installazione del modello non riuscita")
            }
            runCatching { previous.deleteRecursively() }
            if (!hasModelLayout(dest)) throw IOException("modello installato ma incompleto")
            return dest
        } finally {
            runCatching { staging.deleteRecursively() }
            runCatching { downloadPart(filesDir).delete() }
        }
    }

    /** Cancella il parziale e le cartelle temporanee di un download interrotto. */
    fun cleanup(filesDir: File) {
        val root = root(filesDir)
        runCatching { downloadPart(filesDir).delete() }
        root.listFiles()?.forEach { candidate ->
            val name = candidate.name
            if (candidate.isDirectory && (name.startsWith(".staging-") || name.startsWith(".previous-"))) {
                runCatching { candidate.deleteRecursively() }
            }
        }
    }

    private fun pickModelRoot(staging: File): File? {
        if (hasModelLayout(staging)) return staging
        val children = staging.listFiles()?.filter { it.isDirectory }.orEmpty()
        return children.firstOrNull { hasModelLayout(it) }
            ?: children.firstOrNull { it.name == MODEL_DIR_NAME }
    }

    private fun unzipInto(zipFile: File, target: File) {
        target.mkdirs()
        val canonicalTarget = target.canonicalPath + File.separator
        ZipInputStream(FileInputStream(zipFile).buffered(BUFFER_BYTES)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.replace('\\', '/')
                // Zip-slip: un pacchetto manomesso non deve poter scrivere fuori dalla staging.
                if (name.startsWith("/") || name.contains("..") || name.contains(":")) {
                    throw IOException("voce di archivio non sicura: $name")
                }
                val out = File(target, name)
                if (!out.canonicalPath.startsWith(canonicalTarget)) {
                    throw IOException("voce di archivio fuori dalla cartella: $name")
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { output -> copyStream(zip, output) }
                }
                zip.closeEntry()
            }
        }
    }

    private fun copyStream(input: InputStream, output: FileOutputStream) {
        val buffer = ByteArray(BUFFER_BYTES)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) output.write(buffer, 0, read)
        }
    }
}
