package com.genoma.shiftrecorder.data.vault

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ChainOfCustodyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `1_empty_chain_is_valid_with_seed_as_root`() {
        val seed = ChainOfCustody.seedFor("Oggetto Test", "Controparte A", 1_700_000_000_000L)
        val doc = ChainOfCustody.build(seed = seed, inputs = emptyList())

        assertTrue(doc.entries.isEmpty())
        assertEquals(seed, doc.chainRoot)

        val report = ChainOfCustody.verify(
            entries = doc.entries,
            seed = doc.seed,
            expectedRoot = doc.chainRoot,
        )
        assertTrue(report.ok)
        assertEquals(0, report.checkedCount)
        assertEquals(seed, report.chainRoot)
        assertNull(report.firstBrokenIndex)
        assertNull(report.expectedHash)
        assertNull(report.actualHash)
    }

    @Test
    fun `2_single_append_produces_verifiable_link`() {
        val seed = ChainOfCustody.seedFor("Oggetto Singolo", "Mario Rossi", 1_700_000_100_000L)
        val input = ChainOfCustody.EntryInput(
            index = 1,
            path = "audio/call-1.m4a",
            sha256 = ForensicHasher.sha256("audio-bytes-1".toByteArray()),
            bytes = 13L,
            mime = "audio/mp4",
            origin = "CALL/TELECOM",
            addedAtEpochMs = 1_700_000_050_000L,
        )
        val expectedHash = ChainOfCustody.append(seed, input)
        val doc = ChainOfCustody.build(seed = seed, inputs = listOf(input))

        assertEquals(1, doc.entries.size)
        assertEquals(seed, doc.entries[0].prevHash)
        assertEquals(expectedHash, doc.entries[0].hash)
        assertEquals(expectedHash, doc.chainRoot)

        val report = ChainOfCustody.verify(
            entries = doc.entries,
            seed = doc.seed,
            expectedRoot = doc.chainRoot,
        )
        assertTrue(report.ok)
        assertEquals(1, report.checkedCount)
        assertEquals(expectedHash, report.chainRoot)
        assertNull(report.firstBrokenIndex)
    }

    @Test
    fun `3_multiple_appends_link_each_entry_to_previous_hash`() {
        val seed = ChainOfCustody.seedFor("Oggetto Multiplo", "Gruppo Beta", 1_700_000_200_000L)
        val inputs = listOf(
            ChainOfCustody.EntryInput(
                index = 1,
                path = "audio/s1.m4a",
                sha256 = ForensicHasher.sha256("e1".toByteArray()),
                bytes = 100L,
                mime = "audio/mp4",
                origin = "CALL/MIC",
                addedAtEpochMs = 1_700_000_010_000L,
            ),
            ChainOfCustody.EntryInput(
                index = 2,
                path = null,
                sha256 = ForensicHasher.sha256("messaggio testo".toByteArray()),
                bytes = 15L,
                mime = "text/plain; charset=utf-8",
                origin = "WHATSAPP:wa:beta",
                addedAtEpochMs = 1_700_000_020_000L,
            ),
            ChainOfCustody.EntryInput(
                index = 3,
                path = "messages/media/1-1-foto.jpg",
                sha256 = ForensicHasher.sha256("jpeg-payload".toByteArray()),
                bytes = 12L,
                mime = "image/jpeg",
                origin = "WHATSAPP:wa:beta",
                addedAtEpochMs = 1_700_000_030_000L,
            ),
        )

        val doc = ChainOfCustody.build(seed = seed, inputs = inputs)
        assertEquals(3, doc.entries.size)
        assertEquals(seed, doc.entries[0].prevHash)
        assertEquals(doc.entries[0].hash, doc.entries[1].prevHash)
        assertEquals(doc.entries[1].hash, doc.entries[2].prevHash)
        assertEquals(doc.entries[2].hash, doc.chainRoot)

        val report = ChainOfCustody.verify(
            entries = doc.entries,
            seed = doc.seed,
            expectedRoot = doc.chainRoot,
        )
        assertTrue(report.ok)
        assertEquals(3, report.checkedCount)
        assertEquals(doc.entries[2].hash, report.chainRoot)
    }

    @Test
    fun `4_tamper_on_sha256_breaks_chain_at_exact_index`() {
        val seed = ChainOfCustody.seedFor("Tamper Test", "Controparte", 1_700_000_300_000L)
        val inputs = (1..4).map { idx ->
            ChainOfCustody.EntryInput(
                index = idx,
                path = "items/00$idx-doc.pdf",
                sha256 = ForensicHasher.sha256("doc-$idx".toByteArray()),
                bytes = 50L + idx,
                mime = "application/pdf",
                origin = "MANUAL:file-$idx",
                addedAtEpochMs = 1_700_000_000_000L + idx * 1000L,
            )
        }
        val doc = ChainOfCustody.build(seed = seed, inputs = inputs)

        val tamperedIndex = 2
        val tamperedEntries = doc.entries.mapIndexed { idx, entry ->
            if (idx == tamperedIndex) {
                entry.copy(sha256 = "f".repeat(64))
            } else {
                entry
            }
        }

        val report = ChainOfCustody.verify(
            entries = tamperedEntries,
            seed = doc.seed,
            expectedRoot = doc.chainRoot,
        )
        assertFalse(report.ok)
        assertEquals(tamperedIndex, report.firstBrokenIndex)
        assertEquals(doc.entries[tamperedIndex].hash, report.actualHash)
        assertNotNull(report.expectedHash)
        assertFalse(report.expectedHash == report.actualHash)
    }

    @Test
    fun `5_removing_an_entry_breaks_the_chain`() {
        val seed = ChainOfCustody.seedFor("Removal Test", "Controparte", 1_700_000_400_000L)
        val inputs = (1..3).map { idx ->
            ChainOfCustody.EntryInput(
                index = idx,
                path = "items/00$idx-note.txt",
                sha256 = ForensicHasher.sha256("note-$idx".toByteArray()),
                bytes = 20L + idx,
                mime = "text/plain",
                origin = "NOTE:n-$idx",
                addedAtEpochMs = 1_700_000_000_000L + idx * 1000L,
            )
        }
        val doc = ChainOfCustody.build(seed = seed, inputs = inputs)

        val withoutMiddle = listOf(doc.entries[0], doc.entries[2])
        val report = ChainOfCustody.verify(
            entries = withoutMiddle,
            seed = doc.seed,
            expectedRoot = doc.chainRoot,
        )

        assertFalse(report.ok)
        assertEquals(1, report.firstBrokenIndex)
    }

    @Test
    fun `6_reordering_entries_breaks_the_chain`() {
        val seed = ChainOfCustody.seedFor("Reorder Test", "Controparte", 1_700_000_500_000L)
        val inputs = (1..3).map { idx ->
            ChainOfCustody.EntryInput(
                index = idx,
                path = "items/00$idx-img.png",
                sha256 = ForensicHasher.sha256("img-$idx".toByteArray()),
                bytes = 30L + idx,
                mime = "image/png",
                origin = "IMPORT:i-$idx",
                addedAtEpochMs = 1_700_000_000_000L + idx * 1000L,
            )
        }
        val doc = ChainOfCustody.build(seed = seed, inputs = inputs)

        val reordered = listOf(doc.entries[1], doc.entries[0], doc.entries[2])
        val report = ChainOfCustody.verify(
            entries = reordered,
            seed = doc.seed,
            expectedRoot = doc.chainRoot,
        )

        assertFalse(report.ok)
        assertEquals(0, report.firstBrokenIndex)
    }

    @Test
    fun `7_exported_zip_is_verified_offline_and_detects_zip_tampering`() {
        val audioFile = tempFolder.newFile("call-evidence.m4a").apply {
            writeBytes("fake-m4a-binary-content-123456".toByteArray())
        }
        val audioSha = ForensicHasher.sha256(audioFile)
        val outDir = tempFolder.newFolder("exports")

        val record = RecordingEntity(
            id = 1L,
            sessionId = "sess-100",
            shiftId = "shift-1",
            startedAtEpochMs = 1_700_001_000_000L,
            endedAtEpochMs = 1_700_001_010_000L,
            durationMs = 10_000L,
            phoneNumber = "+393331234567",
            contactName = "Testimone Uno",
            contactSource = "CONTACTS",
            engine = "VOICE_RECOGNITION",
            source = "CALL",
            filePath = audioFile.absolutePath,
            fileSizeBytes = audioFile.length(),
            sha256 = audioSha,
            segmentIndex = 0,
            interrupted = false,
            notes = null,
            createdAtEpochMs = 1_700_001_011_000L,
        )
        val message = MessageEntity(
            id = 10L,
            kind = "WHATSAPP",
            threadKey = "wa:testimone",
            threadTitle = "Testimone Uno",
            sender = "Testimone Uno",
            outgoing = false,
            body = "Confermo presenza alle ore 10:00",
            media = false,
            mediaName = null,
            mediaPath = null,
            mediaSha256 = null,
            mediaBytes = 0L,
            system = false,
            sentAtEpochMs = 1_700_001_020_000L,
            importId = 1L,
            fingerprint = ForensicHasher.sha256("msg-10".toByteArray()),
            labels = "",
            createdAtEpochMs = 1_700_001_025_000L,
        )

        val spec = FascicoloSpec(
            subject = "Segnalazione Offline",
            counterparty = "Testimone Uno",
            producedAtEpochMs = 1_700_002_000_000L,
        )
        val zipFile = ExportPackager.exportFascicolo(
            spec = spec,
            records = listOf(record),
            messages = listOf(message),
            outputDir = outDir,
            baseName = "fascicolo-offline",
            enableOpenTimestamps = false,
        )

        ZipFile(zipFile).use { zip ->
            assertNotNull("chain.json deve essere presente nello ZIP", zip.getEntry("chain.json"))
            val manifestRaw = zip.getInputStream(zip.getEntry("manifest.json")).bufferedReader().readText()
            val manifestJson = JSONObject(manifestRaw)
            assertTrue(manifestJson.has("chain"))
            assertTrue(manifestJson.has("chainRoot"))
            assertEquals(
                manifestJson.getJSONObject("chain").getString("chainRoot"),
                manifestJson.getString("chainRoot"),
            )
        }

        val offlineReport = ExportPackager.verifyFascicoloChain(zipFile)
        assertTrue("Verifica offline attesa ok, motivo: ${offlineReport.reason}", offlineReport.ok)
        assertEquals(2, offlineReport.checkedCount)

        // Manomissione del binario audio dentro una copia dello ZIP -> la verifica offline rileva l'indice 0
        val tamperedZip = File(outDir, "fascicolo-offline-tampered.zip")
        ZipFile(zipFile).use { srcZip ->
            ZipOutputStream(FileOutputStream(tamperedZip)).use { dstZip ->
                val entries = srcZip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val bytes = srcZip.getInputStream(entry).readBytes()
                    dstZip.putNextEntry(ZipEntry(entry.name))
                    if (entry.name.startsWith("audio/")) {
                        dstZip.write("CORRUPTED-AUDIO-BYTES".toByteArray())
                    } else {
                        dstZip.write(bytes)
                    }
                    dstZip.closeEntry()
                }
            }
        }

        val tamperedReport = ExportPackager.verifyFascicoloChain(tamperedZip)
        assertFalse(tamperedReport.ok)
        assertEquals(0, tamperedReport.firstBrokenIndex)
    }

    @Test
    fun `8_double_export_with_same_spec_produces_identical_chain`() {
        val docFile = tempFolder.newFile("ricevuta.pdf").apply {
            writeBytes("%PDF-1.4 deterministic payload".toByteArray())
        }
        val docSha = ForensicHasher.sha256(docFile)
        val outDir1 = tempFolder.newFolder("export1")
        val outDir2 = tempFolder.newFolder("export2")

        val record = RecordingEntity(
            id = 5L,
            sessionId = "sess-det",
            shiftId = "shift-det",
            startedAtEpochMs = 1_700_010_000_000L,
            endedAtEpochMs = 1_700_010_005_000L,
            durationMs = 5_000L,
            phoneNumber = "+393330001112",
            contactName = "Controparte Deterministica",
            contactSource = "CONTACTS",
            engine = "MIC",
            source = "CALL",
            filePath = docFile.absolutePath,
            fileSizeBytes = docFile.length(),
            sha256 = docSha,
            segmentIndex = 0,
            interrupted = false,
            notes = null,
            createdAtEpochMs = 1_700_010_006_000L,
        )

        val fixedSpec = FascicoloSpec(
            subject = "Fascicolo Deterministico",
            counterparty = "Controparte Deterministica",
            fromEpochMs = 1_700_000_000_000L,
            toEpochMs = 1_700_020_000_000L,
            producedAtEpochMs = 1_700_030_000_000L,
        )

        val zip1 = ExportPackager.exportFascicolo(
            spec = fixedSpec,
            records = listOf(record),
            outputDir = outDir1,
            baseName = "export-a",
            enableOpenTimestamps = false,
        )
        val zip2 = ExportPackager.exportFascicolo(
            spec = fixedSpec,
            records = listOf(record),
            outputDir = outDir2,
            baseName = "export-b",
            enableOpenTimestamps = false,
        )

        val chain1 = ZipFile(zip1).use { it.getInputStream(it.getEntry("chain.json")).bufferedReader().readText() }
        val chain2 = ZipFile(zip2).use { it.getInputStream(it.getEntry("chain.json")).bufferedReader().readText() }

        assertEquals(chain1, chain2)
        val report1 = ExportPackager.verifyFascicoloChain(zip1)
        val report2 = ExportPackager.verifyFascicoloChain(zip2)
        assertTrue(report1.ok)
        assertTrue(report2.ok)
        assertEquals(report1.chainRoot, report2.chainRoot)
    }
}
