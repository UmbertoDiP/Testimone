package com.genoma.shiftrecorder.engine.audio.shizuku

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import rikka.shizuku.Shizuku

/**
 * Porta l'utente dentro Shizuku invece di lasciare un bottone muto: senza binder attivo
 * non c'e' nulla da chiedere, serve prima installare e avviare l'app.
 */
object ShizukuGuide {

    const val PACKAGE = "moe.shizuku.privileged.api"
    private const val DOWNLOAD_URL = "https://shizuku.rikka.app/download/"

    data class State(
        val installed: Boolean,
        val running: Boolean,
        val granted: Boolean,
        val shellCapture: Boolean,
    ) {
        val ready: Boolean get() = running && granted && shellCapture
    }

    fun state(context: Context): State {
        val installed = runCatching {
            context.packageManager.getPackageInfo(PACKAGE, 0)
        }.isSuccess
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = running && runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val shellCapture = granted && runCatching {
            Shizuku.checkRemotePermission(android.Manifest.permission.CAPTURE_AUDIO_OUTPUT) ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return State(installed = installed, running = running, granted = granted, shellCapture = shellCapture)
    }

    /** Apre l'app Shizuku se c'e'; altrimenti la pagina di download. Ritorna true se ha aperto l'app. */
    fun openShizuku(context: Context): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(PACKAGE)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching { context.startActivity(launch) }.isSuccess
        }
        openDownloadPage(context)
        return false
    }

    fun openDownloadPage(context: Context) {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(DOWNLOAD_URL))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(view) }
    }

    /** Chiede il permesso solo quando il binder risponde: altrimenti il sistema non mostra nulla. */
    fun requestPermission(): Boolean {
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) return false
        if (runCatching { Shizuku.checkSelfPermission() }.getOrDefault(PackageManager.PERMISSION_DENIED) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return runCatching { Shizuku.requestPermission(0) }.isSuccess
    }
}
