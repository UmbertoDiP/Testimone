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
    private const val TEXT_MIME = "text/plain"

    const val REFERRAL_INVITER_PERCENT = 30
    const val REFERRAL_INVITER_MONTHS = 12
    const val REFERRAL_INVITEE_DISCOUNT_PERCENT = 20

    fun shareArchive(context: Context, archive: File, title: String): Boolean =
        shareFiles(context, listOf(archive), ZIP_MIME, title)

    fun shareAudio(context: Context, audio: File, title: String, mime: String = AUDIO_MIME): Boolean =
        if (audio.exists()) shareFiles(context, listOf(audio), mime, title) else false

    fun shareFiles(context: Context, files: List<File>, mime: String, title: String): Boolean {        val existing = files.filter { it.exists() && it.isFile }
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

    /**
     * Consegna il testo di una trascrizione alla share sheet. Text/plain, nessun file
     * temporaneo: il verbale esce solo quando l'utente sceglie l'app.
     */
    fun shareText(context: Context, text: String, title: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        val send = Intent(Intent.ACTION_SEND).apply {
            type = TEXT_MIME
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, clean)
        }
        if (send.resolveActivity(context.packageManager) == null) return false
        val chooser = Intent.createChooser(send, title).apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        return true
    }

    /**
     * Genera il testo di invito senza alcun dato personale (nessun nome, email o ID account).
     * Contiene esclusivamente il link con ?ref=CODE e la descrizione pubblica dell'offerta 30/20.
     */
    fun buildReferralShareMessage(referralLink: String): String {
        val cleanLink = referralLink.trim()
        return "Prova Testimone per registrare e archiviare i tuoi turni in sicurezza. " +
            "Usando il mio link hai il $REFERRAL_INVITEE_DISCOUNT_PERCENT% di sconto: $cleanLink"
    }

    /**
     * Apre la share sheet di sistema con azione esplicita dell'utente per condividere il link referral.
     * Nessun invio automatico; restituisce false se il link e' vuoto o nessuna app gestisce text/plain.
     */
    fun shareReferralLink(
        context: Context,
        referralLink: String,
        chooserTitle: String = "Invita un collega",
    ): Boolean {
        val cleanLink = referralLink.trim()
        if (cleanLink.isEmpty()) return false

        val message = buildReferralShareMessage(cleanLink)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = TEXT_MIME
            putExtra(Intent.EXTRA_SUBJECT, chooserTitle)
            putExtra(Intent.EXTRA_TEXT, message)
        }
        val chooser = Intent.createChooser(send, chooserTitle).apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (send.resolveActivity(context.packageManager) == null) return false
        context.startActivity(chooser)
        return true
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
