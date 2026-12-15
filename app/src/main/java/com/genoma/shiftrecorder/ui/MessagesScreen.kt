package com.genoma.shiftrecorder.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ForwardToInbox
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.data.vault.ContactLabels
import com.genoma.shiftrecorder.data.vault.MessageEntity
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Vista separata a due assi:
 * 1) Sezione top-level: Chiamate (RecordingEntity) vs WhatsApp (MessageEntity).
 * 2) Filtro tipo media per sezione con conteggi reali, stato vuoto esplicito e playback nel formato originale.
 */
@Composable
fun MessagesScreen(
    viewModel: ShiftViewModel,
    onBack: () -> Unit,
    dayStartMs: Long? = null,
    initialSection: MessagesSection? = null,
) {
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val allMessages by viewModel.messages.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val statusMessage by viewModel.message.collectAsStateWithLifecycle()

    val activeSection by viewModel.activeMessagesSection.collectAsStateWithLifecycle()
    val callFilter by viewModel.callMediaFilter.collectAsStateWithLifecycle()
    val waFilter by viewModel.whatsAppMediaFilter.collectAsStateWithLifecycle()
    val waQuery by viewModel.whatsAppQuery.collectAsStateWithLifecycle()
    val waOnlyMedia by viewModel.whatsAppOnlyMedia.collectAsStateWithLifecycle()
    val waOnlyUnread by viewModel.whatsAppOnlyUnread.collectAsStateWithLifecycle()
    val waSort by viewModel.whatsAppSort.collectAsStateWithLifecycle()
    val activePlayback by viewModel.activeMediaPlayback.collectAsStateWithLifecycle()
    val transcribedIds by viewModel.transcribedRecordingIds.collectAsStateWithLifecycle()

    var detailMessage by remember { mutableStateOf<MessageEntity?>(null) }

    LaunchedEffect(initialSection) {
        if (initialSection != null) {
            viewModel.selectMessagesSection(initialSection)
        }
    }

    val pickWhatsApp = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.importWhatsApp(uri)
    }

    // Una chiamata e' solo SIM o VoIP: ambient e sessioni libere hanno sezioni proprie.
    val partition = remember(recordings, dayStartMs) {
        MessagesFilterEngine.partitionRecordings(recordings, dayStartMs)
    }
    val callCounts = remember(partition) {
        MessagesFilterEngine.countCalls(partition.calls)
    }
    val unknownContact = stringResource(R.string.vault_unknown_contact)
    val callGroups = remember(partition, callFilter, unknownContact) {
        MessagesFilterEngine.groupCalls(partition.calls, callFilter, null, unknownContact)
    }
    val ambientRecords = remember(partition) {
        partition.ambient.sortedByDescending { it.startedAtEpochMs }
    }
    val liveRecords = remember(partition) {
        partition.live.sortedByDescending { it.startedAtEpochMs }
    }

    val waCounts = remember(allMessages, dayStartMs, waQuery, waOnlyMedia, waOnlyUnread) {
        MessagesFilterEngine.countWhatsApp(
            allMessages,
            dayStartMs,
            waQuery,
            waOnlyMedia,
            waOnlyUnread,
        )
    }
    val waGroups = remember(
        allMessages, waFilter, dayStartMs, unknownContact, waQuery, waOnlyMedia, waOnlyUnread, waSort,
    ) {
        MessagesFilterEngine.groupWhatsApp(
            messages = allMessages,
            filter = waFilter,
            dayStartMs = dayStartMs,
            unknown = unknownContact,
            query = waQuery,
            onlyMedia = waOnlyMedia,
            onlyUnread = waOnlyUnread,
            sort = waSort,
        )
    }
    val waResults = remember(waGroups) { MessagesFilterEngine.countWhatsAppResults(waGroups) }
    val waUnread = remember(allMessages, dayStartMs) {
        MessagesFilterEngine.countUnread(allMessages, dayStartMs)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("messages_screen"),
    ) {
        ScreenHeader(
            title = if (activeSection == MessagesSection.CALLS) "Chiamate" else "WhatsApp",
            subtitle = if (dayStartMs != null) stringResource(R.string.messages_day_subtitle) else null,
            onBack = onBack,
        )

        // Asse 1: Sezioni top-level Chiamate / WhatsApp (FilterChip >= 44 dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag("section_switcher"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = activeSection == MessagesSection.CALLS,
                onClick = { viewModel.selectMessagesSection(MessagesSection.CALLS) },
                leadingIcon = {
                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                label = {
                    Text(
                        text = stringResource(R.string.messages_calls_section, callCounts[CallMediaFilter.ALL] ?: 0),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("section_chip_calls"),
            )
            FilterChip(
                selected = activeSection == MessagesSection.WHATSAPP,
                onClick = { viewModel.selectMessagesSection(MessagesSection.WHATSAPP) },
                leadingIcon = {
                    Icon(Icons.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                label = {
                    Text(
                        text = "WhatsApp (${waCounts[WhatsAppMediaFilter.ALL] ?: 0})",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("section_chip_whatsapp"),
            )
        }

        // Asse 2: Filtri tipo media specifici per la sezione attiva
        if (activeSection == MessagesSection.CALLS) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("calls_media_filters"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val callFilters = listOf(
                    CallMediaFilter.ALL to "Tutti",
                    CallMediaFilter.AUDIO to "Audio",
                )
                callFilters.forEach { (filter, label) ->
                    val count = callCounts[filter] ?: 0
                    FilterChip(
                        selected = callFilter == filter,
                        onClick = { viewModel.selectCallMediaFilter(filter) },
                        label = {
                            Text(
                                text = "$label ($count)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("call_filter_${filter.key.lowercase(Locale.ROOT)}"),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("whatsapp_media_filters"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val waFilters = listOf(
                        WhatsAppMediaFilter.ALL to "Tutti",
                        WhatsAppMediaFilter.TEXT to "Testo",
                        WhatsAppMediaFilter.AUDIO to "Audio",
                        WhatsAppMediaFilter.VIDEO to "Video",
                        WhatsAppMediaFilter.IMAGE to "Immagini",
                        WhatsAppMediaFilter.DOCUMENT to "Documenti",
                    )
                    waFilters.forEach { (filter, label) ->
                        val count = waCounts[filter] ?: 0
                        FilterChip(
                            selected = waFilter == filter,
                            onClick = { viewModel.selectWhatsAppMediaFilter(filter) },
                            label = {
                                Text(
                                    text = "$label ($count)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("wa_filter_${filter.key.lowercase(Locale.ROOT)}"),
                        )
                    }
                }

                OutlinedTextField(
                    value = waQuery,
                    onValueChange = viewModel::setWhatsAppQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wa_search"),
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    label = { Text(stringResource(R.string.messages_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("whatsapp_extra_filters"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = waOnlyUnread,
                        onClick = { viewModel.setWhatsAppOnlyUnread(!waOnlyUnread) },
                        label = {
                            Text(
                                text = "${stringResource(R.string.messages_unread_only)} ($waUnread)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("wa_filter_unread_only"),
                    )
                    FilterChip(
                        selected = waOnlyMedia,
                        onClick = { viewModel.setWhatsAppOnlyMedia(!waOnlyMedia) },
                        label = { Text(stringResource(R.string.messages_media_only)) },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("wa_filter_media_only"),
                    )
                    val sorts = listOf(
                        WhatsAppSort.NEWEST to stringResource(R.string.messages_sort_newest),
                        WhatsAppSort.OLDEST to stringResource(R.string.messages_sort_oldest),
                        WhatsAppSort.BUSIEST to stringResource(R.string.messages_sort_busiest),
                    )
                    sorts.forEach { (sort, label) ->
                        FilterChip(
                            selected = waSort == sort,
                            onClick = { viewModel.setWhatsAppSort(sort) },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("wa_sort_${sort.key.lowercase(Locale.ROOT)}"),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.messages_results, waResults),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("wa_results_count"),
                )

                OutlinedButton(
                    onClick = { pickWhatsApp.launch(arrayOf("*/*")) },
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("import_whatsapp_btn"),
                ) {
                    Icon(Icons.Filled.ForwardToInbox, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.messages_import_whatsapp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Contenuto lista della sezione attiva
        if (activeSection == MessagesSection.CALLS) {
            if (callGroups.isEmpty() && ambientRecords.isEmpty() && liveRecords.isEmpty()) {
                EmptySectionState(
                    title = stringResource(R.string.messages_calls_empty_title),
                    hint = stringResource(R.string.messages_calls_empty_hint),
                    testTag = "calls_empty_state",
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("calls_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (callGroups.isNotEmpty()) {
                        item(key = "calls_section_header") {
                            SectionTitleRow(
                                title = stringResource(R.string.messages_calls_section, partition.calls.size),
                                testTag = "calls_section_header",
                            )
                        }
                        callGroups.forEach { group ->
                            item(key = "call_group_${group.key}") {
                                ContactGroupHeader(
                                    title = group.title,
                                    detail = group.number?.takeIf { it != group.title },
                                    count = group.records.size,
                                    plural = "chiamate",
                                    testTag = "call_group_${group.key}",
                                )
                            }
                            items(group.records, key = { "call_${it.id}" }) { record ->
                                CallRecordingItemRow(
                                    record = record,
                                    hasTranscript = record.id in transcribedIds,
                                    onPlay = { viewModel.openCallPlayback(record) },
                                )
                            }
                        }
                    }
                    if (ambientRecords.isNotEmpty()) {
                        item(key = "ambient_section_header") {
                            SectionTitleRow(
                                title = stringResource(R.string.messages_ambient_section, ambientRecords.size),
                                testTag = "ambient_section_header",
                            )
                        }
                        items(ambientRecords, key = { "ambient_${it.id}" }) { record ->
                            AudioOnlyRecordingRow(
                                record = record,
                                fallbackTitle = stringResource(R.string.messages_ambient_row_title),
                                testTag = "ambient_row_${record.id}",
                                onPlay = { viewModel.openCallPlayback(record) },
                                hasTranscript = record.id in transcribedIds,
                            )
                        }
                    }
                    if (liveRecords.isNotEmpty()) {
                        item(key = "live_section_header") {
                            SectionTitleRow(
                                title = stringResource(R.string.messages_live_section, liveRecords.size),
                                testTag = "live_section_header",
                            )
                        }
                        items(liveRecords, key = { "live_session_${it.id}" }) { record ->
                            AudioOnlyRecordingRow(
                                record = record,
                                fallbackTitle = stringResource(R.string.messages_live_row_title),
                                testTag = "live_row_${record.id}",
                                onPlay = { viewModel.openCallPlayback(record) },
                                hasTranscript = record.id in transcribedIds,
                            )
                        }
                    }
                }
            }
        } else {
            if (waGroups.isEmpty()) {
                val filtersActive =
                    waQuery.isNotBlank() || waOnlyMedia || waOnlyUnread || waFilter != WhatsAppMediaFilter.ALL
                val emptyTitle = when {
                    waOnlyUnread -> stringResource(R.string.messages_unread_empty_title)
                    filtersActive -> stringResource(R.string.messages_results, 0)
                    else -> when (waFilter) {
                        WhatsAppMediaFilter.ALL -> "Nessun messaggio WhatsApp importato"
                        WhatsAppMediaFilter.TEXT -> "Nessun messaggio di testo importato"
                        WhatsAppMediaFilter.AUDIO -> "Nessun audio importato"
                        WhatsAppMediaFilter.VIDEO -> "Nessun video importato"
                        WhatsAppMediaFilter.IMAGE -> "Nessuna immagine importata"
                        WhatsAppMediaFilter.DOCUMENT -> "Nessun documento importato"
                    }
                }
                val emptyHint = if (waOnlyUnread) {
                    stringResource(R.string.messages_unread_empty_hint)
                } else {
                    "Esporta una chat WhatsApp (con o senza media) e importala per consultarla e riprodurla nel formato originale."
                }
                EmptySectionState(
                    title = emptyTitle,
                    hint = emptyHint,
                    testTag = "whatsapp_empty_state",
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("whatsapp_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    waGroups.forEach { group ->
                        item(key = "wa_group_${group.key}") {
                            ContactGroupHeader(
                                title = group.title,
                                detail = null,
                                count = group.messages.size,
                                plural = "messaggi",
                                testTag = "wa_group_${group.key}",
                            )
                        }
                        items(group.messages, key = { "wa_${it.id}" }) { entry ->
                            WhatsAppItemRow(
                                entry = entry,
                                showUnreadBadge = !waOnlyUnread && entry.readAtEpochMs == null,
                                onOpenMedia = { viewModel.openMessagePlayback(entry) },
                                onOpenDetail = { detailMessage = entry },
                            )
                        }
                    }
                }
            }
        }
    }

    activePlayback?.let { req ->
        MediaPlayerSheet(
            request = req,
            onDismiss = { viewModel.closeMediaPlayback() },
        )
    }

    detailMessage?.let { entry ->
        MessageDetailSheet(
            entry = entry,
            onMarkRead = { viewModel.markMessageRead(entry.id) },
            onOpenMedia = {
                detailMessage = null
                viewModel.openMessagePlayback(entry)
            },
            onDismiss = { detailMessage = null },
        )
    }
}

@Composable
private fun ContactGroupHeader(
    title: String,
    detail: String?,
    count: Int,
    plural: String,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Text(
            text = "$count $plural",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionTitleRow(title: String, testTag: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .testTag(testTag),
    )
}

/** Riga di un audio che non e' una chiamata: data/ora, durata e peso, senza finta rubrica. */
@Composable
private fun AudioOnlyRecordingRow(
    record: RecordingEntity,
    fallbackTitle: String,
    testTag: String,
    onPlay: () -> Unit,
    hasTranscript: Boolean = false,
) {
    val fileExists = remember(record.filePath) {
        val f = File(record.filePath)
        f.exists() && f.canRead()
    }
    val title = listOfNotNull(record.liveTitle, record.contactName)
        .firstOrNull { it.isNotBlank() && !ContactLabels.isGeneric(it) }
        ?: fallbackTitle
    val noAudio = record.notes?.contains("Audio assente") == true
    val metaLine = listOfNotNull(
        formatDate(record.startedAtEpochMs),
        if (noAudio) "Audio assente" else null,
        formatDuration(record.durationMs),
        formatBytes(record.fileSizeBytes),
    ).joinToString(" · ")

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AudioFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (hasTranscript) TranscriptBadge()
                }
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (fileExists) {
                IconButton(
                    onClick = onPlay,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("play_${testTag}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Riproduci audio",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun CallRecordingItemRow(
    record: RecordingEntity,
    onPlay: () -> Unit,
    hasTranscript: Boolean = false,
) {
    val fileExists = remember(record.filePath) {
        val f = File(record.filePath)
        f.exists() && f.canRead()
    }
    // Nome, poi numero, poi il titolo della sessione: mai un'etichetta generica al posto del numero.
    val contactLabel = ContactLabels.display(
        contactName = record.contactName,
        phoneNumber = record.phoneNumber,
        fallbackTitle = record.liveTitle,
        unknown = stringResource(R.string.vault_unknown_contact),
    )
    val numberLine = record.phoneNumber
        ?.takeIf { it.isNotBlank() && !ContactLabels.isGeneric(it) && it != contactLabel }
    val noAudio = record.notes?.contains("Audio assente") == true
    val metaLine = listOfNotNull(
        formatDate(record.startedAtEpochMs),
        numberLine,
        if (noAudio) "Audio assente" else "Audio",
        formatDuration(record.durationMs),
        formatBytes(record.fileSizeBytes),
    ).joinToString(" · ")

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("call_row_${record.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (noAudio) Icons.Rounded.VolumeOff else Icons.Rounded.AudioFile,
                contentDescription = null,
                tint = if (noAudio) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = contactLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (hasTranscript) TranscriptBadge()
                }
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )            }
            // Niente bottone Play su un file che non ha suono: sarebbe una promessa falsa.
            if (fileExists && !noAudio) {
                IconButton(
                    onClick = onPlay,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("play_call_${record.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Riproduci audio chiamata",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun WhatsAppItemRow(
    entry: MessageEntity,
    showUnreadBadge: Boolean,
    onOpenMedia: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val kind = remember(entry.id, entry.mediaKind, entry.mediaMime, entry.mediaName, entry.mediaPath) {
        MessagesFilterEngine.classifyMessageKind(entry)
    }
    val fileExists = remember(entry.mediaPath) {
        val path = entry.mediaPath
        !path.isNullOrBlank() && File(path).let { it.exists() && it.canRead() }
    }

    val typeLabel = when (kind) {
        WhatsAppMediaFilter.TEXT -> "Testo"
        WhatsAppMediaFilter.AUDIO -> "Audio"
        WhatsAppMediaFilter.VIDEO -> "Video"
        WhatsAppMediaFilter.IMAGE -> "Immagine"
        WhatsAppMediaFilter.DOCUMENT -> "Documento"
        WhatsAppMediaFilter.ALL -> "Messaggio"
    }

    val icon = when (kind) {
        WhatsAppMediaFilter.AUDIO -> Icons.Rounded.AudioFile
        WhatsAppMediaFilter.VIDEO -> Icons.Rounded.VideoFile
        WhatsAppMediaFilter.IMAGE -> Icons.Rounded.Image
        WhatsAppMediaFilter.DOCUMENT -> Icons.Rounded.Description
        else -> Icons.Rounded.Chat
    }

    val headerTitle = buildString {
        // Contatto o gruppo, mai "WhatsApp": il sender si aggiunge solo se dice qualcosa in piu'.
        append(
            ContactLabels.display(
                contactName = entry.threadTitle,
                phoneNumber = null,
                fallbackTitle = null,
                unknown = stringResource(R.string.vault_unknown_contact),
            ),
        )
        val sender = entry.sender?.takeIf {
            it.isNotBlank() && !ContactLabels.isGeneric(it) && !it.equals(entry.threadTitle, ignoreCase = true)
        }
        if (sender != null) {
            append(" · ").append(sender)
        }
    }

    val metaLine = buildString {
        append(formatDate(entry.sentAtEpochMs))
        append(" · ").append(typeLabel)
        if (entry.mediaBytes > 0L) {
            append(" · ").append(formatBytes(entry.mediaBytes))
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (entry.outgoing) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        tonalElevation = if (entry.outgoing) 0.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenDetail() }
            .testTag("wa_row_${entry.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = headerTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showUnreadBadge) {
                    // Etichetta testuale: durante il filtro "non letti" non aggiunge rumore.
                    Text(
                        text = stringResource(R.string.messages_unread_badge),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("wa_unread_badge_${entry.id}"),
                    )
                }
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.body.isNotBlank()) {
                    Text(
                        text = entry.body,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val mediaLabel = entry.mediaName ?: entry.mediaPath?.substringAfterLast('/')
                if (mediaLabel != null) {
                    Text(
                        text = mediaLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (fileExists) {
                val isPlayable = kind == WhatsAppMediaFilter.AUDIO || kind == WhatsAppMediaFilter.VIDEO
                IconButton(
                    onClick = onOpenMedia,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("open_wa_media_${entry.id}"),
                ) {
                    Icon(
                        imageVector = if (isPlayable) Icons.Rounded.PlayArrow else Icons.Rounded.OpenInNew,
                        contentDescription = if (isPlayable) "Riproduci media" else "Apri media",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptySectionState(
    title: String,
    hint: String,
    testTag: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.Top,
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ScreenHeader(title: String, subtitle: String?, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.pin_onboarding_back),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun formatDate(ms: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(ms))

