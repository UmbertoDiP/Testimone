package com.genoma.shiftrecorder.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T-213b: il verdetto sul contenuto (durata, qualita', byte/secondo) deve arrivare al pannello.
 * Viaggia nell'indice locale e nel manifest cifrato, quindi si prova il giro completo
 * "candidato -> indice -> manifest -> lettura del ripristino".
 */
class CloudQualityManifestTest {

    private fun entry(
        path: String = "audio/s1-s1-call.opus",
        quality: String? = "LOW_SIGNAL",
        durationMs: Long? = 42_000,
        bytesPerSecond: Int? = 240,
    ) = CloudIndexEntry(
        id = "f-0123456789abcdef",
        path = path,
        kind = "audio",
        sizeBytes = 10_080,
        sha256 = "a".repeat(64),
        chunks = listOf("chunk-1"),
        contactName = "Luca Bianchi",
        durationMs = durationMs,
        quality = quality,
        qualityBytesPerSecond = bytesPerSecond,
    )

    @Test
    fun indiceLocaleConservaLaQualita() {
        val roundTrip = CloudIndex.parse(CloudIndex.toJson(listOf(entry())))
        assertEquals(1, roundTrip.size)
        assertEquals("LOW_SIGNAL", roundTrip[0].quality)
        assertEquals(42_000L, roundTrip[0].durationMs)
        assertEquals(240, roundTrip[0].qualityBytesPerSecond)
    }

    @Test
    fun indiceVecchioSenzaQualitaNonInventaUnVerdetto() {
        // Indice scritto da una versione precedente: i campi mancano, non devono diventare "OK".
        val old = """{"schema":"shiftrecorder.cloud.index.v1","files":[
            {"id":"f-0123456789abcdef","path":"audio/x.opus","kind":"audio","sizeBytes":10,
             "sha256":"${"b".repeat(64)}","chunks":["c1"]}]}"""
        val parsed = CloudIndex.parse(old)
        assertEquals(1, parsed.size)
        assertNull(parsed[0].quality)
        assertNull(parsed[0].durationMs)
        assertNull(parsed[0].qualityBytesPerSecond)
    }

    @Test
    fun manifestCifratoEsponeLaQualitaAlPannello() {
        val snapshot = CloudIndex.snapshot(
            entries = listOf(entry()),
            batches = emptyList(),
            epoch = 1,
            deviceId = "24hex",
            createdAtEpochMs = 1_700_000_000_000L,
            snapshotId = "snap-1",
        )
        val json = BackupManifest.toJson(snapshot)
        assertTrue("il manifest deve dichiarare la qualita'", json.contains("\"quality\":\"LOW_SIGNAL\""))
        assertTrue(json.contains("\"durationMs\":42000"))
        assertTrue(json.contains("\"qualityBytesPerSecond\":240"))

        val read = RestoreManifest.parse(json)
        assertEquals(1, read.size)
        assertEquals("LOW_SIGNAL", read[0].quality)
        assertEquals(42_000L, read[0].durationMs)
        assertEquals(240, read[0].qualityBytesPerSecond)
    }

    @Test
    fun fileSenzaMisuraNonSiDichiaraVerificato() {
        val snapshot = CloudIndex.snapshot(
            entries = listOf(entry(quality = null, durationMs = null, bytesPerSecond = null)),
            batches = emptyList(),
            epoch = 1,
            deviceId = "24hex",
            createdAtEpochMs = 1L,
            snapshotId = "snap-2",
        )
        val json = BackupManifest.toJson(snapshot)
        assertTrue("nessuna chiave quality quando non e' misurata", !json.contains("\"quality\""))
    }
}
