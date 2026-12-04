package com.genoma.shiftrecorder.data.vault

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class FascicoloTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `1 fascicolo vuoto produce copertina indice timeline e manifest coerenti`() {
        val outDir = tmp.newFolder("out-empty")
        val spec = FascicoloSpec(
            subject = "Contenzioso turno notturno",
            counterparty = "Mario Rossi",
            fromEpochMs = 1_700_000_000_000L,
            toEpochMs = 1_700_086_400_000L,
            producedAtEpochMs = 1_700_100_000_000L,
        )

        val zipFile = ExportPackager.exportFascicolo(
            spec = spec,
            records = emptyList(),
            messages = emptyList(),
            outputDir = outDir,
            baseName = "fascicolo-vuoto",
        )

        assertTrue(zipFile.exists())
        ZipFile(zipFile).use { zip ->
            val doc = zip.readUtf8("FASCICOLO.txt")
            assertTrue(doc.contains("Contenzioso turno notturno"))
            assertTrue(doc.contains("Mario Rossi"))
            assertTrue(doc.contains("Totale elementi    : 0"))
            assertTrue(doc.contains("NOTA DI VERIFICA INTEGRITA'"))

            val manifest = JSONObject(zip.readUtf8("manifest.json"))
            assertEquals("fascicolo", manifest.getString("format"))
            assertEquals(0, manifest.getJSONArray("elements").length())
            val totals = manifest.getJSONObject("totals")
            assertEquals(0, totals.getInt("elements"))
            assertEquals(0L, totals.getLong("bytes"))
        }
    }

    @Test
    fun `2 contatto con 2 audio 3 messaggi e 1 immagine include tutti gli elementi e allegati`() {
        val mediaDir = tmp.newFolder("media-contact")
        val audio1 = File(mediaDir, "call1.m4a").apply { writeBytes("AUDIO_BYTES_UNO".toByteArray()) }
        val audio2 = File(mediaDir, "call2.m4a").apply { writeBytes("AUDIO_BYTES_DUE_PIU_LUNGHI".toByteArray()) }
        val imgFile = File(mediaDir, "IMG-2026-WA0001.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x11, 0x22, 0x33, 0x44))
        }

        val r1 = recording(
            id = 1L,
            sessionId = "sess-1",
            startedAt = 1_700_001_000_000L,
            durationMs = 12_000L,
            phoneNumber = "+393331112233",
            contactName = "Laura Bianchi",
            file = audio1,
        )
        val r2 = recording(
            id = 2L,
            sessionId = "sess-2",
            startedAt = 1_700_005_000_000L,
            durationMs = 25_000L,
            phoneNumber = "+393331112233",
            contactName = "Laura Bianchi",
            file = audio2,
        )
        val m1 = textMessage(id = 10L, sentAt = 1_700_002_000_000L, sender = "Laura Bianchi", body = "Buongiorno, confermo il turno.")
        val m2 = textMessage(id = 11L, sentAt = 1_700_003_000_000L, sender = "Io", outgoing = true, body = "Perfetto, allego ricevuta.")
        val m3 = MessageEntity(
            id = 12L,
            kind = "WHATSAPP",
            threadKey = "wa:laura bianchi",
            threadTitle = "Laura Bianchi",
            sender = "Io",
            outgoing = true,
            body = "IMG-2026-WA0001.jpg (file attached)",
            media = true,
            mediaName = "IMG-2026-WA0001.jpg",
            mediaKind = "image",
            mediaMime = "image/jpeg",
            mediaPath = imgFile.absolutePath,
            mediaSha256 = ForensicHasher.sha256(imgFile),
            mediaBytes = imgFile.length(),
            system = false,
            sentAtEpochMs = 1_700_004_000_000L,
            importId = 7L,
            fingerprint = ForensicHasher.sha256("fp-img-12".toByteArray()),
            labels = "|prova|",
            createdAtEpochMs = 1_700_004_500_000L,
        )

        val zipFile = ExportPackager.exportFascicolo(
            spec = FascicoloSpec(
                subject = "Produzione documentale",
                counterparty = "Laura Bianchi",
            ),
            records = listOf(r2, r1),
            messages = listOf(m3, m1, m2),
            outputDir = tmp.newFolder("out-contact"),
            baseName = "fascicolo-laura",
        )

        ZipFile(zipFile).use { zip ->
            val doc = zip.readUtf8("FASCICOLO.txt")
            assertTrue(doc.contains("Totale elementi    : 5 (registrazioni: 2, messaggi: 3)"))
            assertTrue(doc.contains("001. [AUDIO]"))
            assertTrue(doc.contains("005. [AUDIO]"))
            assertTrue(doc.contains("IMG-2026-WA0001.jpg"))

            val manifest = JSONObject(zip.readUtf8("manifest.json"))
            assertEquals("fascicolo", manifest.getString("format"))
            val elements = manifest.getJSONArray("elements")
            assertEquals(5, elements.length())
            val totals = manifest.getJSONObject("totals")
            assertEquals(5, totals.getInt("elements"))
            assertEquals(2, totals.getInt("audio"))
            assertEquals(2, totals.getInt("text"))
            assertEquals(1, totals.getInt("image"))
            assertEquals(37_000L, totals.getLong("durationMs"))

            assertNotNull(zip.getEntry("audio/sess-1-s1-call1.m4a"))
            assertNotNull(zip.getEntry("audio/sess-2-s1-call2.m4a"))
            assertNotNull(zip.getEntry("messages/media/7-12-IMG-2026-WA0001.jpg"))
        }
    }

    @Test
    fun `3 gruppo misto include elementi eterogenei di piu interlocutori`() {
        val dir = tmp.newFolder("media-group")
        val callAudio = File(dir, "gruppo-call.m4a").apply { writeBytes("CALL_GRUPPO".toByteArray()) }
        val docPdf = File(dir, "verbale.pdf").apply { writeBytes("%PDF-1.4\nVERBALE".toByteArray()) }

        val rec = recording(
            id = 21L,
            sessionId = "grp-s1",
            startedAt = 1_700_010_000_000L,
            durationMs = 8_000L,
            phoneNumber = "+393339998877",
            contactName = "Capoturno Verdi",
            file = callAudio,
        )
        val msgText = textMessage(
            id = 22L,
            sentAt = 1_700_011_000_000L,
            sender = "Collega Neri",
            body = "Allego il verbale firmato.",
            threadKey = "wa:squadra-b",
            threadTitle = "Squadra B",
        )
        val msgDoc = MessageEntity(
            id = 23L,
            kind = "WHATSAPP",
            threadKey = "wa:squadra-b",
            threadTitle = "Squadra B",
            sender = "Collega Neri",
            outgoing = false,
            body = "verbale.pdf (file attached)",
            media = true,
            mediaName = "verbale.pdf",
            mediaKind = "document",
            mediaMime = "application/pdf",
            mediaPath = docPdf.absolutePath,
            mediaSha256 = ForensicHasher.sha256(docPdf),
            mediaBytes = docPdf.length(),
            system = false,
            sentAtEpochMs = 1_700_012_000_000L,
            importId = 3L,
            fingerprint = ForensicHasher.sha256("fp-doc-23".toByteArray()),
            createdAtEpochMs = 1_700_012_100_000L,
        )

        val zipFile = ExportPackager.exportFascicolo(
            spec = FascicoloSpec(
                subject = "Fascicolo squadra operativa",
                counterparty = "Gruppo Squadra B",
            ),
            records = listOf(rec),
            messages = listOf(msgText, msgDoc),
            outputDir = tmp.newFolder("out-group"),
            baseName = "fascicolo-gruppo",
        )

        ZipFile(zipFile).use { zip ->
            val manifest = JSONObject(zip.readUtf8("manifest.json"))
            val totals = manifest.getJSONObject("totals")
            assertEquals(3, totals.getInt("elements"))
            assertEquals(1, totals.getInt("audio"))
            assertEquals(1, totals.getInt("text"))
            assertEquals(1, totals.getInt("document"))
            assertEquals("Gruppo Squadra B", manifest.getJSONObject("fascicolo").getString("counterparty"))
        }
    }

    @Test
    fun `4 intervallo senza elementi preserva estremi periodo e produce zero elementi`() {
        val from = 1_700_500_000_000L
        val to = 1_700_586_400_000L
        val zipFile = ExportPackager.exportFascicolo(
            spec = FascicoloSpec(
                subject = "Verifica finestra temporale",
                counterparty = "Contatto Inattivo",
                fromEpochMs = from,
                toEpochMs = to,
            ),
            records = emptyList(),
            messages = emptyList(),
            outputDir = tmp.newFolder("out-range-empty"),
            baseName = "fascicolo-finestra-vuota",
        )

        ZipFile(zipFile).use { zip ->
            val doc = zip.readUtf8("FASCICOLO.txt")
            assertTrue(doc.contains("(nessun elemento nel periodo selezionato)"))
            assertTrue(doc.contains("(nessun evento)"))

            val manifest = JSONObject(zip.readUtf8("manifest.json"))
            val fObj = manifest.getJSONObject("fascicolo")
            assertEquals(from, fObj.getLong("from_epoch_ms"))
            assertEquals(to, fObj.getLong("to_epoch_ms"))
            assertEquals(0, manifest.getJSONArray("elements").length())
        }
    }

    @Test
    fun `5 hash coerenti con i byte originali estratti dallo zip senza alterazioni`() {
        val dir = tmp.newFolder("media-hash")
        val rawAudioBytes = ByteArray(4096) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
        val rawImgBytes = ByteArray(2048) { idx -> ((idx * 17 + 3) and 0xFF).toByte() }
        val audioFile = File(dir, "raw.m4a").apply { writeBytes(rawAudioBytes) }
        val imgFile = File(dir, "raw.png").apply { writeBytes(rawImgBytes) }

        val rec = recording(
            id = 30L,
            sessionId = "hash-s1",
            startedAt = 1_700_020_000_000L,
            durationMs = 5_000L,
            phoneNumber = "+393330000000",
            contactName = "Test Hash",
            file = audioFile,
        )
        val msg = MessageEntity(
            id = 31L,
            kind = "WHATSAPP",
            threadKey = "wa:test hash",
            threadTitle = "Test Hash",
            sender = "Test Hash",
            outgoing = false,
            body = "raw.png",
            media = true,
            mediaName = "raw.png",
            mediaKind = "image",
            mediaMime = "image/png",
            mediaPath = imgFile.absolutePath,
            mediaSha256 = ForensicHasher.sha256(imgFile),
            mediaBytes = imgFile.length(),
            system = false,
            sentAtEpochMs = 1_700_021_000_000L,
            importId = 9L,
            fingerprint = ForensicHasher.sha256("fp-hash-31".toByteArray()),
            createdAtEpochMs = 1_700_021_100_000L,
        )

        val zipFile = ExportPackager.exportFascicolo(
            spec = FascicoloSpec(subject = "Verifica hash", counterparty = "Test Hash"),
            records = listOf(rec),
            messages = listOf(msg),
            outputDir = tmp.newFolder("out-hash"),
            baseName = "fascicolo-hash",
        )

        ZipFile(zipFile).use { zip ->
            val manifestBytes = zip.getInputStream(zip.getEntry("manifest.json")).readBytes()
            val manifestShaLine = zip.readUtf8("manifest.json.sha256").trim()
            assertEquals("${ForensicHasher.sha256(manifestBytes)}  manifest.json", manifestShaLine)

            val manifest = JSONObject(String(manifestBytes, Charsets.UTF_8))
            val elements = manifest.getJSONArray("elements")
            assertEquals(2, elements.length())

            val elAudio = elements.getJSONObject(0)
            val extractedAudio = zip.getInputStream(zip.getEntry(elAudio.getString("path"))).readBytes()
            assertArrayEquals(rawAudioBytes, extractedAudio)
            assertEquals(ForensicHasher.sha256(rawAudioBytes), elAudio.getString("sha256"))
            assertEquals(ForensicHasher.sha256(extractedAudio), elAudio.getString("sha256"))
            assertEquals(rawAudioBytes.size.toLong(), elAudio.getLong("bytes"))

            val elImg = elements.getJSONObject(1)
            val extractedImg = zip.getInputStream(zip.getEntry(elImg.getString("path"))).readBytes()
            assertArrayEquals(rawImgBytes, extractedImg)
            assertEquals(ForensicHasher.sha256(rawImgBytes), elImg.getString("sha256"))
            assertEquals(ForensicHasher.sha256(extractedImg), elImg.getString("sha256"))
            assertEquals(rawImgBytes.size.toLong(), elImg.getLong("bytes"))
        }
    }

    @Test
    fun `6 ordine timeline stabile a parita di timestamp e indipendente dall ordine di input`() {
        val dir = tmp.newFolder("media-order")
        val fA = File(dir, "a.m4a").apply { writeBytes("AAA".toByteArray()) }
        val fB = File(dir, "b.m4a").apply { writeBytes("BBB".toByteArray()) }

        val sameTs = 1_700_030_000_000L
        val rA = recording(
            id = 40L,
            sessionId = "sess-a",
            startedAt = sameTs,
            durationMs = 1_000L,
            phoneNumber = "+393331234567",
            contactName = "Ordine Test",
            file = fA,
        )
        val rB = recording(
            id = 41L,
            sessionId = "sess-b",
            startedAt = sameTs,
            durationMs = 2_000L,
            phoneNumber = "+393331234567",
            contactName = "Ordine Test",
            file = fB,
        )
        val m1 = textMessage(id = 42L, sentAt = sameTs, sender = "Ordine Test", body = "Messaggio stesso istante")
        val m0 = textMessage(id = 43L, sentAt = sameTs - 1_000L, sender = "Ordine Test", body = "Messaggio precedente")

        val zip1 = ExportPackager.exportFascicolo(
            spec = FascicoloSpec(subject = "Stabilita ordine", counterparty = "Ordine Test", producedAtEpochMs = sameTs),
            records = listOf(rB, rA),
            messages = listOf(m1, m0),
            outputDir = tmp.newFolder("out-order-1"),
            baseName = "ordine-1",
        )
        val zip2 = ExportPackager.exportFascicolo(
            spec = FascicoloSpec(subject = "Stabilita ordine", counterparty = "Ordine Test", producedAtEpochMs = sameTs),
            records = listOf(rA, rB),
            messages = listOf(m0, m1),
            outputDir = tmp.newFolder("out-order-2"),
            baseName = "ordine-2",
        )

        val doc1 = ZipFile(zip1).use { it.readUtf8("FASCICOLO.txt") }
        val doc2 = ZipFile(zip2).use { it.readUtf8("FASCICOLO.txt") }
        assertEquals(doc1, doc2)

        ZipFile(zip1).use { zip ->
            val elements = JSONObject(zip.readUtf8("manifest.json")).getJSONArray("elements")
            assertEquals(4, elements.length())
            assertEquals("text", elements.getJSONObject(0).getString("kind"))
            assertEquals("audio/sess-a-s1-a.m4a", elements.getJSONObject(1).getString("path"))
            assertEquals("audio/sess-b-s1-b.m4a", elements.getJSONObject(2).getString("path"))
            assertEquals("text", elements.getJSONObject(3).getString("kind"))
        }
    }

    private fun ZipFile.readUtf8(entryName: String): String =
        getInputStream(getEntry(entryName)).bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun recording(
        id: Long,
        sessionId: String,
        startedAt: Long,
        durationMs: Long,
        phoneNumber: String?,
        contactName: String?,
        file: File,
    ): RecordingEntity = RecordingEntity(
        id = id,
        sessionId = sessionId,
        shiftId = "shift-1",
        startedAtEpochMs = startedAt,
        endedAtEpochMs = startedAt + durationMs,
        durationMs = durationMs,
        phoneNumber = phoneNumber,
        contactName = contactName,
        contactSource = "CONTACTS",
        engine = "STANDALONE",
        source = "CALL",
        filePath = file.absolutePath,
        fileSizeBytes = file.length(),
        sha256 = ForensicHasher.sha256(file),
        segmentIndex = 0,
        interrupted = false,
        notes = null,
        createdAtEpochMs = startedAt + 500L,
        labels = "|turno|",
    )

    private fun textMessage(
        id: Long,
        sentAt: Long,
        sender: String,
        body: String,
        outgoing: Boolean = false,
        threadKey: String = "wa:ordine test",
        threadTitle: String = "Ordine Test",
    ): MessageEntity = MessageEntity(
        id = id,
        kind = "WHATSAPP",
        threadKey = threadKey,
        threadTitle = threadTitle,
        sender = sender,
        outgoing = outgoing,
        body = body,
        media = false,
        system = false,
        sentAtEpochMs = sentAt,
        importId = 1L,
        fingerprint = ForensicHasher.sha256("fp-$id-$sentAt-$body".toByteArray()),
        createdAtEpochMs = sentAt + 200L,
    )
}

