package com.genoma.shiftrecorder.service.shift

import android.provider.CallLog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Test statico e di logica pura per la Regola 191 (Testimone A6):
 *  - Il prodotto registra esclusivamente chiamate in ENTRATA.
 *  - Nessun file sorgente o manifest del repository puo' contenere `ACTION_CALL`,
 *    `ACTION_DIAL`, permessi `CALL_PHONE`/`PROCESS_OUTGOING_CALLS` o comandi `am start`
 *    verso il dialer.
 *  - La guardia rifiuta i comandi dialer e le chiamate SIM non precedute da `RINGING`
 *    o marcate `OUTGOING`.
 *
 * Le verifiche che istanziano `android.content.Intent` vivono in androidTest
 * (`InboundOnlyGuardRuntimeTest`): in una unit test JVM le classi Android sono stub.
 */
class InboundOnlyGuardTest {

    @Test
    fun `static scan - no ACTION_CALL or dialer commands in production sources and manifests`() {
        val repoRoot = locateRepoRoot()
        val forbiddenPatterns = listOf(
            Regex("""Intent\.ACTION_CALL\b"""),
            Regex("""Intent\.ACTION_DIAL\b"""),
            Regex("""android\.intent\.action\.CALL\b"""),
            Regex("""android\.intent\.action\.CALL_PRIVILEGED\b"""),
            Regex("""android\.intent\.action\.CALL_EMERGENCY\b"""),
            Regex("""android\.intent\.action\.DIAL\b"""),
            Regex("""android\.permission\.CALL_PHONE\b"""),
            Regex("""android\.permission\.PROCESS_OUTGOING_CALLS\b"""),
            Regex("""am\s+start\b[^\n]*\b(ACTION_CALL|ACTION_DIAL|android\.intent\.action\.CALL|android\.intent\.action\.DIAL|tel:)"""),
        )

        val violations = mutableListOf<String>()
        repoRoot.walkTopDown()
            .filter { it.isFile }
            .filter { file ->
                val path = file.invariantSeparatorsPath
                val isProdCode = path.contains("/src/main/") &&
                    (file.extension == "kt" || file.extension == "java" || file.name == "AndroidManifest.xml")
                val isGuardItself = file.name == "InboundOnlyGuard.kt"
                isProdCode && !isGuardItself
            }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("<!--") || trimmed.startsWith("*")) {
                        return@forEachIndexed
                    }
                    forbiddenPatterns.forEach { pattern ->
                        if (pattern.containsMatchIn(line)) {
                            violations += "${file.relativeTo(repoRoot)}:${idx + 1}: $trimmed"
                        }
                    }
                }
            }

        assertTrue(
            "Regola 191 violata! Pattern di chiamata in uscita trovati nel codice di produzione:\n" +
                violations.joinToString("\n"),
            violations.isEmpty(),
        )
    }

    @Test
    fun `guard rejects dialer shell commands`() {
        assertThrows(SecurityException::class.java) {
            InboundOnlyGuard.assertNoOutboundShellCommand("am start -a android.intent.action.CALL -d tel:123")
        }

        // Comandi non telefonici restano consentiti
        InboundOnlyGuard.assertNoOutboundShellCommand("dumpsys telecom")
    }

    @Test
    fun `runtime guard allows only inbound SIM calls`() {
        // Chiamata in entrata: preceduta da RINGING
        assertTrue(
            InboundOnlyGuard.isInboundCallAllowed(
                sawRinging = true,
                callLogType = CallLog.Calls.INCOMING_TYPE,
                callTypeLabel = "INCOMING",
            ),
        )
        assertTrue(
            InboundOnlyGuard.isInboundCallAllowed(
                sawRinging = true,
                callLogType = null,
                callTypeLabel = "UNKNOWN",
            ),
        )

        // Chiamata in uscita: OFFHOOK diretto senza RINGING
        assertFalse(
            InboundOnlyGuard.isInboundCallAllowed(
                sawRinging = false,
                callLogType = null,
                callTypeLabel = "UNKNOWN",
            ),
        )

        // Chiamata marcata OUTGOING anche se sawRinging fosse true
        assertFalse(
            InboundOnlyGuard.isInboundCallAllowed(
                sawRinging = true,
                callLogType = CallLog.Calls.OUTGOING_TYPE,
                callTypeLabel = "OUTGOING",
            ),
        )
        assertFalse(
            InboundOnlyGuard.isInboundCallAllowed(
                sawRinging = true,
                callLogType = null,
                callTypeLabel = "OUTGOING",
            ),
        )
    }

    private fun locateRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").exists() || File(dir, "settings.gradle").exists()) {
                return dir
            }
            dir = dir.parentFile
        }
        return File(".").canonicalFile
    }
}
