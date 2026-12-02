package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

class ForensicHasherTest {

    @Test
    fun `sha256 su bytes corrisponde al vettore noto`() {
        // Vettore di riferimento FIPS 180-2 per "abc".
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            ForensicHasher.sha256("abc".toByteArray(Charsets.UTF_8)),
        )
    }

    @Test
    fun `sha256 su file coincide con quello sui bytes`() {
        val dir = Files.createTempDirectory("hash-test").toFile()
        val file = java.io.File(dir, "sample.bin")
        val payload = ByteArray(4096) { (it % 97).toByte() }
        file.writeBytes(payload)

        assertEquals(
            ForensicHasher.sha256(payload),
            ForensicHasher.sha256(file),
        )

        dir.deleteRecursively()
    }
}
