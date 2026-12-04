package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

class OpenTimestampsExportTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /**
     * Costruisce un payload calendario OTS binario deterministico:
     * append(nonce 8 byte) -> sha256 -> PendingAttestation("https://a.pool.opentimestamps.org")
     */
    private fun fakeCalendarResponse(calendarUri: String = "https://a.pool.opentimestamps.org"): ByteArray {
        val out = ByteArrayOutputStream()
        // OP_APPEND (0xf0) + len 8 + nonce
        out.write(0xf0)
        out.write(8)
        out.write(byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88.toByte()))
        // OP_SHA256 (0x08)
        out.write(0x08)
        // OP_ATTESTATION (0x00) + PENDING_TAG (8 byte) + len(uri) + uri
        out.write(0x00)
        out.write(byteArrayOf(0x83.toByte(), 0xdf.toByte(), 0xe3.toByte(), 0x0d, 0x2e, 0xf9.toByte(), 0x0c, 0x8e.toByte()))
        val uriBytes = calendarUri.toByteArray(Charsets.UTF_8)
        out.write(uriBytes.size)
        out.write(uriBytes)
        return out.toByteArray()
    }

    @Test
    fun exportIncludesOtsProofAndVerifiesOfflineWithZeroPiiSent() {
        val audioFile = File(tmp.root, "call-seg1.m4a").apply {
            writeBytes("CONTENUTO_AUDIO_RISERVATO_MARIO_ROSSI".toByteArray(Charsets.UTF_8))
        }
        val record = RecordingEntity(
            id = 1L,
            sessionId = "sess-ots-1",
            shiftId = "shift-1",
            startedAtEpochMs = 1_735_689_600_000L,
            endedAtEpochMs = 1_735_689_660_000L,
            durationMs = 60_000L,
            phoneNumber = "+393331234567",
            contactName = "Mario Rossi",
            contactSource = "contacts",
            engine = "mic",
            source = "call",
            segmentIndex = 0,
            interrupted = false,
            filePath = audioFile.absolutePath,
            fileSizeBytes = audioFile.length(),
            sha256 = ForensicHasher.sha256(audioFile),
            labels = "lavoro",
            notes = "nota segreta cliente",
            createdAtEpochMs = 1_735_689_660_000L,
        )

        val sentPayloads = mutableListOf<ByteArray>()
        val zipFile = ExportPackager.export(
            records = listOf(record),
            outputDir = tmp.root,
            includeAudio = true,
            baseName = "export-ots-ok",
            enableOpenTimestamps = true,
            otsCalendars = listOf("https://a.pool.opentimestamps.org/digest"),
            otsTransport = { _, digest32 ->
                sentPayloads.add(digest32.copyOf())
                fakeCalendarResponse()
            },
        )

        // Nessun contenuto o PII inviato: solo i 32 byte del digest SHA-256
        assertEquals(1, sentPayloads.size)
        assertEquals(32, sentPayloads[0].size)

        ZipFile(zipFile).use { zip ->
            val manifestEntry = zip.getEntry("manifest.json")
            val shaEntry = zip.getEntry("manifest.json.sha256")
            val otsEntry = zip.getEntry("manifest.json.ots")
            val readmeEntry = zip.getEntry("VERIFICA-OPENTIMESTAMPS.txt")

            assertNotNull(manifestEntry)
            assertNotNull(shaEntry)
            assertNotNull(otsEntry)
            assertNotNull(readmeEntry)

            val manifestBytes = zip.getInputStream(manifestEntry).readBytes()
            val shaText = zip.getInputStream(shaEntry).readBytes().toString(Charsets.UTF_8)
            val otsBytes = zip.getInputStream(otsEntry).readBytes()
            val readmeText = zip.getInputStream(readmeEntry).readBytes().toString(Charsets.UTF_8)

            val expectedHex = OpenTimestampsProver.sha256Hex(manifestBytes)
            assertEquals("$expectedHex  manifest.json\n", shaText)
            assertEquals(expectedHex, sentPayloads[0].joinToString("") { "%02x".format(it) })

            // Verifica offline del proof .ots
            val verify = OpenTimestampsProver.verifyOffline(otsBytes, manifestBytes)
            assertTrue("Verifica offline fallita: ${verify.reason}", verify.ok)
            assertEquals(expectedHex, verify.digestHex)
            assertEquals("pending", verify.attestationType)
            assertEquals("https://a.pool.opentimestamps.org", verify.calendarUri)

            // Manomissione del manifest => verifica offline fallisce
            val tampered = manifestBytes.copyOf().apply { this[0] = (this[0].toInt() xor 0x01).toByte() }
            val verifyTampered = OpenTimestampsProver.verifyOffline(otsBytes, tampered)
            assertFalse(verifyTampered.ok)

            assertTrue(readmeText.contains("ots verify manifest.json.ots"))
            assertTrue(readmeText.contains(expectedHex))
        }
    }

    @Test
    fun exportDoesNotBlockWhenOtsCalendarIsUnavailable() {
        val zipFile = ExportPackager.export(
            records = emptyList(),
            outputDir = tmp.root,
            includeAudio = false,
            baseName = "export-ots-offline",
            enableOpenTimestamps = true,
            otsCalendars = listOf("https://offline.invalid/digest"),
            otsTransport = { _, _ -> throw java.net.SocketTimeoutException("timeout rete") },
        )

        assertTrue(zipFile.exists())
        ZipFile(zipFile).use { zip ->
            assertNotNull(zip.getEntry("manifest.json"))
            assertNotNull(zip.getEntry("manifest.json.sha256"))
            assertNull("manifest.json.ots non deve esserci se il calendario fallisce", zip.getEntry("manifest.json.ots"))
            val readme = zip.getInputStream(zip.getEntry("VERIFICA-OPENTIMESTAMPS.txt")).readBytes().toString(Charsets.UTF_8)
            assertTrue(readme.contains("unavailable"))
        }
    }
}
