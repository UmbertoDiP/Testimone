package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L'outbox deve portare al pannello solo l'esistenza di una registrazione: l'identita' e' la
 * sessione piu' il segmento, mai il numero o il contatto. E l'id deve passare la validazione
 * del worker (`[A-Za-z0-9_.:-]{1,128}`), altrimenti il push viene rifiutato con 400.
 */
class SyncEnqueueTest {

    private val sha = "a".repeat(64)

    @Test
    fun `la registrazione produce un solo op di metadato con l impronta del file`() {
        val seed = SyncEnqueue.forRecording(
            opId = "op-1",
            sessionId = "3160fcf1-6125-44c3-a57a-247de346736c",
            segmentIndex = 0,
            payloadSha256 = sha,
        )
        assertEquals("recording_meta", seed.entity)
        assertEquals("upsert", seed.op)
        assertEquals(1, seed.version)
        assertEquals(sha, seed.payloadSha256)
        assertEquals("3160fcf1-6125-44c3-a57a-247de346736c:s0", seed.entityId)
    }

    @Test
    fun `l id resta valido anche con una sessione sporca`() {
        val seed = SyncEnqueue.forRecording(
            opId = "op-2",
            sessionId = " sessione con spazi/barre ",
            segmentIndex = 1,
            payloadSha256 = null,
        )
        assertTrue(
            "entityId non valido per il worker: ${seed.entityId}",
            Regex("^[A-Za-z0-9_.:-]{1,128}$").matches(seed.entityId),
        )
        assertEquals("sessione-con-spazi-barre:s1", seed.entityId)
        assertNull("senza impronta non si inventa niente", seed.payloadSha256)
    }

    @Test
    fun `un hash che non e SHA-256 non viene mandato`() {
        val seed = SyncEnqueue.forRecording("op-3", "sessione", 0, payloadSha256 = "corto")
        assertNull(seed.payloadSha256)
    }
}