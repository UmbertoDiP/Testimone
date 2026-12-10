package com.genoma.shiftrecorder.service.shift

import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.RawContacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ContactEntry(
    val number: String,
    val displayName: String?,
    val isWhatsApp: Boolean,
)

/**
 * Accesso alla rubrica. WhatsApp sincronizza i contatti come RawContacts con
 * account_type = com.whatsapp: e' il modo legittimo (senza root) per distinguerli.
 */
class ContactDirectory(private val context: Context) {

    companion object {
        private const val WHATSAPP_ACCOUNT = "com.whatsapp"
        private const val WHATSAPP_BUSINESS_ACCOUNT = "com.whatsapp.w4b"
    }

    /** Contatti presenti nella rubrica con almeno un numero. */
    suspend fun contacts(): List<ContactEntry> = withContext(Dispatchers.IO) {
        val whatsAppContacts = whatsAppContactIds()
        val result = linkedMapOf<String, ContactEntry>()
        val projection = arrayOf(
            Phone.CONTACT_ID,
            Phone.DISPLAY_NAME,
            Phone.NUMBER,
        )
        runCatching {
            context.contentResolver.query(
                Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${Phone.DISPLAY_NAME} COLLATE NOCASE ASC",
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(Phone.CONTACT_ID)
                val nameIndex = cursor.getColumnIndexOrThrow(Phone.DISPLAY_NAME)
                val numberIndex = cursor.getColumnIndexOrThrow(Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val number = cursor.getString(numberIndex) ?: continue
                    val normalized = com.genoma.shiftrecorder.data.vault.NumberMatcher.normalize(number)
                    if (normalized.length < 6) continue
                    val contactId = cursor.getLong(idIndex)
                    val entry = ContactEntry(
                        number = number,
                        displayName = cursor.getString(nameIndex),
                        isWhatsApp = whatsAppContacts.contains(contactId),
                    )
                    val existing = result[normalized]
                    if (existing == null || (existing.displayName.isNullOrBlank() && !entry.displayName.isNullOrBlank())) {
                        result[normalized] = entry
                    }
                }
            }
        }
        result.values.sortedWith(
            compareBy({ it.displayName.isNullOrBlank() }, { it.displayName?.lowercase() ?: "" }),
        )
    }

    /** Solo i contatti sincronizzati da WhatsApp (o WhatsApp Business). */
    suspend fun whatsAppContacts(): List<ContactEntry> =
        contacts().filter { it.isWhatsApp }

    /** Nome dalla rubrica per un numero (PhoneLookup): null se il numero non e' in rubrica. */
    suspend fun nameFor(number: String?): String? = withContext(Dispatchers.IO) {
        if (number.isNullOrBlank()) return@withContext null
        val uri = android.net.Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            android.net.Uri.encode(number),
        )
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /** Il numero appartiene alla rubrica? Usato dalla policy "selezionati + sconosciuti". */    suspend fun isInAddressBook(number: String?): Boolean = withContext(Dispatchers.IO) {
        if (number.isNullOrBlank()) return@withContext true
        val uri = android.net.Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            android.net.Uri.encode(number),
        )
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null,
            )?.use { cursor -> cursor.moveToFirst() }
        }.getOrNull() == true
    }

    private suspend fun whatsAppContactIds(): Set<Long> = withContext(Dispatchers.IO) {
        val ids = mutableSetOf<Long>()
        val projection = arrayOf(RawContacts.CONTACT_ID)
        val selection = "${RawContacts.ACCOUNT_TYPE} = ? OR ${RawContacts.ACCOUNT_TYPE} = ?"
        runCatching {
            context.contentResolver.query(
                RawContacts.CONTENT_URI,
                projection,
                selection,
                arrayOf(WHATSAPP_ACCOUNT, WHATSAPP_BUSINESS_ACCOUNT),
                null,
            )?.use { cursor ->
                val index = cursor.getColumnIndexOrThrow(RawContacts.CONTACT_ID)
                while (cursor.moveToNext()) {
                    ids.add(cursor.getLong(index))
                }
            }
        }
        ids
    }
}
