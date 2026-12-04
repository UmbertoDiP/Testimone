package com.genoma.shiftrecorder.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ReportEvidenceKindTest {

    @Test
    fun mimeDecideLaCategoria() {
        assertEquals(ReportEvidenceKind.AUDIO, ReportEvidenceKind.fromMimeOrName("audio/mpeg", null))
        assertEquals(ReportEvidenceKind.VIDEO, ReportEvidenceKind.fromMimeOrName("video/mp4", null))
        assertEquals(ReportEvidenceKind.IMAGE, ReportEvidenceKind.fromMimeOrName("image/jpeg", null))
        assertEquals(ReportEvidenceKind.DOCUMENT, ReportEvidenceKind.fromMimeOrName("text/plain", "nota.txt"))
        assertEquals(ReportEvidenceKind.DOCUMENT, ReportEvidenceKind.fromMimeOrName("application/pdf", "contratto.pdf"))
    }

    @Test
    fun estensioneCopreIlMimeSconosciuto() {
        assertEquals(ReportEvidenceKind.AUDIO, ReportEvidenceKind.fromMimeOrName("application/octet-stream", "turno.opus"))
        assertEquals(ReportEvidenceKind.VIDEO, ReportEvidenceKind.fromMimeOrName(null, "video.MKV"))
        assertEquals(ReportEvidenceKind.IMAGE, ReportEvidenceKind.fromMimeOrName("", "foto.HEIC"))
        assertEquals(ReportEvidenceKind.DOCUMENT, ReportEvidenceKind.fromMimeOrName(null, "allegato.sconosciuto"))
    }
}
