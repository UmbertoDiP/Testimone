package com.genoma.shiftrecorder

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.genoma.shiftrecorder.data.vault.crypto.SecureFileStore
import com.genoma.shiftrecorder.ui.SharePrep
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Il file cifrato esce in chiaro solo nella cache della condivisione, mai al posto del
 * ciphertext nel vault: qui si prova con la chiave vera del dispositivo.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class SharePrepInstrumentedTest {

    private lateinit var source: File
    private var copy: File? = null

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        source = File(context.cacheDir, "share-prep-${System.currentTimeMillis()}.m4a")
        source.writeBytes(PAYLOAD)
        SecureFileStore.encryptInPlace(source)
    }

    @After
    fun tearDown() {
        copy?.delete()
        SecureFileStore.sidecarFor(source).delete()
        source.delete()
    }

    @Test
    fun laCopiaCondivisaEDecifrataEIlVaultRestaCifrato() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(SecureFileStore.isEncrypted(source))
        assertFalse(source.readBytes().contentEquals(PAYLOAD))

        val prepared = SharePrep.prepare(context, source, "nota del turno.m4a")
        assertTrue("copia non preparata", prepared != null && prepared.exists())
        copy = prepared

        assertArrayEquals(PAYLOAD, prepared!!.readBytes())
        assertTrue(SecureFileStore.isEncrypted(source))
    }

    @Test
    fun leCopieScaduteVengonoCancellateMentreLeFrescheRestano() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val old = SharePrep.prepare(context, source, "vecchia.m4a") ?: error("copia non preparata")
        old.setLastModified(System.currentTimeMillis() - SharePrep.MAX_AGE_MS - 60_000)
        val fresh = SharePrep.prepare(context, source, "fresca.m4a") ?: error("copia non preparata")

        val removed = SharePrep.prune(context)

        assertTrue(removed >= 1)
        assertFalse(old.exists())
        assertTrue(fresh.exists())
        fresh.delete()
    }

    private companion object {
        val PAYLOAD = ByteArray(4096) { idx -> (idx * 31 % 251).toByte() }
    }
}
