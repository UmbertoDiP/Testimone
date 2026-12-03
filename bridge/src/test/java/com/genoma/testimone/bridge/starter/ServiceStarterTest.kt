package com.genoma.testimone.bridge.starter

import com.genoma.testimone.bridge.api.BridgeAllowlist
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceStarterTest {

    private fun command(packageName: String, managerPackageName: String = "com.genoma.shiftrecorder"): String =
        ServiceStarter.commandForUserService(
            appProcess = "com.genoma.shiftrecorder",
            managerApkPath = "/data/app/base.apk",
            managerPackageName = managerPackageName,
            token = "token-1",
            packageName = packageName,
            classname = "com.genoma.shiftrecorder.service.shift.ShizukuShellAudioService",
            processNameSuffix = "ShiftShellAudio",
            callingUid = 10_200,
            signerDigests = setOf("AA:BB"),
            debug = false,
        )

    @Test
    fun packageInAllowlistOttieneUnComandoRebrandizzato() {
        val cmd = command("com.genoma.shiftrecorder")
        assertTrue(cmd.contains("--manager='com.genoma.shiftrecorder'"))
        assertTrue(cmd.contains("--package='com.genoma.shiftrecorder'"))
        assertTrue(cmd.contains("com.genoma.testimone.bridge.starter.ServiceStarter"))
        // Il vecchio binario Porter non deve comparire nel comando del prodotto.
        assertFalse(cmd.contains("eu.darken.porter"))
    }

    @Test
    fun packageDebugAmmesso() {
        val cmd = command("com.genoma.shiftrecorder.debug")
        assertTrue(cmd.contains("--package='com.genoma.shiftrecorder.debug'"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun packageEstraneoRifiutato() {
        command("eu.darken.porter")
    }

    @Test(expected = IllegalArgumentException::class)
    fun managerEstraneoRifiutato() {
        command("com.genoma.shiftrecorder", managerPackageName = "moe.shizuku.privileged.api")
    }

    @Test
    fun shellQuoteNeutralizzaGliApici() {
        assertTrue(ServiceStarter.shellQuote("it's").contains("'\\''"))
    }

    @Test
    fun allowlistNonAmmetteVirgolette() {
        assertFalse(BridgeAllowlist.allows("'com.genoma.shiftrecorder'"))
    }
}
