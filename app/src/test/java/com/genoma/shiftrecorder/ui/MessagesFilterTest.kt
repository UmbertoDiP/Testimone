package com.genoma.shiftrecorder.ui

import com.genoma.shiftrecorder.data.vault.MessageEntity
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.WhatsAppExportParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagesFilterTest {

    private fun sampleRecording(
        id: Long,
        startedAtMs: Long = 1_700_000_000_000L,
        filePath: String = "/tmp/call_$id.m4a",
        source: String = "SIM",
    ) = RecordingEntity(
        id = id,
        sessionId = "s-$id",
        shiftId = "sh-1",
        startedAtEpochMs = startedAtMs,
        endedAtEpochMs = startedAtMs + 15_000L,
        durationMs = 15_000L,
        phoneNumber = "+39333000000$id",
        contactName = "Contatto $id",
        contactSource = "CONTACT",
        engine = "ENHANCED",
        source = source,
        filePath = filePath,
        fileSizeBytes = 24_000L,
        sha256 = "deadbeef$id",
        segmentIndex = 0,
        interrupted = false,
        notes = null,
        createdAtEpochMs = startedAtMs,
    )

    private fun sampleMessage(
        id: Long,
        kind: String = "WHATSAPP",
        body: String = "Ciao",
        media: Boolean = false,
        mediaName: String? = null,
        mediaPath: String? = null,
        mediaKind: String? = null,
        mediaMime: String? = null,
        sentAtMs: Long = 1_700_000_000_000L,
        readAtMs: Long? = null,
    ) = MessageEntity(
        id = id,
        kind = kind,
        threadKey = "wa:thread1",
        threadTitle = "Mario Rossi",
        sender = "Mario Rossi",
        outgoing = false,
        body = body,
        media = media,
        mediaName = mediaName,
        mediaPath = mediaPath,
        mediaKind = mediaKind,
        mediaMime = mediaMime,
        mediaSha256 = null,
        mediaBytes = if (media) 12_345L else 0L,
        system = false,
        sentAtEpochMs = sentAtMs,
        importId = 1L,
        fingerprint = "fp-$id",
        createdAtEpochMs = sentAtMs,
        readAtEpochMs = readAtMs,
    )

    @Test
    fun callsFilter_returnsOnlyRecordingsForAllAndAudio() {
        val calls = listOf(sampleRecording(1), sampleRecording(2), sampleRecording(3))
        val all = MessagesFilterEngine.filterCalls(calls, CallMediaFilter.ALL)
        val audio = MessagesFilterEngine.filterCalls(calls, CallMediaFilter.AUDIO)
        val counts = MessagesFilterEngine.countCalls(calls)

        assertEquals(3, all.size)
        assertEquals(3, audio.size)
        assertEquals(3, counts[CallMediaFilter.ALL])
        assertEquals(3, counts[CallMediaFilter.AUDIO])
    }

    @Test
    fun whatsAppFilter_excludesSmsMessages() {
        val messages = listOf(
            sampleMessage(1, kind = "WHATSAPP", body = "Messaggio WA"),
            sampleMessage(2, kind = "SMS", body = "Messaggio SMS"),
        )
        val filtered = MessagesFilterEngine.filterWhatsApp(messages, WhatsAppMediaFilter.ALL)
        assertEquals(1, filtered.size)
        assertEquals(1L, filtered.single().id)
    }

    @Test
    fun classify_usesExplicitMediaKindFirst() {
        val msg = sampleMessage(
            id = 10,
            media = true,
            mediaKind = "VIDEO",
            mediaMime = "application/octet-stream",
            mediaName = "allegato.bin",
        )
        assertEquals(WhatsAppMediaFilter.VIDEO, MessagesFilterEngine.classifyMessageKind(msg))
    }

    @Test
    fun classify_fallsBackToMediaMimeWhenKindMissing() {
        val opusAudio = sampleMessage(
            id = 11,
            media = true,
            mediaKind = null,
            mediaMime = "audio/ogg; codecs=opus",
            mediaName = "PTT-20261204-WA0001.opus",
        )
        val pdfDoc = sampleMessage(
            id = 12,
            media = true,
            mediaKind = null,
            mediaMime = "application/pdf",
            mediaName = "contratto.pdf",
        )
        assertEquals(WhatsAppMediaFilter.AUDIO, MessagesFilterEngine.classifyMessageKind(opusAudio))
        assertEquals(WhatsAppMediaFilter.DOCUMENT, MessagesFilterEngine.classifyMessageKind(pdfDoc))
    }

    @Test
    fun classify_fallsBackToFileNameExtensionWhenKindAndMimeMissing() {
        val img = sampleMessage(
            id = 13,
            media = true,
            mediaKind = null,
            mediaMime = null,
            mediaName = "IMG-20261204-WA0002.jpg",
        )
        val vid = sampleMessage(
            id = 14,
            media = true,
            mediaKind = null,
            mediaMime = null,
            mediaName = "VID-20261204-WA0003.mp4",
        )
        assertEquals(WhatsAppMediaFilter.IMAGE, MessagesFilterEngine.classifyMessageKind(img))
        assertEquals(WhatsAppMediaFilter.VIDEO, MessagesFilterEngine.classifyMessageKind(vid))
    }

    @Test
    fun classify_plainTextWithoutMediaIsText() {
        val textMsg = sampleMessage(id = 15, body = "Ci vediamo alle 18", media = false)
        assertEquals(WhatsAppMediaFilter.TEXT, MessagesFilterEngine.classifyMessageKind(textMsg))
    }

    @Test
    fun countWhatsApp_computesExactCountsPerMediaCategory() {
        val messages = listOf(
            sampleMessage(1, body = "Solo testo", media = false),
            sampleMessage(2, body = "Altro testo", media = false),
            sampleMessage(3, media = true, mediaKind = "AUDIO", mediaName = "a.opus"),
            sampleMessage(4, media = true, mediaKind = "VIDEO", mediaName = "v.mp4"),
            sampleMessage(5, media = true, mediaKind = "IMAGE", mediaName = "i.jpg"),
            sampleMessage(6, media = true, mediaKind = "IMAGE", mediaName = "i2.png"),
            sampleMessage(7, media = true, mediaKind = "DOCUMENT", mediaName = "d.pdf"),
            sampleMessage(8, kind = "SMS", body = "Ignorato"),
        )

        val counts = MessagesFilterEngine.countWhatsApp(messages)
        assertEquals(7, counts[WhatsAppMediaFilter.ALL])
        assertEquals(2, counts[WhatsAppMediaFilter.TEXT])
        assertEquals(1, counts[WhatsAppMediaFilter.AUDIO])
        assertEquals(1, counts[WhatsAppMediaFilter.VIDEO])
        assertEquals(2, counts[WhatsAppMediaFilter.IMAGE])
        assertEquals(1, counts[WhatsAppMediaFilter.DOCUMENT])
    }

    @Test
    fun countWhatsApp_segueAncheIlFiltroNonLetti() {
        // Il numero sul chip non deve mai essere piu' alto di quello che l'utente vede.
        val messages = listOf(
            sampleMessage(1, body = "Letto", media = false, readAtMs = 1_700_000_100_000L),
            sampleMessage(2, body = "Non letto", media = false),
            sampleMessage(3, media = true, mediaKind = "AUDIO", mediaName = "a.opus"),
        )

        val tutti = MessagesFilterEngine.countWhatsApp(messages)
        assertEquals(3, tutti[WhatsAppMediaFilter.ALL])

        val soloNonLetti = MessagesFilterEngine.countWhatsApp(messages, onlyUnread = true)
        assertEquals(2, soloNonLetti[WhatsAppMediaFilter.ALL])
        assertEquals(1, soloNonLetti[WhatsAppMediaFilter.TEXT])
        assertEquals(1, soloNonLetti[WhatsAppMediaFilter.AUDIO])
    }

    @Test
    fun filterWhatsApp_byEachCategoryAndDayWindow() {        val dayStart = 1_700_000_000_000L
        val nextDay = dayStart + 25L * 60 * 60 * 1000
        val messages = listOf(
            sampleMessage(1, media = true, mediaKind = "AUDIO", mediaName = "oggi.opus", sentAtMs = dayStart + 1000L),
            sampleMessage(2, media = true, mediaKind = "AUDIO", mediaName = "domani.opus", sentAtMs = nextDay),
            sampleMessage(3, media = true, mediaKind = "VIDEO", mediaName = "oggi.mp4", sentAtMs = dayStart + 2000L),
        )

        val audioToday = MessagesFilterEngine.filterWhatsApp(messages, WhatsAppMediaFilter.AUDIO, dayStartMs = dayStart)
        assertEquals(1, audioToday.size)
        assertEquals("oggi.opus", audioToday.single().mediaName)

        val imagesToday = MessagesFilterEngine.filterWhatsApp(messages, WhatsAppMediaFilter.IMAGE, dayStartMs = dayStart)
        assertTrue(imagesToday.isEmpty())
    }

    @Test
    fun groupCalls_gruppiPerContattoConNumeroENome() {
        val first = sampleRecording(1, startedAtMs = 1_700_000_000_000L)
        val second = sampleRecording(2, startedAtMs = 1_700_000_500_000L)
            .copy(phoneNumber = first.phoneNumber)
        val withoutNumber = sampleRecording(3).copy(phoneNumber = null, contactName = null, liveTitle = null)

        val groups = MessagesFilterEngine.groupCalls(listOf(first, second, withoutNumber), CallMediaFilter.ALL)

        assertEquals(2, groups.size)
        val luca = groups.first { it.number != null }
        assertEquals(2, luca.records.size)
        assertEquals("Contatto 1", luca.title)
        // dentro il gruppo la piu' recente in cima
        assertEquals(2L, luca.records.first().id)
        assertEquals("Numero sconosciuto", groups.first { it.number == null }.title)
    }

    @Test
    fun groupCalls_etichettaGenericaNonBattexIlNumero() {
        val record = sampleRecording(9).copy(contactName = "WhatsApp")
        val group = MessagesFilterEngine.groupCalls(listOf(record)).single()
        assertEquals("+393330000009", group.title)
        assertEquals("+393330000009", group.number)
    }

    @Test
    fun groupWhatsApp_gruppiPerThreadDalPiuRecente() {
        val older = sampleMessage(1, sentAtMs = 1_700_000_000_000L)
        val newer = sampleMessage(2, sentAtMs = 1_700_000_900_000L)
        val other = sampleMessage(3, sentAtMs = 1_700_000_500_000L).copy(
            threadKey = "wa:anna",
            threadTitle = "Anna Bianchi",
            sender = "Anna Bianchi",
        )

        val groups = MessagesFilterEngine.groupWhatsApp(listOf(older, newer, other))

        assertEquals(2, groups.size)
        assertEquals("Mario Rossi", groups.first().title)
        assertEquals(2L, groups.first().messages.first().id)
        assertEquals("Anna Bianchi", groups.last().title)
    }

    @Test
    fun groupWhatsApp_threadGenericoDiventaNumeroSconosciuto() {
        val message = sampleMessage(1).copy(threadTitle = "WhatsApp", sender = null)
        val group = MessagesFilterEngine.groupWhatsApp(listOf(message)).single()
        assertEquals("Numero sconosciuto", group.title)
    }

    @Test
    fun partitionRecordings_separaChiamateAmbientESessioniLibere() {
        val sim = sampleRecording(1, source = "SIM")
        val voip = sampleRecording(2, source = "VOIP")
        val ambient = sampleRecording(3, source = "AMBIENT")
        val recovered = sampleRecording(4, source = "AMBIENT").copy(
            sessionId = "recovered-20261210-101500_AMBIENT",
            notes = "Recuperato all'avvio",
        )
        val live = sampleRecording(5, source = "AMBIENT").copy(liveGroupId = "live-1", liveTitle = "Colloquio")
        val unknownSource = sampleRecording(6, source = "RECOVERED")

        val partition = MessagesFilterEngine.partitionRecordings(
            listOf(sim, voip, ambient, recovered, live, unknownSource),
        )

        assertEquals(listOf(1L, 2L), partition.calls.map { it.id })
        // Recuperate all'avvio e sorgenti ignote restano audio ambientale: non diventano chiamate.
        assertEquals(listOf(3L, 4L, 6L), partition.ambient.map { it.id })
        assertEquals(listOf(5L), partition.live.map { it.id })
    }

    @Test
    fun partitionRecordings_listaVuotaNonProduceCategorie() {
        val partition = MessagesFilterEngine.partitionRecordings(emptyList())
        assertTrue(partition.calls.isEmpty())
        assertTrue(partition.ambient.isEmpty())
        assertTrue(partition.live.isEmpty())
    }

    @Test
    fun partitionRecordings_filtraPerGiornoOgniCategoria() {
        val dayStart = 1_700_000_000_000L
        val nextDay = dayStart + 24L * 60 * 60 * 1000
        val records = listOf(
            sampleRecording(1, startedAtMs = dayStart + 1000L, source = "SIM"),
            sampleRecording(2, startedAtMs = nextDay + 1000L, source = "SIM"),
            sampleRecording(3, startedAtMs = dayStart + 2000L, source = "AMBIENT"),
            sampleRecording(4, startedAtMs = nextDay + 2000L, source = "AMBIENT"),
            sampleRecording(5, startedAtMs = dayStart + 3000L, source = "AMBIENT")
                .copy(liveGroupId = "live-1"),
            sampleRecording(6, startedAtMs = nextDay + 3000L, source = "AMBIENT")
                .copy(liveGroupId = "live-2"),
        )

        val partition = MessagesFilterEngine.partitionRecordings(records, dayStart)

        assertEquals(listOf(1L), partition.calls.map { it.id })
        assertEquals(listOf(3L), partition.ambient.map { it.id })
        assertEquals(listOf(5L), partition.live.map { it.id })
    }

    @Test
    fun countCalls_ignoraAmbientaliESessioniLibere() {
        val records = listOf(
            sampleRecording(1, source = "SIM"),
            sampleRecording(2, source = "VOIP"),
            sampleRecording(3, source = "AMBIENT"),
            sampleRecording(4, source = "AMBIENT").copy(liveGroupId = "live-1"),
        )

        val counts = MessagesFilterEngine.countCalls(records)

        assertEquals(2, counts[CallMediaFilter.ALL])
        assertEquals(2, counts[CallMediaFilter.AUDIO])
    }

    @Test
    fun groupCalls_escludeAmbientaliESessioniLibere() {
        val records = listOf(
            sampleRecording(1, source = "SIM"),
            sampleRecording(2, source = "AMBIENT").copy(contactName = null, phoneNumber = null),
            sampleRecording(3, source = "AMBIENT").copy(liveGroupId = "live-1", liveTitle = "Colloquio"),
        )

        val groups = MessagesFilterEngine.groupCalls(records)

        assertEquals(1, groups.size)
        assertEquals(listOf(1L), groups.single().records.map { it.id })
    }

    @Test
    fun filterWhatsApp_ricercaTestoEContattoSiCombinanoColTipoMedia() {
        val messages = listOf(
            sampleMessage(1, body = "Ci vediamo alle 18 in officina"),
            sampleMessage(2, body = "Foto del turno", media = true, mediaKind = "IMAGE", mediaName = "turno.jpg"),
            sampleMessage(3, body = "Altro thread").copy(threadTitle = "Anna Officina", sender = "Anna"),
        )

        val byText = MessagesFilterEngine.filterWhatsApp(messages, WhatsAppMediaFilter.ALL, query = "officina")
        assertEquals(listOf(1L, 3L), byText.map { it.id })

        val byTextAndImage = MessagesFilterEngine.filterWhatsApp(
            messages,
            WhatsAppMediaFilter.IMAGE,
            query = "officina",
        )
        assertTrue(byTextAndImage.isEmpty())

        val mediaOnly = MessagesFilterEngine.filterWhatsApp(messages, WhatsAppMediaFilter.ALL, onlyMedia = true)
        assertEquals(listOf(2L), mediaOnly.map { it.id })

        val counted = MessagesFilterEngine.countWhatsApp(messages, query = "officina")
        assertEquals(2, counted[WhatsAppMediaFilter.ALL])
        assertEquals(2, counted[WhatsAppMediaFilter.TEXT])
    }

    @Test
    fun groupWhatsApp_ordinaPerRecentiVecchiEThreadPiuAttivi() {
        val firstThreadOld = sampleMessage(1, sentAtMs = 1_700_000_000_000L)
        val firstThreadNew = sampleMessage(2, sentAtMs = 1_700_000_900_000L)
        val secondThread = sampleMessage(3, sentAtMs = 1_700_000_500_000L).copy(
            threadKey = "wa:anna",
            threadTitle = "Anna Bianchi",
            sender = "Anna Bianchi",
        )

        val newest = MessagesFilterEngine.groupWhatsApp(
            listOf(firstThreadOld, firstThreadNew, secondThread),
            sort = WhatsAppSort.NEWEST,
        )
        assertEquals("Mario Rossi", newest.first().title)

        val oldest = MessagesFilterEngine.groupWhatsApp(
            listOf(firstThreadOld, firstThreadNew, secondThread),
            sort = WhatsAppSort.OLDEST,
        )
        assertEquals("Anna Bianchi", oldest.first().title)

        val busiest = MessagesFilterEngine.groupWhatsApp(
            listOf(firstThreadOld, firstThreadNew, secondThread),
            sort = WhatsAppSort.BUSIEST,
        )
        assertEquals("Mario Rossi", busiest.first().title)
        assertEquals(3, MessagesFilterEngine.countWhatsAppResults(busiest))
    }

    @Test
    fun filterWhatsApp_soloNonLettiSiCombinaConTipoMediaERicerca() {
        val messages = listOf(
            sampleMessage(1, body = "Turno in officina non letto"),
            sampleMessage(2, body = "Turno in officina gia' letto", readAtMs = 1_700_000_100_000L),
            sampleMessage(3, body = "Foto officina", media = true, mediaKind = "IMAGE", mediaName = "turno.jpg"),
            sampleMessage(4, body = "Foto letta", media = true, mediaKind = "IMAGE", mediaName = "letto.jpg", readAtMs = 1_700_000_200_000L),
            sampleMessage(5, kind = "SMS", body = "SMS non letto"),
        )

        val unread = MessagesFilterEngine.filterWhatsApp(messages, WhatsAppMediaFilter.ALL, onlyUnread = true)
        assertEquals(listOf(1L, 3L), unread.map { it.id })

        val unreadImages = MessagesFilterEngine.filterWhatsApp(
            messages,
            WhatsAppMediaFilter.IMAGE,
            onlyUnread = true,
        )
        assertEquals(listOf(3L), unreadImages.map { it.id })

        val unreadQuery = MessagesFilterEngine.filterWhatsApp(
            messages,
            WhatsAppMediaFilter.ALL,
            query = "officina",
            onlyUnread = true,
        )
        assertEquals(listOf(1L, 3L), unreadQuery.map { it.id })

        val allWithoutFilter = MessagesFilterEngine.filterWhatsApp(messages, WhatsAppMediaFilter.ALL)
        assertEquals(listOf(1L, 2L, 3L, 4L), allWithoutFilter.map { it.id })
    }

    @Test
    fun countUnread_contaSoloINonLettiWhatsAppDellaFinestraGiorno() {
        val dayStart = 1_700_000_000_000L
        val nextDay = dayStart + 24L * 60 * 60 * 1000
        val messages = listOf(
            sampleMessage(1, sentAtMs = dayStart + 1000L),
            sampleMessage(2, sentAtMs = dayStart + 2000L, readAtMs = dayStart + 5000L),
            sampleMessage(3, sentAtMs = dayStart + 3000L),
            sampleMessage(4, sentAtMs = nextDay + 1000L),
            sampleMessage(5, kind = "SMS", sentAtMs = dayStart + 1000L),
        )

        assertEquals(3, MessagesFilterEngine.countUnread(messages))
        assertEquals(2, MessagesFilterEngine.countUnread(messages, dayStart))
        assertEquals(0, MessagesFilterEngine.countUnread(emptyList()))
    }

    @Test
    fun groupWhatsApp_soloNonLettiToglieIThreadLetti() {
        val annaRead = sampleMessage(1, sentAtMs = 1_700_000_000_000L).copy(
            threadKey = "wa:anna",
            threadTitle = "Anna Bianchi",
            sender = "Anna Bianchi",
            readAtEpochMs = 1_700_000_100_000L,
        )
        val marioUnread = sampleMessage(2, sentAtMs = 1_700_000_500_000L)

        val unreadGroups = MessagesFilterEngine.groupWhatsApp(
            listOf(annaRead, marioUnread),
            onlyUnread = true,
        )

        assertEquals(1, unreadGroups.size)
        assertEquals("Mario Rossi", unreadGroups.single().title)
        assertEquals(2, MessagesFilterEngine.groupWhatsApp(listOf(annaRead, marioUnread)).size)
    }

    @Test
    fun messaggioLungoNonSiTroncaNelPercorsoTestoFiltrato() {
        val longBody = "Turno " + "x".repeat(5_000)
        val parsed = WhatsAppExportParser.parse(
            text = "12/03/24, 14:05 - Mario: $longBody",
            chatName = "Mario",
        )
        val body = parsed.messages.single().body
        assertEquals(longBody.length, body.length)

        val entity = sampleMessage(1, body = body)
        val filtered = MessagesFilterEngine.filterWhatsApp(listOf(entity), WhatsAppMediaFilter.ALL)
        assertEquals(longBody, filtered.single().body)
        val grouped = MessagesFilterEngine.groupWhatsApp(filtered).single()
        assertEquals(longBody, grouped.messages.single().body)
    }
}

