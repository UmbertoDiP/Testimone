package com.genoma.shiftrecorder.data.vault

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Estrazione dell'esportazione WhatsApp: il testo esce, i media citati finiscono nel vault
 * (chiave normalizzata, bytes e sha256 del file scritto), quelli assenti non inventano nulla.
 * Fixture in directory temporanee, cancellate a fine test.
 */
class WhatsAppArchiveTest {

    private val chatUtf8 =
        "12/03/24, 14:05 - Mario: ciao\r\n" +
            "12/03/24, 14:06 - Mario: <Allegato: IMG-20240312-WA0001.jpg>\r\n"

    private val mediaPayload = ByteArray(2048) { (it % 251).toByte() }

    @Test
    fun `zip con chat utf8 e media copia il file nel vault con bytes e sha veri`() {
        val root = Files.createTempDirectory("wa-archive-utf8").toFile()
        try {
            val zip = File(root, "WhatsApp Chat with Mario.zip")
            writeZip(
                zip,
                Entry("media/", null),
                Entry("WhatsApp Chat with Mario/WhatsApp Chat with Mario.txt", chatUtf8.toByteArray(Charsets.UTF_8)),
                Entry("WhatsApp Chat with Mario/media/IMG-20240312-WA0001.jpg", mediaPayload),
            )
            val mediaDir = File(root, "vault-media")

            val extracted = WhatsAppArchive.extract(zip, mediaDir)

            assertEquals(chatUtf8, extracted.text)
            assertEquals(chatUtf8.toByteArray(Charsets.UTF_8).size.toLong(), extracted.sourceBytes)
            assertEquals(1, extracted.media.size)
            assertFalse("la entry di directory non deve produrre un media", extracted.media.containsKey("media"))

            val key = "img-20240312-wa0001.jpg"
            val media = extracted.media[key]
            assertNotNull("chiave normalizzata senza path e minuscola", media)
            assertTrue(media!!.file.exists())
            assertTrue(media.file.name.endsWith("IMG-20240312-WA0001.jpg"))
            assertArrayEquals(mediaPayload, media.file.readBytes())
            assertEquals(media.file.length(), media.bytes)
            assertEquals(mediaPayload.size.toLong(), media.bytes)
            assertEquals(ForensicHasher.sha256(mediaPayload), media.sha256)
            assertEquals(ForensicHasher.sha256(media.file), media.sha256)
            assertEquals(1, mediaDir.listFiles()?.size)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `zip con solo chat e media assente lascia il riferimento nel testo`() {
        val root = Files.createTempDirectory("wa-archive-missing").toFile()
        try {
            val chat = "12/03/24, 14:05 - Mario: <Allegato: IMG-MANCANTE.jpg>\r\n"
            val zip = File(root, "WhatsApp Chat with Mario.zip")
            writeZip(
                zip,
                Entry("WhatsApp Chat with Mario.txt", chat.toByteArray(Charsets.UTF_8)),
            )
            val mediaDir = File(root, "vault-media")

            val extracted = WhatsAppArchive.extract(zip, mediaDir)

            assertEquals(chat, extracted.text)
            assertTrue("nessun media estratto", extracted.media.isEmpty())
            assertTrue(mediaDir.listFiles().isNullOrEmpty())

            assertEquals("IMG-MANCANTE.jpg", WhatsAppExportParser.mediaName(extracted.text))
            val parsed = WhatsAppExportParser.parse(extracted.text, "Mario")
            assertEquals(1, parsed.messages.size)
            assertTrue(parsed.messages[0].media)
            assertEquals("IMG-MANCANTE.jpg", WhatsAppExportParser.mediaName(parsed.messages[0].body))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `txt semplice estratto senza media e sourceBytes pari alla lunghezza`() {
        val root = Files.createTempDirectory("wa-archive-txt").toFile()
        try {
            val content = "12/03/24, 14:05 - Mario: verbale\r\n"
            val file = File(root, "WhatsApp Chat with Mario.txt")
            file.writeBytes(content.toByteArray(Charsets.UTF_8))
            val mediaDir = File(root, "vault-media")

            val extracted = WhatsAppArchive.extract(file, mediaDir)

            assertEquals(content, extracted.text)
            assertTrue(extracted.media.isEmpty())
            assertEquals(file.length(), extracted.sourceBytes)
            assertEquals(content.toByteArray(Charsets.UTF_8).size.toLong(), extracted.sourceBytes)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `zip con chat utf16le con bom decodifica lo stesso contenuto dell utf8`() {
        val root = Files.createTempDirectory("wa-archive-utf16").toFile()
        try {
            val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
            val encoded = bom + chatUtf8.toByteArray(Charsets.UTF_16LE)
            val zip = File(root, "WhatsApp Chat with Mario.zip")
            writeZip(
                zip,
                Entry("WhatsApp Chat with Mario.txt", encoded),
            )
            val mediaDir = File(root, "vault-media")

            val extracted = WhatsAppArchive.extract(zip, mediaDir)

            assertEquals(chatUtf8, extracted.text)
            assertTrue(extracted.media.isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }

    private class Entry(val name: String, val bytes: ByteArray?)

    private fun writeZip(target: File, vararg entries: Entry) {
        target.parentFile?.mkdirs()
        ZipOutputStream(target.outputStream()).use { zip ->
            for (entry in entries) {
                zip.putNextEntry(ZipEntry(entry.name))
                val bytes = entry.bytes
                if (bytes != null) zip.write(bytes)
                zip.closeEntry()
            }
        }
    }
}
