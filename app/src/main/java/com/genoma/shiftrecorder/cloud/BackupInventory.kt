package com.genoma.shiftrecorder.cloud

import android.content.ContentResolver
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import java.io.File

data class ContactRow(
    val name: String,
    val number: String,
    val normalized: String,
    val company: String?,
)

data class CallLogRow(
    val number: String,
    val name: String?,
    val type: String,
    val atEpochMs: Long,
    val durationSec: Int,
)

data class WhatsAppMediaRow(
    val displayName: String,
    val mime: String,
    val sizeBytes: Long,
    val modifiedAtEpochMs: Long,
    val relativePath: String,
    val mediaKind: String,
    val sourcePath: String = "",
    /** URI MediaStore del file: e' la via leggibile anche con scoped storage. */
    val contentUri: String = "",
)

object BackupInventory {

    fun contactsJson(rows: List<ContactRow>): ByteArray {
        val sorted = rows.sortedWith(compareBy({ it.normalized }, { it.name }, { it.number }))
        val sb = StringBuilder()
        sb.append("{\"schema\":\"testimone.contacts.v1\",\"contacts\":[")
        sorted.forEachIndexed { index, row ->
            if (index > 0) sb.append(',')
            sb.append('{')
            sb.append("\"name\":").append(jsonString(row.name)).append(',')
            sb.append("\"number\":").append(jsonString(row.number)).append(',')
            sb.append("\"normalized\":").append(jsonString(row.normalized)).append(',')
            sb.append("\"company\":").append(jsonNullableString(row.company))
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun callLogJson(rows: List<CallLogRow>): ByteArray {
        val sorted = rows.sortedWith(compareBy({ it.atEpochMs }, { it.number }, { it.type }))
        val sb = StringBuilder()
        sb.append("{\"schema\":\"testimone.calllog.v1\",\"calls\":[")
        sorted.forEachIndexed { index, row ->
            if (index > 0) sb.append(',')
            sb.append('{')
            sb.append("\"number\":").append(jsonString(row.number)).append(',')
            sb.append("\"name\":").append(jsonNullableString(row.name)).append(',')
            sb.append("\"type\":").append(jsonString(row.type)).append(',')
            sb.append("\"atEpochMs\":").append(row.atEpochMs).append(',')
            sb.append("\"durationSec\":").append(row.durationSec)
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun whatsAppMediaJson(rows: List<WhatsAppMediaRow>): ByteArray {
        val sorted = rows.sortedWith(compareBy({ it.modifiedAtEpochMs }, { it.displayName }, { it.relativePath }))
        val sb = StringBuilder()
        sb.append("{\"schema\":\"testimone.wamedia.v1\",\"media\":[")
        sorted.forEachIndexed { index, row ->
            if (index > 0) sb.append(',')
            sb.append('{')
            sb.append("\"displayName\":").append(jsonString(row.displayName)).append(',')
            sb.append("\"mime\":").append(jsonString(row.mime)).append(',')
            sb.append("\"sizeBytes\":").append(row.sizeBytes).append(',')
            sb.append("\"modifiedAtEpochMs\":").append(row.modifiedAtEpochMs).append(',')
            sb.append("\"relativePath\":").append(jsonString(row.relativePath)).append(',')
            sb.append("\"mediaKind\":").append(jsonString(row.mediaKind))
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun readContacts(resolver: ContentResolver): List<ContactRow> {
        return try {
            val companiesByContactId = readCompaniesByContactId(resolver)
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
            )
            val rows = ArrayList<ContactRow>()
            resolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val normIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
                while (cursor.moveToNext()) {
                    val contactId = if (idIdx >= 0 && !cursor.isNull(idIdx)) cursor.getLong(idIdx) else -1L
                    val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx).orEmpty() else ""
                    val number = if (numIdx >= 0 && !cursor.isNull(numIdx)) cursor.getString(numIdx).orEmpty() else ""
                    val normalizedRaw = if (normIdx >= 0 && !cursor.isNull(normIdx)) cursor.getString(normIdx) else null
                    val normalized = if (!normalizedRaw.isNullOrBlank()) normalizedRaw else normalizePhone(number)
                    if (number.isBlank() && normalized.isBlank()) continue
                    val company = companiesByContactId[contactId]?.takeIf { it.isNotBlank() }
                    rows += ContactRow(
                        name = name,
                        number = number,
                        normalized = normalized,
                        company = company,
                    )
                }
            }
            rows
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun readCompaniesByContactId(resolver: ContentResolver): Map<Long, String> {
        return try {
            val map = HashMap<Long, String>()
            val projection = arrayOf(
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.CommonDataKinds.Organization.COMPANY,
            )
            val selection = "${ContactsContract.Data.MIMETYPE} = ?"
            val selectionArgs = arrayOf(ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE)
            resolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                val compIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Organization.COMPANY)
                while (cursor.moveToNext()) {
                    if (idIdx < 0 || compIdx < 0 || cursor.isNull(idIdx) || cursor.isNull(compIdx)) continue
                    val id = cursor.getLong(idIdx)
                    val company = cursor.getString(compIdx)?.trim().orEmpty()
                    if (company.isNotEmpty() && !map.containsKey(id)) {
                        map[id] = company
                    }
                }
            }
            map
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    fun readCallLog(resolver: ContentResolver): List<CallLogRow> {
        return try {
            val projection = arrayOf(
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
            )
            val rows = ArrayList<CallLogRow>()
            resolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                null,
            )?.use { cursor ->
                val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)
                val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = cursor.getColumnIndex(CallLog.Calls.DURATION)
                while (cursor.moveToNext()) {
                    val number = if (numIdx >= 0 && !cursor.isNull(numIdx)) cursor.getString(numIdx).orEmpty() else ""
                    val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } else null
                    val rawType = if (typeIdx >= 0 && !cursor.isNull(typeIdx)) cursor.getInt(typeIdx) else -1
                    val atEpochMs = if (dateIdx >= 0 && !cursor.isNull(dateIdx)) cursor.getLong(dateIdx) else 0L
                    val durationSec = if (durIdx >= 0 && !cursor.isNull(durIdx)) cursor.getInt(durIdx).coerceAtLeast(0) else 0
                    rows += CallLogRow(
                        number = number,
                        name = name,
                        type = mapCallType(rawType),
                        atEpochMs = atEpochMs,
                        durationSec = durationSec,
                    )
                }
            }
            rows
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun readWhatsAppMedia(resolver: ContentResolver): List<WhatsAppMediaRow> {
        return try {
            val uri = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.DATA,
            )
            val selection =
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? OR " +
                    "${MediaStore.MediaColumns.DATA} LIKE ? OR ${MediaStore.MediaColumns.DATA} LIKE ?"
            val selectionArgs = arrayOf(
                "%Android/media/com.whatsapp/WhatsApp/Media%",
                "%WhatsApp/Media/%",
                "%Android/media/com.whatsapp/WhatsApp/Media%",
                "%/WhatsApp/Media/%",
            )
            val rows = ArrayList<WhatsAppMediaRow>()
            resolver.query(
                uri,
                projection,
                selection,
                selectionArgs,
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val relIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                while (cursor.moveToNext()) {
                    val rawData = if (dataIdx >= 0 && !cursor.isNull(dataIdx)) cursor.getString(dataIdx).orEmpty() else ""
                    val rawRel = if (relIdx >= 0 && !cursor.isNull(relIdx)) cursor.getString(relIdx).orEmpty() else ""
                    val combinedPath = if (rawRel.isNotBlank()) rawRel else rawData
                    if (!isWhatsAppMediaPath(combinedPath) && !isWhatsAppMediaPath(rawData)) continue

                    val displayNameRaw = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx).orEmpty() else ""
                    val displayName = displayNameRaw.ifBlank {
                        rawData.substringAfterLast('/', "").ifBlank { "unknown" }
                    }
                    val mime = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx).orEmpty() else ""
                    val sizeBytes = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val modifiedSec = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    val modifiedAtEpochMs = if (modifiedSec in 1L..9_999_999_999L) modifiedSec * 1000L else modifiedSec
                    val normalizedRel = normalizeWhatsAppRelativePath(rawRel, rawData)
                    val resolvedSourcePath = resolveSourcePath(rawData, rawRel, displayName)

                    val contentId = if (idIdx >= 0 && !cursor.isNull(idIdx)) cursor.getLong(idIdx) else 0L
                    rows += WhatsAppMediaRow(
                        displayName = displayName,
                        mime = mime,
                        sizeBytes = sizeBytes,
                        modifiedAtEpochMs = modifiedAtEpochMs,
                        relativePath = normalizedRel,
                        mediaKind = classifyMediaKind(mime, displayName),
                        sourcePath = resolvedSourcePath,
                        contentUri = if (contentId > 0L) {
                            android.content.ContentUris.withAppendedId(uri, contentId).toString()
                        } else {
                            ""
                        },
                    )
                }
            }
            rows
        } catch (_: Throwable) {
            emptyList()
        }
    }

    internal fun mapCallType(type: Int): String = when (type) {
        CallLog.Calls.INCOMING_TYPE -> "INCOMING"
        CallLog.Calls.OUTGOING_TYPE -> "OUTGOING"
        CallLog.Calls.MISSED_TYPE -> "MISSED"
        CallLog.Calls.REJECTED_TYPE -> "REJECTED"
        CallLog.Calls.BLOCKED_TYPE -> "BLOCKED"
        CallLog.Calls.VOICEMAIL_TYPE -> "VOICEMAIL"
        else -> "OTHER"
    }

    internal fun classifyMediaKind(mime: String, fileName: String = ""): String {
        val m = mime.lowercase().trim()
        return when {
            m.startsWith("image/") -> "image"
            m.startsWith("video/") -> "video"
            m.startsWith("audio/") -> "audio"
            m.isNotEmpty() -> "document"
            else -> when (fileName.substringAfterLast('.', "").lowercase()) {
                "jpg", "jpeg", "png", "webp", "gif", "heic", "bmp" -> "image"
                "mp4", "mkv", "mov", "avi", "3gp", "webm" -> "video"
                "opus", "ogg", "mp3", "m4a", "aac", "wav", "amr" -> "audio"
                else -> "document"
            }
        }
    }

    private fun isWhatsAppMediaPath(path: String): Boolean {
        if (path.isBlank()) return false
        val normalized = path.replace('\\', '/')
        return normalized.contains("Android/media/com.whatsapp/WhatsApp/Media") ||
            normalized.contains("/WhatsApp/Media/") ||
            normalized.startsWith("WhatsApp/Media/")
    }

    private fun normalizeWhatsAppRelativePath(rawRel: String, rawData: String): String {
        if (rawRel.isNotBlank()) return rawRel.replace('\\', '/')
        val norm = rawData.replace('\\', '/')
        val idxAndroid = norm.indexOf("Android/media/com.whatsapp/WhatsApp/Media")
        if (idxAndroid >= 0) {
            val end = norm.lastIndexOf('/')
            return if (end >= idxAndroid) norm.substring(idxAndroid, end + 1) else norm.substring(idxAndroid)
        }
        val idxLegacy = norm.indexOf("WhatsApp/Media/")
        if (idxLegacy >= 0) {
            val end = norm.lastIndexOf('/')
            return if (end >= idxLegacy) norm.substring(idxLegacy, end + 1) else norm.substring(idxLegacy)
        }
        return ""
    }

    private fun resolveSourcePath(rawData: String, rawRel: String, displayName: String): String {
        if (rawData.isNotBlank()) return rawData
        if (rawRel.isBlank() || displayName.isBlank()) return ""
        val cleanRel = rawRel.trimEnd('/', '\\')
        val candidate = File("/storage/emulated/0/$cleanRel/$displayName")
        return candidate.absolutePath
    }

    private fun normalizePhone(number: String): String {
        val trimmed = number.trim()
        if (trimmed.isEmpty()) return ""
        val sb = StringBuilder(trimmed.length)
        trimmed.forEachIndexed { idx, c ->
            if (c.isDigit() || (idx == 0 && c == '+')) sb.append(c)
        }
        return sb.toString()
    }

    private fun jsonNullableString(value: String?): String =
        if (value == null) "null" else jsonString(value)

    private fun jsonString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format("\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }
}

/** Gruppo locale (classificazione lavoro/famiglia/amici) e assegnazione thread -> gruppo. */
data class GroupRow(val id: String, val name: String, val kind: String, val confirmed: Boolean)
data class GroupMemberRow(val groupId: String, val threadKey: String)

object GroupInventory {

    /**
     * JSON stabile dei gruppi e delle assegnazioni: ordinamento per id/threadKey, nessun
     * timestamp variabile, cosi' l'impronta del backup non cambia a ogni giro.
     */
    fun groupsJson(groups: List<GroupRow>, members: List<GroupMemberRow>): ByteArray {
        val orderedGroups = groups.sortedWith(compareBy({ it.id }, { it.name }))
        val orderedMembers = members.sortedWith(compareBy({ it.groupId }, { it.threadKey }))
        val sb = StringBuilder(256 + orderedGroups.size * 96 + orderedMembers.size * 80)
        sb.append("{\"schema\":\"testimone.groups.v1\",\"groups\":[")
        orderedGroups.forEachIndexed { index, group ->
            if (index > 0) sb.append(',')
            sb.append("{\"id\":").append(JsonText.quote(group.id))
            sb.append(",\"name\":").append(JsonText.quote(group.name))
            sb.append(",\"kind\":").append(JsonText.quote(group.kind))
            sb.append(",\"confirmed\":").append(if (group.confirmed) "true" else "false")
            sb.append('}')
        }
        sb.append("],\"members\":[")
        orderedMembers.forEachIndexed { index, member ->
            if (index > 0) sb.append(',')
            sb.append("{\"groupId\":").append(JsonText.quote(member.groupId))
            sb.append(",\"threadKey\":").append(JsonText.quote(member.threadKey))
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }
}

/** Quotatura JSON minima condivisa (escape completo, nessuna dipendenza). */
internal object JsonText {
    fun quote(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) sb.append(String.format("\\u%04x", ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }
}

