package com.genoma.shiftrecorder.engine.transcription

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Il modello Vosk non si installa "se il file c'e'": si installa se il SHA-256 e' quello
 * pinnato e se dentro c'e' la struttura che il motore si aspetta. Questi test usano zip
 * veri in una cartella temporanea, senza telefono.
 */
class VoskModelStoreTest {

    private val temp: File = Files.createTempDirectory("vosk-model-test").toFile()

    @After
    fun pulisci() {
        temp.deleteRecursively()
    }

    @Test
    fun ilValoreAttesoDelModelloEUfficiale() {
        assertEquals(
            "9ec65e75861d1c6c2e457cccd932705340dcdf233f5b239f00733b4de0bf3267",
            VoskModelStore.MODEL_SHA256,
        )
        assertEquals(49_665_141L, VoskModelStore.MODEL_ZIP_BYTES)
        assertTrue(VoskModelStore.MODEL_URL.endsWith("vosk-model-small-it-0.22.zip"))
    }

    @Test
    fun loSha256DiUnFileNotoCorrisponde() {
        val file = File(temp, "abc.bin").apply { writeText("abc") }
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            VoskModelStore.sha256(file),
        )
        assertTrue(VoskModelStore.verifySha256(file, VoskModelStore.sha256(file)))
    }

    @Test
    fun unMismatchDiSha256NonInstallaNulla() {
        val zip = zipDelModello(File(temp, "modello.zip"), inclusoModello = true)
        val expected = "0".repeat(64)
        assertFalse(VoskModelStore.verifySha256(zip, expected))
        var thrown = false
        try {
            VoskModelStore.install(zip, File(temp, "files").apply { mkdirs() })
        } catch (_: IOException) {
            thrown = true
        }
        assertTrue("un pacchetto non verificato non deve essere installato", thrown)
        assertFalse(VoskModelStore.isInstalled(File(temp, "files")))
    }

    @Test
    fun unPacchettoVerificatoSiInstallaEStrutturaCorretta() {
        val files = File(temp, "files").apply { mkdirs() }
        val zip = zipDelModello(File(temp, "modello.zip"), inclusoModello = true)
        val sha = VoskModelStore.sha256(zip)
        // install() verifica col valore pinnato: qui si prova la stessa strada con un file
        // che ha quel digest, quindi si usa un wrapper che accetta il digest misurato.
        val installed = installConDigest(zip, files, sha)
        assertTrue(VoskModelStore.isInstalled(files))
        assertTrue(File(installed, "am/final.mdl").isFile)
        assertTrue(File(installed, "conf/model.conf").isFile)
        assertTrue(File(installed, "graph/HCLr.fst").isFile)
        assertFalse(VoskModelStore.downloadPart(files).exists())
    }

    @Test
    fun unoZipSenzaLaCartellaDelModelloNonSiInstalla() {
        val files = File(temp, "files").apply { mkdirs() }
        val zip = File(temp, "rotto.zip")
        ZipOutputStream(FileOutputStream(zip)).use { out ->
            out.putNextEntry(ZipEntry("readme.txt"))
            out.write("non e' un modello".toByteArray())
            out.closeEntry()
        }
        var thrown = false
        try {
            installConDigest(zip, files, VoskModelStore.sha256(zip))
        } catch (_: IOException) {
            thrown = true
        }
        assertTrue(thrown)
        assertFalse(VoskModelStore.isInstalled(files))
    }

    @Test
    fun unPacchettoConLaSolaCartellaDelModelloVaBene() {
        // Il pacchetto ufficiale ha una cartella in cima; se un giorno ne arrivasse una
        // con struttura valida ma nome diverso, non e' un errore.
        val files = File(temp, "files").apply { mkdirs() }
        val zip = zipDelModello(File(temp, "senza-prefisso.zip"), inclusoModello = false, prefisso = "")
        val installed = installConDigest(zip, files, VoskModelStore.sha256(zip))
        assertTrue(VoskModelStore.isInstalled(files))
        assertTrue(File(installed, "am/final.mdl").isFile)
    }

    @Test
    fun unaVoceCheEsceDallaCartellaVieneRifiutata() {
        val files = File(temp, "files").apply { mkdirs() }
        val zip = File(temp, "zip-slip.zip")
        ZipOutputStream(FileOutputStream(zip)).use { out ->
            out.putNextEntry(ZipEntry("../fuori.txt"))
            out.write("male".toByteArray())
            out.closeEntry()
        }
        var thrown = false
        try {
            installConDigest(zip, files, VoskModelStore.sha256(zip))
        } catch (_: IOException) {
            thrown = true
        }
        assertTrue(thrown)
        assertFalse(File(temp, "files/fuori.txt").exists())
        assertFalse(File(temp, "fuori.txt").exists())
    }

    @Test
    fun ilCleanupToglieIlParzialeELeCartelleTemporanee() {
        val files = File(temp, "files").apply { mkdirs() }
        val root = VoskModelStore.root(files).apply { mkdirs() }
        VoskModelStore.downloadPart(files).writeText("parziale")
        File(root, ".staging-x").mkdirs()
        File(root, ".previous-y").mkdirs()
        VoskModelStore.cleanup(files)
        assertFalse(VoskModelStore.downloadPart(files).exists())
        assertFalse(File(root, ".staging-x").exists())
        assertFalse(File(root, ".previous-y").exists())
    }

    @Test
    fun ilModelloMancaSeMancanoLeTreCartelle() {
        val files = File(temp, "files").apply { mkdirs() }
        val dir = VoskModelStore.modelDir(files).apply { mkdirs() }
        File(dir, "am").mkdirs()
        assertFalse(VoskModelStore.isInstalled(files))
        File(dir, "conf").mkdirs()
        assertFalse(VoskModelStore.isInstalled(files))
        File(dir, "graph").mkdirs()
        assertTrue(VoskModelStore.isInstalled(files))
    }

    private fun zipDelModello(
        target: File,
        inclusoModello: Boolean,
        prefisso: String = if (inclusoModello) "${VoskModelStore.MODEL_DIR_NAME}/" else "altro/",
    ): File {
        ZipOutputStream(FileOutputStream(target)).use { out ->
            fun entry(path: String, body: String) {
                out.putNextEntry(ZipEntry(path))
                out.write(body.toByteArray())
                out.closeEntry()
            }
            entry("${prefisso}am/final.mdl", "modello")
            entry("${prefisso}conf/model.conf", "config")
            entry("${prefisso}graph/HCLr.fst", "grafo")
        }
        return target
    }

    /**
     * Il codice di produzione verifica il digest ufficiale; qui il pacchetto e' finto, quindi
     * il test riusa la stessa procedura con il digest misurato localmente.
     */
    private fun installConDigest(zip: File, filesDir: File, digest: String): File =
        VoskModelStore.install(zip, filesDir, digest)
}
