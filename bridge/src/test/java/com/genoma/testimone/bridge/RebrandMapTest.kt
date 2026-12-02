package com.genoma.testimone.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Presidio di rebranding: le sorgenti dei moduli non devono contenere nessun package originale
 * di Porter/Shizuku e la mappa `scripts/rebrand-bridge.map.json` deve dichiarare le sostituzioni
 * canoniche. Fallisce se un residuo rientra.
 */
class RebrandMapTest {

    private val forbidden = listOf(
        "eu.darken.porter",
        "eu/darken/porter",
        "moe.shizuku.privileged.api",
    )

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile && File(dir, "app").isDirectory) return dir
            dir = dir.parentFile
        }
        error("repo root non trovata da ${System.getProperty("user.dir")}")
    }

    private fun filesIn(root: File): List<File> =
        root.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "kts", "xml", "pro") }.toList()

    @Test
    fun sorgentiDeiModuliSenzaPackageOriginali() {
        val repo = repoRoot()
        val roots = listOf(
            File(repo, "bridge/src/main"),
            File(repo, "bridge-api/src/main"),
        )
        val offenders = roots.flatMap { filesIn(it) }
            .filter { file ->
                val text = file.readText()
                forbidden.any { text.contains(it) }
            }
            .map { it.relativeTo(repo).path }

        assertTrue("residui originali in: $offenders", offenders.isEmpty())
    }

    @Test
    fun mappaDichiaraLeSostituzioniCanoniche() {
        val repo = repoRoot()
        val map = File(repo, "scripts/rebrand-bridge.map.json").readText()
        assertTrue(map.contains("\"eu.darken.porter\""))
        assertTrue(map.contains("\"com.genoma.testimone.bridge\""))
        assertTrue(map.contains("\"eu/darken/porter\""))
        assertTrue(map.contains("\"com/genoma/testimone/bridge\""))
    }

    @Test
    fun ilManifestDiStagingUsaIlProviderRebrandizzato() {
        val repo = repoRoot()
        val manifest = File(repo, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("com.genoma.testimone.bridge.provider.BridgeProvider"))
        assertTrue(manifest.contains("\${applicationId}.bridge"))
        // Il provider Shizuku ufficiale DEVE restare: e' il fallback finche' il runtime nativo del
        // bridge non e' portato. Cio' che non deve esistere e' un manifest col SOLO provider vecchio.
        assertTrue(
            "manifest senza fallback Shizuku: con il runtime bridge non operativo non resta nessuna via privilegiata",
            manifest.contains("rikka.shizuku.ShizukuProvider"),
        )
    }
}
