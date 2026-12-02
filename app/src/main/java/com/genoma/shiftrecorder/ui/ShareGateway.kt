package com.genoma.shiftrecorder.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Unico punto di condivisione: share sheet Android (Quick Share, Dropbox, OneDrive,
 * Drive, email...). Il file resta in cache e viene concesso in lettura solo all'app
 * scelta dall'utente, con ClipData esplicito (obbligatorio da Android 14 in poi).
 */
object ShareGateway {

    private const val ZIP_MIME = "application/zip"
    private const val AUDIO_MIME = "audio/mp4"

    fun shareArchive(context: Context, archive: File, title: String): Boolean =
        shareFiles(context, listOf(archive), ZIP_MIME, title)

    fun shareAudio(context: Context, audio: File, title: String): Boolean =
        if (audio.exists()) shareFiles(context, listOf(audio), AUDIO_MIME, title) else false

    fun shareFiles(context: Context, files: List<File>, mime: String, title: String): Boolean {
        val existing = files.filter { it.exists() && it.isFile }
        if (existing.isEmpty()) return false

        val uris = existing.map { uriFor(context, it) }
        val resolver = context.packageManager
        val base = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris.first()) }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply { putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)) }
        }
        val send = base.apply {
            type = mime
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri(title, uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
        }
        val chooser = Intent.createChooser(send, title).apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (send.resolveActivity(resolver) == null) return false
        context.startActivity(chooser)
        return true
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
