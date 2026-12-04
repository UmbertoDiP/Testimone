package com.genoma.shiftrecorder.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class BackupInventoryTest {

    @Test
    fun contactsJson_sortsStablyAndIsIdempotent() {
        val input = listOf(
            ContactRow(name = "Zoe", number = "+39 333 999", normalized = "+39333999", company = null),
            ContactRow(name = "Anna", number = "+39 333 111", normalized = "+39333111", company = "Acme Srl"),
            ContactRow(name = "Alberto", number = "+39 333 111", normalized = "+39333111", company = "Beta"),
        )

        val first = BackupInventory.contactsJson(input)
        val second = BackupInventory.contactsJson(input.reversed())
        val text = first.toString(Charsets.UTF_8)

        assertTrue(text.startsWith("{\"schema\":\"testimone.contacts.v1\",\"contacts\":["))
        assertEquals(text, second.toString(Charsets.UTF_8))

        val idxAlberto = text.indexOf("\"name\":\"Alberto\"")
        val idxAnna = text.indexOf("\"name\":\"Anna\"")
        val idxZoe = text.indexOf("\"name\":\"Zoe\"")
        assertTrue(idxAlberto in 0 until idxAnna)
        assertTrue(idxAnna in 0 until idxZoe)
        assertTrue(text.contains("\"company\":\"Acme Srl\""))
        assertTrue(text.contains("\"company\":null"))
    }

    @Test
    fun callLogJson_ordersByTimestampAndPreservesTypes() {
        val input = listOf(
            CallLogRow(number = "+39061234", name = "Ufficio", type = "OUTGOING", atEpochMs = 2_000L, durationSec = 45),
            CallLogRow(number = "+39340111", name = null, type = "MISSED", atEpochMs = 1_000L, durationSec = 0),
            CallLogRow(number = "+39340222", name = "Mario", type = "INCOMING", atEpochMs = 3_000L, durationSec = 120),
        )

        val text = BackupInventory.callLogJson(input).toString(Charsets.UTF_8)

        assertTrue(text.startsWith("{\"schema\":\"testimone.calllog.v1\",\"calls\":["))
        val idx1 = text.indexOf("\"atEpochMs\":1000")
        val idx2 = text.indexOf("\"atEpochMs\":2000")
        val idx3 = text.indexOf("\"atEpochMs\":3000")
        assertTrue(idx1 in 0 until idx2)
        assertTrue(idx2 in 0 until idx3)
        assertTrue(text.contains("\"type\":\"MISSED\""))
        assertTrue(text.contains("\"type\":\"OUTGOING\""))
        assertTrue(text.contains("\"type\":\"INCOMING\""))
        assertTrue(text.contains("\"name\":null"))
    }

    @Test
    fun whatsAppMediaJson_ordersByModifiedAtAndIncludesMediaKind() {
        val input = listOf(
            WhatsAppMediaRow(
                displayName = "VID-20260102.mp4",
                mime = "video/mp4",
                sizeBytes = 4_500_000L,
                modifiedAtEpochMs = 20_000L,
                relativePath = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/",
                mediaKind = "video",
            ),
            WhatsAppMediaRow(
                displayName = "IMG-20260101.jpg",
                mime = "image/jpeg",
                sizeBytes = 250_000L,
                modifiedAtEpochMs = 10_000L,
                relativePath = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/",
                mediaKind = "image",
            ),
        )

        val text = BackupInventory.whatsAppMediaJson(input).toString(Charsets.UTF_8)

        assertTrue(text.startsWith("{\"schema\":\"testimone.wamedia.v1\",\"media\":["))
        val idxImg = text.indexOf("\"displayName\":\"IMG-20260101.jpg\"")
        val idxVid = text.indexOf("\"displayName\":\"VID-20260102.mp4\"")
        assertTrue(idxImg in 0 until idxVid)
        assertTrue(text.contains("\"mediaKind\":\"image\""))
        assertTrue(text.contains("\"mediaKind\":\"video\""))
    }

    @Test
    fun emptyLists_produceEmptyJsonArraysNeverNull() {
        val contacts = BackupInventory.contactsJson(emptyList()).toString(Charsets.UTF_8)
        val calls = BackupInventory.callLogJson(emptyList()).toString(Charsets.UTF_8)
        val media = BackupInventory.whatsAppMediaJson(emptyList()).toString(Charsets.UTF_8)

        assertEquals("{\"schema\":\"testimone.contacts.v1\",\"contacts\":[]}", contacts)
        assertEquals("{\"schema\":\"testimone.calllog.v1\",\"calls\":[]}", calls)
        assertEquals("{\"schema\":\"testimone.wamedia.v1\",\"media\":[]}", media)
        assertFalse(contacts.contains(":null"))
        assertFalse(calls.contains(":null"))
        assertFalse(media.contains(":null"))
    }

    @Test
    fun specialCharacters_areProperlyEscapedInJson() {
        val input = listOf(
            ContactRow(
                name = "Marco \"Il Capo\" O'Connor\nTest\\Path",
                number = "+39 02 1234",
                normalized = "+39021234",
                company = "Caffè & Co. àèìòù",
            ),
        )

        val text = BackupInventory.contactsJson(input).toString(Charsets.UTF_8)

        assertTrue(text.contains("\"name\":\"Marco \\\"Il Capo\\\" O'Connor\\nTest\\\\Path\""))
        assertTrue(text.contains("\"company\":\"Caffè & Co. àèìòù\""))
        assertFalse(text.contains("\n"))
    }

    @Test
    fun identicalInputs_produceIdenticalSha256Fingerprint() {
        val contactsA = listOf(
            ContactRow("Mario Rossi", "+39 333 000", "+39333000", "Azienda"),
            ContactRow("Lucia Bianchi", "+39 333 111", "+39333111", null),
        )
        val contactsB = listOf(
            ContactRow("Lucia Bianchi", "+39 333 111", "+39333111", null),
            ContactRow("Mario Rossi", "+39 333 000", "+39333000", "Azienda"),
        )

        val hashA = sha256(BackupInventory.contactsJson(contactsA))
        val hashB = sha256(BackupInventory.contactsJson(contactsB))
        assertEquals(hashA, hashB)

        val calls = listOf(CallLogRow("+39333000", "Mario", "INCOMING", 1700000000000L, 30))
        assertEquals(
            sha256(BackupInventory.callLogJson(calls)),
            sha256(BackupInventory.callLogJson(calls)),
        )

        val media = listOf(
            WhatsAppMediaRow("PTT-1.opus", "audio/ogg", 12345L, 1700000000000L, "WhatsApp/Media/WhatsApp Voice Notes/", "audio"),
        )
        assertEquals(
            sha256(BackupInventory.whatsAppMediaJson(media)),
            sha256(BackupInventory.whatsAppMediaJson(media)),
        )
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun groupsJsonIsStableAndOrdered() {
        val groups = listOf(
            GroupRow("g2", "Famiglia", "family", true),
            GroupRow("g1", "Lavoro", "work", true),
        )
        val members = listOf(
            GroupMemberRow("g1", "thread-b"),
            GroupMemberRow("g1", "thread-a"),
        )
        val first = GroupInventory.groupsJson(groups, members).toString(Charsets.UTF_8)
        val second = GroupInventory.groupsJson(groups.reversed(), members.reversed()).toString(Charsets.UTF_8)
        assertEquals(first, second)
        assertTrue(first.contains("\"kind\":\"family\""))
        assertTrue(first.indexOf("g1") < first.indexOf("g2"))
        assertTrue(first.indexOf("thread-a") < first.indexOf("thread-b"))
    }

    @Test
    fun groupsJsonEscapesQuotesAndKeepsEmptyArrays() {
        val json = GroupInventory.groupsJson(
            listOf(GroupRow("g1", "Casa \"Mare\"", "custom", false)),
            emptyList(),
        ).toString(Charsets.UTF_8)
        assertTrue(json.contains("Casa \\\"Mare\\\""))
        assertTrue(json.contains("\"members\":[]"))
    }
}
