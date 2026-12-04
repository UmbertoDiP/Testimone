package com.genoma.shiftrecorder.data.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaKindsTest {

    @Test
    fun `fromName maps audio extensions`() {
        assertEquals(MediaKinds.MediaDescriptor("audio", "audio/ogg"), MediaKinds.fromName("PTT-20261204-WA0001.opus"))
        assertEquals(MediaKinds.MediaDescriptor("audio", "audio/ogg"), MediaKinds.fromName("note.ogg"))
        assertEquals(MediaKinds.MediaDescriptor("audio", "audio/ogg"), MediaKinds.fromName("voice.oga"))
        assertEquals(MediaKinds.MediaDescriptor("audio", "audio/mp4"), MediaKinds.fromName("AUD-20261204.m4a"))
        assertEquals(MediaKinds.MediaDescriptor("audio", "audio/aac"), MediaKinds.fromName("track.aac"))
        assertEquals(MediaKinds.MediaDescriptor("audio", "audio/mpeg"), MediaKinds.fromName("song.mp3"))
        assertEquals(MediaKinds.MediaDescriptor("audio", "audio/wav"), MediaKinds.fromName("call.wav"))
        assertEquals(MediaKinds.MediaDescriptor("audio", "audio/amr"), MediaKinds.fromName("legacy.amr"))
    }

    @Test
    fun `fromName maps video extensions`() {
        assertEquals(MediaKinds.MediaDescriptor("video", "video/mp4"), MediaKinds.fromName("VID-20261204-WA0002.mp4"))
        assertEquals(MediaKinds.MediaDescriptor("video", "video/3gpp"), MediaKinds.fromName("clip.3gp"))
        assertEquals(MediaKinds.MediaDescriptor("video", "video/webm"), MediaKinds.fromName("stream.webm"))
        assertEquals(MediaKinds.MediaDescriptor("video", "video/x-matroska"), MediaKinds.fromName("movie.mkv"))
        assertEquals(MediaKinds.MediaDescriptor("video", "video/quicktime"), MediaKinds.fromName("iphone.mov"))
    }

    @Test
    fun `fromName maps image extensions`() {
        assertEquals(MediaKinds.MediaDescriptor("image", "image/jpeg"), MediaKinds.fromName("IMG-20261204-WA0003.jpg"))
        assertEquals(MediaKinds.MediaDescriptor("image", "image/jpeg"), MediaKinds.fromName("photo.jpeg"))
        assertEquals(MediaKinds.MediaDescriptor("image", "image/png"), MediaKinds.fromName("screenshot.png"))
        assertEquals(MediaKinds.MediaDescriptor("image", "image/webp"), MediaKinds.fromName("STK-20261204-WA0004.webp"))
        assertEquals(MediaKinds.MediaDescriptor("image", "image/gif"), MediaKinds.fromName("anim.gif"))
        assertEquals(MediaKinds.MediaDescriptor("image", "image/heic"), MediaKinds.fromName("camera.heic"))
        assertEquals(MediaKinds.MediaDescriptor("image", "image/heic"), MediaKinds.fromName("camera2.heif"))
        assertEquals(MediaKinds.MediaDescriptor("image", "image/bmp"), MediaKinds.fromName("bitmap.bmp"))
    }

    @Test
    fun `fromName maps document extensions`() {
        assertEquals(MediaKinds.MediaDescriptor("document", "application/pdf"), MediaKinds.fromName("DOC-20261204-WA0005.pdf"))
        assertEquals(MediaKinds.MediaDescriptor("document", "text/vcard"), MediaKinds.fromName("contact.vcf"))
        assertEquals(MediaKinds.MediaDescriptor("document", "text/plain"), MediaKinds.fromName("notes.txt"))
        assertEquals(MediaKinds.MediaDescriptor("document", "text/csv"), MediaKinds.fromName("export.csv"))
        assertEquals(MediaKinds.MediaDescriptor("document", "application/msword"), MediaKinds.fromName("old.doc"))
        assertEquals(
            MediaKinds.MediaDescriptor(
                "document",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            ),
            MediaKinds.fromName("report.docx")
        )
        assertEquals(MediaKinds.MediaDescriptor("document", "application/vnd.ms-excel"), MediaKinds.fromName("sheet.xls"))
        assertEquals(
            MediaKinds.MediaDescriptor(
                "document",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            ),
            MediaKinds.fromName("budget.xlsx")
        )
        assertEquals(MediaKinds.MediaDescriptor("document", "application/vnd.ms-powerpoint"), MediaKinds.fromName("deck.ppt"))
        assertEquals(
            MediaKinds.MediaDescriptor(
                "document",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            ),
            MediaKinds.fromName("slides.pptx")
        )
    }

    @Test
    fun `fromName is case insensitive and handles paths`() {
        assertEquals(MediaKinds.MediaDescriptor("image", "image/jpeg"), MediaKinds.fromName("MEDIA/IMG-01.JPG"))
        assertEquals(MediaKinds.MediaDescriptor("audio", "audio/ogg"), MediaKinds.fromName("C:\\temp\\PTT-01.OpUs"))
        assertEquals(MediaKinds.MediaDescriptor("document", "application/pdf"), MediaKinds.fromName("file.with.dots.PDF"))
    }

    @Test
    fun `fromName returns null for unknown or missing extension`() {
        assertNull(MediaKinds.fromName("archive.bin"))
        assertNull(MediaKinds.fromName("unknown.xyz"))
        assertNull(MediaKinds.fromName("file_without_extension"))
        assertNull(MediaKinds.fromName(".hiddenfile"))
        assertNull(MediaKinds.fromName("trailingdot."))
        assertNull(MediaKinds.fromName(""))
    }

    @Test
    fun `kindOf resolves category from mime`() {
        assertEquals("audio", MediaKinds.kindOf("audio/ogg"))
        assertEquals("audio", MediaKinds.kindOf("AUDIO/MP4"))
        assertEquals("video", MediaKinds.kindOf("video/mp4"))
        assertEquals("image", MediaKinds.kindOf("image/webp"))
        assertEquals("document", MediaKinds.kindOf("application/pdf"))
        assertEquals("document", MediaKinds.kindOf("text/vcard"))
        assertEquals("document", MediaKinds.kindOf(null))
        assertEquals("document", MediaKinds.kindOf(""))
    }
}
