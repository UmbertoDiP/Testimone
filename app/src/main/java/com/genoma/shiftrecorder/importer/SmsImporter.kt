package com.genoma.shiftrecorder.importer

import android.content.Context
import android.provider.Telephony
import com.genoma.shiftrecorder.data.vault.ForensicHasher
import com.genoma.shiftrecorder.data.vault.ImportedMessage
import com.genoma.shiftrecorder.data.vault.NumberMatcher
import com.genoma.shiftrecorder.data.vault.RecordingGrouping

/**
 * Lettura degli SMS dal dispositivo, limitata ai numeri che l'utente ha gia' scelto
 * come contatti del turno. Nessun messaggio personale fuori da quel perimetro.
 */
class SmsImporter(private val context: Context) {

    data class Bulk(val messages: List<ImportedMessage>, val sha256: String, val bytes: Long)

    fun hasPermission(): Boolean =
        context.checkSelfPermission(android.Manifest.permission.READ_SMS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    /**
     * [selected] = numeri scelti (gia' normalizzati), [names] = numero -> nome contatto.
     * Il Thread e' il numero normalizzato; direzione dal tipo SMS (1 = ricevuto, 2 = inviato).
     */
    fun read(selected: Collection<String>, names: Map<String, String>): Bulk {
        // NumberMatcher confronta per suffisso: "+39..." e "333..." sono lo stesso contatto.
        val allowed = selected.mapNotNull { RecordingGrouping.normalizeNumber(it) }.filter { it.isNotEmpty() }
        if (allowed.isEmpty() || !hasPermission()) return Bulk(emptyList(), ForensicHasher.sha256(ByteArray(0)), 0)

        val messages = mutableListOf<ImportedMessage>()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
        )
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            projection,
            null,
            null,
            "${Telephony.Sms.DATE} ASC",
        )?.use { cursor ->
            val addressIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
            val typeIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.TYPE)
            while (cursor.moveToNext()) {
                val address = cursor.getString(addressIdx) ?: continue
                val normalized = RecordingGrouping.normalizeNumber(address) ?: continue
                if (allowed.none { NumberMatcher.matches(it, normalized) }) continue
                val title = names[normalized] ?: address
                val type = cursor.getInt(typeIdx)
                if (type == Telephony.Sms.MESSAGE_TYPE_DRAFT) continue
                val outgoing = type == Telephony.Sms.MESSAGE_TYPE_SENT
                messages += ImportedMessage(
                    threadKey = "sms:$normalized",
                    threadTitle = title,
                    sender = if (outgoing) null else title,
                    outgoing = outgoing,
                    body = cursor.getString(bodyIdx).orEmpty(),
                    media = false,
                    system = false,
                    sentAtEpochMs = cursor.getLong(dateIdx),
                )
            }
        }
        val digestSource = messages.joinToString("|") { "${it.threadKey}:${it.sentAtEpochMs}:${it.body}" }
        return Bulk(
            messages = messages,
            sha256 = ForensicHasher.sha256(digestSource.toByteArray(Charsets.UTF_8)),
            bytes = digestSource.toByteArray(Charsets.UTF_8).size.toLong(),
        )
    }
}
