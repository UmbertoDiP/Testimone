package com.genoma.shiftrecorder.live

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.genoma.shiftrecorder.cloud.BackupInventory
import com.genoma.shiftrecorder.cloud.CloudBackupScheduler
import com.genoma.shiftrecorder.cloud.CloudPrefs
import com.genoma.shiftrecorder.data.vault.ContactLabels
import com.genoma.shiftrecorder.data.vault.ImportBatchEntity
import com.genoma.shiftrecorder.data.vault.MessageEntity
import com.genoma.shiftrecorder.data.vault.VaultDatabase

/**
 * Acquisizione continua: SMS e notifiche WhatsApp entrano nel vault appena arrivano e il
 * backup viene richiesto subito (con debounce), cosi' il cloud resta aggiornato.
 */
object LiveCapture {

    private const val SMS_BATCH_SHA = "live-sms-v1"
    private const val WA_BATCH_SHA = "live-wa-v1"
    private const val SMS_QUERY_LIMIT = 3000
    /** Un solo backup ogni 3 minuti: le notifiche arrivano a raffica, il cloud non viene martellato. */
    private const val SYNC_DEBOUNCE_MS = 3 * 60 * 1000L

    fun hasSmsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
            PackageManager.PERMISSION_GRANTED

    /** Importa gli SMS (in arrivo e inviati) non ancora nel vault. Ritorna quanti sono nuovi. */
    suspend fun captureSms(context: Context): Int {
        if (!hasSmsPermission(context)) return 0
        return runCatching {
            val dao = VaultDatabase.get(context).messageDao()
            val batchId = dao.batchByHash(SMS_BATCH_SHA)?.id ?: dao.insertBatch(
                ImportBatchEntity(
                    kind = "SMS",
                    sourceName = "content://sms",
                    sourceSha256 = SMS_BATCH_SHA,
                    sourceBytes = 0,
                    entryCount = 0,
                    importedAtEpochMs = System.currentTimeMillis(),
                ),
            )
            val names = contactNames(context.contentResolver)
            val now = System.currentTimeMillis()
            val entities = readSms(context.contentResolver).map { row ->
                // Mai "Sconosciuto": nome dalla rubrica, poi il numero, e solo dopo l'ultima risorsa.
                val title = ContactLabels.display(names[LiveKeys.normalizeNumber(row.address)], row.address, null)
                MessageEntity(
                    kind = "SMS",
                    threadKey = LiveKeys.smsThreadKey(row.address),
                    threadTitle = title,
                    sender = if (row.outgoing) null else row.address,
                    outgoing = row.outgoing,
                    body = row.body,
                    media = false,
                    mediaKind = "text",
                    system = false,
                    sentAtEpochMs = row.dateMs,
                    importId = batchId,
                    fingerprint = LiveKeys.smsFingerprint(row.address, row.dateMs, row.body),
                    createdAtEpochMs = now,
                )
            }
            if (entities.isEmpty()) 0 else dao.insertAll(entities).count { it > 0L }
        }.getOrDefault(0)
    }

    /** Salva una notifica WhatsApp (testo, gruppo, chiamata) come messaggio del vault. */
    suspend fun captureWhatsApp(
        context: Context,
        thread: String,
        text: String,
        outgoing: Boolean,
        call: Boolean,
        atMs: Long,
    ): Boolean {
        return runCatching {
            val dao = VaultDatabase.get(context).messageDao()
            val batchId = dao.batchByHash(WA_BATCH_SHA)?.id ?: dao.insertBatch(
                ImportBatchEntity(
                    kind = "WHATSAPP",
                    sourceName = "notifications",
                    sourceSha256 = WA_BATCH_SHA,
                    sourceBytes = 0,
                    entryCount = 0,
                    importedAtEpochMs = System.currentTimeMillis(),
                ),
            )
            val entity = MessageEntity(
                kind = "WHATSAPP",
                threadKey = LiveKeys.whatsAppThreadKey(thread),
                threadTitle = ContactLabels.display(null, null, thread),
                sender = null,
                outgoing = outgoing,
                body = text,
                media = false,
                mediaKind = if (call) "call" else "text",
                system = false,
                sentAtEpochMs = atMs,
                importId = batchId,
                fingerprint = LiveKeys.whatsAppFingerprint(thread, text, atMs),
                createdAtEpochMs = System.currentTimeMillis(),
            )
            dao.insertAll(listOf(entity)).firstOrNull()?.let { it > 0L } ?: false
        }.getOrDefault(false)
    }

    /**
     * Chiede un giro di backup immediato. Fail-closed: senza consenso/backup attivo non fa nulla;
     * il debounce evita una raffica di richieste quando arrivano piu' notifiche insieme.
     */
    fun requestCloudSync(context: Context, force: Boolean = false) {
        val prefs = CloudPrefs(context)
        if (!prefs.enabled) return
        val now = System.currentTimeMillis()
        if (!force && now - prefs.lastAutoSyncAtMs < SYNC_DEBOUNCE_MS) return
        prefs.lastAutoSyncAtMs = now
        CloudBackupScheduler.runNow(context)
    }

    private data class SmsRow(val address: String, val body: String, val dateMs: Long, val outgoing: Boolean)

    private fun readSms(resolver: ContentResolver): List<SmsRow> {
        val rows = ArrayList<SmsRow>()
        val projection = arrayOf(
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
        )
        resolver.query(
            Telephony.Sms.CONTENT_URI,
            projection,
            null,
            null,
            "${Telephony.Sms.DATE} DESC LIMIT $SMS_QUERY_LIMIT",
        )?.use { cursor ->
            val addrIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
            val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
            val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
            val typeIdx = cursor.getColumnIndex(Telephony.Sms.TYPE)
            while (cursor.moveToNext()) {
                val body = if (bodyIdx >= 0) cursor.getString(bodyIdx).orEmpty() else ""
                if (body.isBlank()) continue
                val address = if (addrIdx >= 0) cursor.getString(addrIdx).orEmpty() else ""
                val dateMs = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                val type = if (typeIdx >= 0) cursor.getInt(typeIdx) else Telephony.Sms.MESSAGE_TYPE_INBOX
                rows.add(SmsRow(address, body, dateMs, type == Telephony.Sms.MESSAGE_TYPE_SENT))
            }
        }
        return rows
    }

    private fun contactNames(resolver: ContentResolver): Map<String, String> =
        runCatching {
            BackupInventory.readContacts(resolver)
                .mapNotNull { c -> c.number.takeIf { it.isNotBlank() }?.let { LiveKeys.normalizeNumber(it) to c.name } }
                .toMap()
        }.getOrDefault(emptyMap())
}
