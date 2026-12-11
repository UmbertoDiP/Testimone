package com.genoma.shiftrecorder.data.vault

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipFile

/**
 * Il log di cattura deve uscire dentro lo ZIP di export: senza questo, su un telefono non rootato,
 * una chiamata non registrata resta inspiegabile. Deve pero' viaggiare FUORI dal manifest forense,
 * altrimenti si rompe la verifica della catena di custodia.
 */
class DiagnosticsExportTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `il log esce in diagnostica con la sua impronta e non entra nel manifest`() {
        val outDir = tmp.newFolder("out")
        val log = "2026-12-11 10:23:23.870 squillo sim\n2026-12-11 10:23:40.173 begin kind=SIM\n"

        val zipFile = ExportPackager.export(
            records = emptyList(),
            outputDir = outDir,
            baseName = "export-con-log",
            enableOpenTimestamps = false,
            diagnosticsLog = log,
        )

        ZipFile(zipFile).use { zip ->
            val entry = zip.getEntry(ExportPackager.DIAGNOSTICS_ENTRY)
            assertTrue("manca ${ExportPackager.DIAGNOSTICS_ENTRY}", entry != null)
            val text = zip.getInputStream(entry).readBytes().toString(Charsets.UTF_8)
            assertEquals(log, text)

            val sidecar = zip.getEntry("${ExportPackager.DIAGNOSTICS_ENTRY}.sha256")
            assertTrue("manca l'impronta del log", sidecar != null)
            val sidecarText = zip.getInputStream(sidecar).readBytes().toString(Charsets.UTF_8)
            assertTrue(sidecarText.startsWith(ForensicHasher.sha256(log.toByteArray(Charsets.UTF_8))))

            // Il manifest forense non deve citare il log: la catena di custodia resta quella di prima.
            val manifest = JSONObject(zip.readUtf8("manifest.json"))
            assertTrue(
                "il log di diagnostica non deve essere un elemento forense",
                !manifest.toString().contains("capture.log"),
            )
        }
    }

    @Test
    fun `senza log il pacchetto resta identico a prima`() {
        val outDir = tmp.newFolder("out-nolog")
        val zipFile = ExportPackager.export(
            records = emptyList(),
            outputDir = outDir,
            baseName = "export-senza-log",
            enableOpenTimestamps = false,
        )
        ZipFile(zipFile).use { zip ->
            assertTrue(zip.getEntry(ExportPackager.DIAGNOSTICS_ENTRY) == null)
            assertTrue(zip.getEntry("manifest.json") != null)
        }
    }

    private fun ZipFile.readUtf8(entryName: String): String =
        getInputStream(getEntry(entryName)).readBytes().toString(Charsets.UTF_8)
}