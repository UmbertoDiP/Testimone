package com.genoma.shiftrecorder.ui

import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.ZoneId
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.data.vault.ArchiveNaming
import com.genoma.shiftrecorder.data.vault.ContactGroup
import com.genoma.shiftrecorder.data.vault.ContactLabels
import com.genoma.shiftrecorder.data.vault.FolderDao
import com.genoma.shiftrecorder.data.vault.FolderEntity
import com.genoma.shiftrecorder.data.vault.FoldersRepository
import com.genoma.shiftrecorder.data.vault.MessageEntity
import com.genoma.shiftrecorder.data.vault.ContactKey
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.RecordingGrouping
import com.kizitonwose.calendar.compose.HorizontalCalendar
import com.kizitonwose.calendar.compose.rememberCalendarState
import com.kizitonwose.calendar.core.CalendarDay
import com.kizitonwose.calendar.core.DayPosition
import com.kizitonwose.calendar.core.daysOfWeek
import com.kizitonwose.calendar.core.firstDayOfWeekFromLocale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

/**
 * Il registro: calendario -> giornata -> la voce di <contatto>.
 * Il PIN non serve qui: leggere ed esportare non richiede il turno.
 */
@Composable
fun VaultScreen(
    viewModel: ShiftViewModel,
    onOpenShift: () -> Unit,
    onOpenGuide: () -> Unit = {},
    onOpenLive: () -> Unit = {},
    onOpenFolders: () -> Unit = {},
    onOpenGroups: () -> Unit = {},
    onOpenDevices: () -> Unit = {},
    isDark: Boolean = true,
    onToggleTheme: () -> Unit = {},
    optionalMissing: List<String> = emptyList(),
    onRequestOptional: () -> Unit = {},
    completeness: List<CompletenessItem> = emptyList(),
    onOpenCompleteness: () -> Unit = {},
) {
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val transcribedIds by viewModel.transcribedRecordingIds.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val contactFolders by viewModel.contactFolders.collectAsStateWithLifecycle()
    val unknownLabel = stringResource(R.string.contact_unknown)

    var selectedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedContact by remember { mutableStateOf<ContactKey?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var archiveOpen by rememberSaveable { mutableStateOf(false) }
    var labelFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var folderFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var messagesOpen by rememberSaveable { mutableStateOf(false) }
    var messagesDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var messagesInitialSection by rememberSaveable { mutableStateOf(MessagesSection.CALLS) }

    // Un fascicolo archiviato non deve restare come filtro attivo: si torna a "Tutti".
    LaunchedEffect(folders, folderFilter) {
        if (folderFilter != null && folders.none { it.id == folderFilter }) folderFilter = null
    }

    val player = rememberTrackPlayer()
    val visible = remember(recordings, query, labelFilter, folderFilter, contactFolders) {
        val byQuery = if (query.isBlank()) recordings else RecordingGrouping.search(recordings, query)
        val byLabel = labelFilter?.let { label -> byQuery.filter { label in it.labelList } } ?: byQuery
        val target = folderFilter
        if (target == null) {
            byLabel
        } else {
            // Il predefinito raccoglie anche chi non e' ancora stato assegnato (null).
            byLabel.filter { record ->
                val key = contactKeyOf(RecordingGrouping.keyOf(record))
                val folderId = key?.let { contactFolders[it] }
                if (target == FolderDao.DEFAULT_FOLDER_ID) {
                    folderId == null || folderId == target
                } else {
                    folderId == target
                }
            }
        }
    }

    // Il tasto indietro torna alla schermata precedente del registro, non chiude l'app.
    BackHandler(enabled = selectedContact != null || selectedDay != null || archiveOpen || messagesOpen) {
        when {
            messagesOpen -> { messagesOpen = false; messagesDay = null }
            selectedContact != null -> selectedContact = null
            selectedDay != null -> selectedDay = null
            else -> archiveOpen = false
        }
    }

    val contact = selectedContact
    val day = selectedDay
    val contactFolderKey = contact?.let { contactKeyOf(it) }
    var contactFolderId by remember(contactFolderKey) { mutableStateOf<String?>(null) }
    LaunchedEffect(contactFolderKey, contactFolders) {
        contactFolderId = contactFolderKey?.let {
            viewModel.folderOfContact(it, FoldersRepository.KIND_PHONE)
        }
    }

    val whatsappCount = remember(messages) {
        MessagesFilterEngine.whatsAppMessagesOnly(messages).size
    }
    // La card "Chiamate" conta solo SIM e VoIP: l'ambient e le sessioni libere non sono telefonate.
    val callsCount = remember(recordings) {
        MessagesFilterEngine.countCalls(recordings)[CallMediaFilter.ALL] ?: 0
    }

    when {
        messagesOpen -> MessagesScreen(
            viewModel = viewModel,
            onBack = { messagesOpen = false; messagesDay = null },
            dayStartMs = messagesDay,
            initialSection = messagesInitialSection,
        )

        contact != null -> ContactVoices(
            contactKey = contact,
            recordings = RecordingGrouping.byContact(visible, unknownLabel)
                .firstOrNull { it.key == contact },
            player = player,
            transcribedIds = transcribedIds,
            onBack = { selectedContact = null },
            messages = messages.filter { message ->
                val title = contact.nameKey ?: contact.number
                title != null && message.threadTitle.equals(title, ignoreCase = true)
            },
            onOpenMessages = {
                messagesInitialSection = MessagesSection.WHATSAPP
                messagesOpen = true
                messagesDay = null
            },
            onExport = viewModel::buildArchive,
            onShare = viewModel::shareArchive,
            setLabel = viewModel::setLabel,
            folders = folders,
            folderId = contactFolderId,
            folderKey = contactFolderKey,
            onAssignFolder = { folderId ->
                val key = contactFolderKey
                if (key != null) {
                    if (folderId == null) {
                        viewModel.clearContactFolder(key, FoldersRepository.KIND_PHONE)
                    } else {
                        viewModel.assignContactToFolder(folderId, key, FoldersRepository.KIND_PHONE)
                    }
                    contactFolderId = folderId
                }
            },
        )

        day != null -> DayVoices(
            epochDay = day,
            recordings = RecordingGrouping.forDay(visible, day),
            messages = messages.filter { it.dayEpochLocal() == day },
            unknownLabel = unknownLabel,
            player = player,
            transcribedIds = transcribedIds,
            onBack = { selectedDay = null },
            onOpenContact = { selectedContact = it },
            onOpenMessages = {
                messagesInitialSection = MessagesSection.WHATSAPP
                messagesOpen = true
                messagesDay = LocalDate.ofEpochDay(day).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            },
            onExport = viewModel::buildArchive,
            onShare = viewModel::shareArchive,
        )

        archiveOpen -> ArchiveScreen(
            viewModel = viewModel,
            onBack = { archiveOpen = false },
            onOpenFolders = onOpenFolders,
        )

        else -> CalendarHome(
            viewModel = viewModel,
            recordings = visible,
            allCount = callsCount,
            vaultCount = recordings.size,
            whatsappCount = whatsappCount,
            query = query,
            onQueryChange = { query = it },
            player = player,
            onOpenDay = { selectedDay = it },
            onOpenShift = onOpenShift,
            onOpenContact = { selectedContact = it },
            onOpenArchive = { archiveOpen = true },
            onOpenGuide = onOpenGuide,
            onOpenLive = onOpenLive,
            onOpenGroups = onOpenGroups,
            onOpenDevices = onOpenDevices,
            onOpenCalls = {
                messagesInitialSection = MessagesSection.CALLS
                viewModel.selectMessagesSection(MessagesSection.CALLS)
                messagesOpen = true
                messagesDay = null
            },
            onOpenWhatsApp = {
                messagesInitialSection = MessagesSection.WHATSAPP
                viewModel.selectMessagesSection(MessagesSection.WHATSAPP)
                messagesOpen = true
                messagesDay = null
            },
            labelFilter = labelFilter,
            onLabelFilter = { labelFilter = it },
            folders = folders,
            folderFilter = folderFilter,
            onFolderFilter = { folderFilter = it },
            isDark = isDark,
            onToggleTheme = onToggleTheme,
            optionalMissing = optionalMissing,
            onRequestOptional = onRequestOptional,
            completeness = completeness,
            onOpenCompleteness = onOpenCompleteness,
        )
    }
}

// ---------------------------------------------------------------- CALENDARIO

@Composable
private fun CalendarHome(
    viewModel: ShiftViewModel,
    recordings: List<RecordingEntity>,
    allCount: Int,
    vaultCount: Int,
    whatsappCount: Int,
    query: String,
    onQueryChange: (String) -> Unit,
    player: TrackPlayerState,
    onOpenDay: (Long) -> Unit,
    onOpenShift: () -> Unit,
    onOpenContact: (ContactKey) -> Unit,
    onOpenArchive: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenLive: () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    labelFilter: String?,
    onLabelFilter: (String?) -> Unit,
    folders: List<FolderEntity>,
    folderFilter: String?,
    onFolderFilter: (String?) -> Unit,
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    optionalMissing: List<String>,
    onRequestOptional: () -> Unit,
    completeness: List<CompletenessItem>,
    onOpenCompleteness: () -> Unit,
) {
    val unknownLabel = stringResource(R.string.contact_unknown)
    val counts = remember(recordings) { RecordingGrouping.countsByDay(recordings) }
    val labelCounts = remember(recordings) {
        recordings.flatMap { it.labelList }.groupingBy { it }.eachCount().toList()
            .sortedByDescending { it.second }
    }
    val today = LocalDate.now()
    val firstDay = remember { firstDayOfWeekFromLocale() }
    val weekDays = remember { daysOfWeek(firstDay) }
    val monthsBack = 24
    val startMonth = remember { YearMonth.now().minusMonths(monthsBack.toLong()) }
    val endMonth = remember { YearMonth.now().plusMonths(12) }
    val state = rememberCalendarState(
        startMonth = startMonth,
        endMonth = endMonth,
        firstVisibleMonth = today.let { YearMonth.of(it.year, it.month) },
        firstDayOfWeek = firstDay,
    )
    val scope = rememberCoroutineScope()
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var rangeExportOpen by rememberSaveable { mutableStateOf(false) }
    var focusedEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val visibleMonth = state.firstVisibleMonth.yearMonth

    val todayRecords = remember(recordings) {
        RecordingGrouping.forDay(recordings, today.toEpochDay())
    }
    val todayContacts = remember(todayRecords) {
        RecordingGrouping.byContact(todayRecords, unknownLabel)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
            .testTag("calendar_home"),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            // Titolo su una riga, azioni su una riga sotto: a 360 dp stare in fila lo spezzava.
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.calendar_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                        )
                        Text(
                            text = stringResource(R.string.calendar_summary_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    OutlinedButton(onClick = onOpenShift, modifier = Modifier.testTag("open_shift")) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.tab_shift))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = {
                            viewModel.clearRangeExport()
                            rangeExportOpen = true
                        },
                        modifier = Modifier.testTag("calendar_download_zip"),
                    ) {
                        Icon(
                            Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.calendar_export_cd),
                        )
                    }
                    IconButton(onClick = onOpenGuide) {
                        Icon(Icons.Rounded.HelpOutline, contentDescription = stringResource(R.string.guide_one_title))
                    }
                    IconButton(onClick = onOpenWhatsApp) {
                        Icon(Icons.Rounded.Email, contentDescription = stringResource(R.string.messages_title))
                    }
                    IconButton(onClick = onOpenArchive, modifier = Modifier.testTag("open_archive")) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = stringResource(R.string.archive_title))
                    }
                    IconButton(onClick = { searchOpen = !searchOpen }) {
                        Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.calendar_search))
                    }
                    IconButton(onClick = onToggleTheme) {
                        Icon(
                            if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = stringResource(if (isDark) R.string.theme_light else R.string.theme_dark),
                        )
                    }
                }
            }
        }

        // Divisione visibile anche in home: card Chiamate e card WhatsApp con conteggi reali
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ChannelSummaryCard(
                    title = "Chiamate",
                    count = allCount,
                    subtitle = "Audio originali",
                    icon = Icons.Rounded.Call,
                    testTag = "open_calls",
                    onClick = onOpenCalls,
                    modifier = Modifier.weight(1f),
                )
                ChannelSummaryCard(
                    title = "WhatsApp",
                    count = whatsappCount,
                    subtitle = "Testo e media",
                    icon = Icons.Rounded.Chat,
                    testTag = "open_whatsapp",
                    onClick = onOpenWhatsApp,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item { LiveEntryCard(onOpen = onOpenLive) }

        item {
            EntryCard(
                title = "Gruppi",
                hint = "Lavoro, famiglia, amici: proposte locali con conferma una tantum",
                icon = Icons.Rounded.Group,
                testTag = "open_groups",
                onClick = onOpenGroups,
            )
        }

        item {
            EntryCard(
                title = "Dispositivi",
                hint = "Fino a 3 attivi: revoca e cancellazione account",
                icon = Icons.Rounded.Devices,
                testTag = "open_devices",
                onClick = onOpenDevices,
            )
        }

        // Avviso permanente: finche' manca un flusso, il Testimone non salva tutto.
        item { CompletenessBanner(completeness, onOpenCompleteness) }

        if (searchOpen || query.isNotBlank()) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.search_hint)) },
                )
            }
        }

        if (folders.size >= 2) {
            item {
                // Filtro reversibile: cambia solo cosa si guarda, non sposta nessuna voce.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("folder_filters"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = folderFilter == null,
                        onClick = { onFolderFilter(null) },
                        label = { Text(stringResource(R.string.folders_filter_all)) },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    )
                    folders.forEach { folder ->
                        val selected = folderFilter == folder.id
                        FilterChip(
                            selected = selected,
                            onClick = { onFolderFilter(if (selected) null else folder.id) },
                            leadingIcon = {
                                Box(
                                    Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(folderColor(folder.colorIndex)),
                                )
                            },
                            label = {
                                Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        )
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { scope.launch { state.animateScrollToMonth(visibleMonth.minusMonths(1)) } }) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = stringResource(R.string.calendar_prev_month))
                }
                Text(
                    text = monthLabel(visibleMonth),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = { scope.launch { state.animateScrollToMonth(visibleMonth.plusMonths(1)) } }) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = stringResource(R.string.calendar_next_month))
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth()) {
                weekDays.forEach { day ->
                    Text(
                        text = day.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                HorizontalCalendar(
                    state = state,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    dayContent = { calendarDay ->
                        DayCell(
                            day = calendarDay,
                            count = counts[calendarDay.date.toEpochDay()] ?: 0,
                            isToday = calendarDay.date == today,
                            onClick = {
                                focusedEpochDay = calendarDay.date.toEpochDay()
                                onOpenDay(calendarDay.date.toEpochDay())
                            },
                        )
                    },
                )
            }
        }

        if (labelCounts.isNotEmpty()) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { onLabelFilter(null) },
                        label = { Text(stringResource(R.string.selection_all)) },
                    )
                    labelCounts.take(4).forEach { (label, count) ->
                        AssistChip(
                            onClick = { onLabelFilter(if (labelFilter == label) null else label) },
                            label = { Text("$label · $count") },
                        )
                    }
                }
            }
        }

        item {
            val dayGroup = todayContacts
            SectionTitle(
                title = stringResource(R.string.calendar_today),
                trailing = if (todayRecords.isEmpty()) null else stringResource(
                    R.string.calendar_month_summary,
                    todayRecords.size,
                    formatDuration(RecordingGrouping.totalDuration(todayRecords)),
                ),
            )
            if (dayGroup.isEmpty()) {
                EmptyCard(stringResource(R.string.calendar_today_empty), stringResource(R.string.calendar_empty_hint))
            }
        }

        items(todayContacts, key = { it.key.hashCode() }) { group ->
            ContactSummaryRow(group = group, onClick = { onOpenContact(group.key) })
        }

        if (vaultCount == 0) {
            item { EmptyCard(stringResource(R.string.calendar_first_title), stringResource(R.string.calendar_first_body)) }
        }

        item {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenShift, modifier = Modifier.fillMaxWidth().testTag("open_shift_bottom")) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.calendar_open_shift))
            }
        }
    }

    if (rangeExportOpen) {
        CalendarExportSheet(
            viewModel = viewModel,
            selectedDate = LocalDate.ofEpochDay(focusedEpochDay),
            visibleMonth = visibleMonth,
            firstDayOfWeek = firstDay,
            onDismiss = {
                viewModel.clearRangeExport()
                rangeExportOpen = false
            },
        )
    }
}

@Composable
private fun ChannelSummaryCard(
    title: String,
    count: Int,
    subtitle: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 76.dp)
            .testTag(testTag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DayCell(
    day: CalendarDay,
    count: Int,
    isToday: Boolean,
    onClick: () -> Unit,
) {
    val inMonth = day.position == DayPosition.MonthDate
    val bg = when {
        isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        else -> Color.Transparent
    }
    Column(
        modifier = Modifier
            .padding(2.dp)
            .fillMaxWidth()
            .aspectRatio(0.92f)
            .clip(CircleShape)
            .background(bg)
            .clickable(enabled = inMonth, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = day.date.dayOfMonth.toString(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
            color = when {
                !inMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                isToday -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
        if (count > 0 && inMonth) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(count.coerceAtMost(3)) {
                    Box(
                        Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ GIORNATA

@Composable
private fun DayVoices(
    epochDay: Long,
    recordings: List<RecordingEntity>,
    messages: List<MessageEntity>,
    unknownLabel: String,
    player: TrackPlayerState,
    onBack: () -> Unit,
    onOpenContact: (ContactKey) -> Unit,
    onOpenMessages: () -> Unit,
    onExport: suspend (List<RecordingEntity>, String, Boolean, Boolean, Boolean, Boolean) -> File?,
    onShare: (File, String) -> Boolean,
    transcribedIds: Set<Long> = emptySet(),
) {
    val groups = remember(recordings) { RecordingGrouping.byContact(recordings, unknownLabel) }
    var selection by remember(recordings) { mutableStateOf(emptySet<Long>()) }
    var exportTarget by remember { mutableStateOf<List<RecordingEntity>?>(null) }
    val date = LocalDate.ofEpochDay(epochDay)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
            .testTag("day_screen"),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BackHeader(
                title = stringResource(R.string.day_title),
                subtitle = dayLabel(date),
                onBack = onBack,
            )
        }
        item {
            Text(
                text = stringResource(
                    R.string.day_summary,
                    recordings.size,
                    formatDuration(RecordingGrouping.totalDuration(recordings)),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (recordings.isEmpty()) {
            item { EmptyCard(stringResource(R.string.day_empty), stringResource(R.string.calendar_empty_hint)) }
        }
        items(groups, key = { it.key.hashCode() }) { group ->
            ContactBlock(
                group = group,
                selection = selection,
                onToggle = { record ->
                    selection = if (record.id in selection) selection - record.id else selection + record.id
                },
                onOpenContact = { onOpenContact(group.key) },
                player = player,
                transcribedIds = transcribedIds,
            )
        }
        if (messages.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.messages_title), messages.size.toString()) }
            items(messages.groupBy { it.threadKey }.entries.toList(), key = { "msg-${it.key}" }) { entry ->
                val last = entry.value.maxByOrNull { it.sentAtEpochMs }
                MessageSummaryRow(
                    title = last?.threadTitle ?: entry.key,
                    subtitle = "${entry.value.size} · ${formatDateTime(last?.sentAtEpochMs ?: 0L)}",
                    onClick = onOpenMessages,
                )
            }
        }
        if (recordings.isNotEmpty()) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { selection = recordings.map { it.id }.toSet() },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.selection_all)) }
                    OutlinedButton(
                        onClick = { selection = emptySet() },
                        modifier = Modifier.weight(1f),
                        enabled = selection.isNotEmpty(),
                    ) { Text(stringResource(R.string.selection_clear)) }
                }
            }
            item {
                Button(
                    onClick = {
                        exportTarget = if (selection.isEmpty()) recordings
                        else recordings.filter { it.id in selection }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = player.current == null,
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (selection.isEmpty()) stringResource(R.string.contact_export)
                        else stringResource(R.string.selection_count, selection.size),
                    )
                }
            }
        }
        if (player.current != null) {
            item { PlayerBar(player) }
        }
    }

    exportTarget?.let { records ->
        ExportSheet(
            records = records,
            baseName = when {
                selection.isNotEmpty() -> ArchiveNaming.forSelection(records.size, stamp())
                else -> ArchiveNaming.forDay(epochDay)
            },
            onExport = onExport,
            onShare = onShare,
            onDismiss = { exportTarget = null },
        )
    }
}

// ------------------------------------------------------------------ CONTATTO

@Composable
private fun ContactVoices(
    contactKey: ContactKey,
    recordings: ContactGroup?,
    messages: List<MessageEntity>,
    onOpenMessages: () -> Unit,
    player: TrackPlayerState,
    onBack: () -> Unit,
    onExport: suspend (List<RecordingEntity>, String, Boolean, Boolean, Boolean, Boolean) -> File?,
    onShare: (File, String) -> Boolean,
    setLabel: suspend (Long, String, Boolean) -> Boolean,
    folders: List<FolderEntity>,
    folderId: String?,
    folderKey: String?,
    onAssignFolder: (String?) -> Unit,
    transcribedIds: Set<Long> = emptySet(),
) {
    var exportTarget by remember { mutableStateOf<List<RecordingEntity>?>(null) }
    var labelTarget by remember { mutableStateOf<RecordingEntity?>(null) }
    var folderSheetOpen by remember { mutableStateOf(false) }
    val items = recordings?.recordings.orEmpty()
    val scope = rememberCoroutineScope()
    val title = recordings?.displayName ?: contactKey.number ?: stringResource(R.string.contact_unknown)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            BackHeader(
                title = stringResource(R.string.contact_title, title),
                subtitle = stringResource(
                    R.string.contact_summary,
                    items.size,
                    formatDuration(RecordingGrouping.totalDuration(items)),
                ),
                onBack = onBack,
            )
        }
        if (folderKey != null) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.folders_contact_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                folders.firstOrNull { it.id == folderId }?.name
                                    ?: stringResource(R.string.folders_default_name),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        TextButton(onClick = { folderSheetOpen = true }) {
                            Text(stringResource(R.string.folders_contact_change))
                        }
                    }
                }
            }
        }
        if (items.isEmpty()) {
            item { EmptyCard(stringResource(R.string.day_empty), stringResource(R.string.calendar_empty_hint)) }
        }
        items(items, key = { it.id }) { record ->
            Column {
                RecordingRow(
                    record = record,
                    showDate = true,
                    selected = null,
                    player = player,
                    onToggle = null,
                    hasTranscript = record.id in transcribedIds,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (record.labelList.isEmpty()) {
                        Text(
                            stringResource(R.string.labels_none),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        record.labelList.forEach { label ->
                            AssistChip(
                                onClick = { labelTarget = record },
                                label = { Text(label) },
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { labelTarget = record }) {
                        Text(stringResource(R.string.labels_action))
                    }
                }
            }
        }
        if (messages.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.messages_title), messages.size.toString()) }
            item {
                MessageSummaryRow(
                    title = messages.first().threadTitle,
                    subtitle = "${messages.size} · ${formatDateTime(messages.maxOf { it.sentAtEpochMs })}",
                    onClick = onOpenMessages,
                )
            }
        }
        if (items.isNotEmpty()) {
            item {
                Button(
                    onClick = { exportTarget = items },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = player.current == null,
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.contact_export))
                }
            }
        }
        if (player.current != null) {
            item { PlayerBar(player) }
        }
    }

    exportTarget?.let { records ->
        ExportSheet(
            records = records,
            baseName = ArchiveNaming.forContact(title),
            onExport = onExport,
            onShare = onShare,
            onDismiss = { exportTarget = null },
        )
    }

    labelTarget?.let { record ->
        LabelSheet(
            record = record,
            onToggle = { label, enabled ->
                scope.launch { setLabel(record.id, label, enabled) }
            },
            onDismiss = { labelTarget = null },
        )
    }

    if (folderSheetOpen && folderKey != null) {
        FolderPickerSheet(
            folders = folders,
            selectedId = folderId,
            onPick = { id ->
                onAssignFolder(id)
                folderSheetOpen = false
            },
            onDismiss = { folderSheetOpen = false },
        )
    }
}

/**
 * Scelta del fascicolo dal contatto: la prima voce e' il predefinito (null = "Lavoro principale"),
 * cosi' togliere un contatto da un fascicolo e' un tocco solo.
 */
@Composable
private fun FolderPickerSheet(
    folders: List<FolderEntity>,
    selectedId: String?,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    GenomaSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(R.string.folders_pick_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            FolderPickRow(
                name = stringResource(R.string.folders_default_name),
                colorIndex = 1,
                selected = selectedId == null,
                onClick = { onPick(null) },
            )
            folders.forEach { folder ->
                FolderPickRow(
                    name = folder.name,
                    colorIndex = folder.colorIndex,
                    selected = folder.id == selectedId,
                    onClick = { onPick(folder.id) },
                )
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.folders_cancel))
            }
        }
    }
}

@Composable
private fun FolderPickRow(
    name: String,
    colorIndex: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(folderColor(colorIndex)),
        )
        Text(
            name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (selected) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

// -------------------------------------------------------------------- PEZZI

@Composable
private fun ContactBlock(
    group: ContactGroup,
    selection: Set<Long>,
    onToggle: (RecordingEntity) -> Unit,
    onOpenContact: () -> Unit,
    player: TrackPlayerState,
    transcribedIds: Set<Long> = emptySet(),
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable(onClick = onOpenContact)) {
                    Text(
                        text = group.displayName ?: stringResource(R.string.contact_unknown),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${group.count} · ${formatDuration(group.totalDurationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            group.recordings.forEach { record ->
                RecordingRow(
                    record = record,
                    showDate = false,
                    selected = record.id in selection,
                    player = player,
                    onToggle = { onToggle(record) },
                    hasTranscript = record.id in transcribedIds,
                )
            }
        }
    }
}

@Composable
private fun ContactSummaryRow(group: ContactGroup, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = group.displayName ?: stringResource(R.string.contact_unknown),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.day_contact_row, group.count, formatDuration(group.totalDurationMs)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RecordingRow(
    record: RecordingEntity,
    showDate: Boolean,
    selected: Boolean?,
    player: TrackPlayerState,
    onToggle: (() -> Unit)?,
    hasTranscript: Boolean = false,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (onToggle != null) {
            IconButton(onClick = onToggle, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = if (selected == true) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = stringResource(R.string.selection_toggle),
                    tint = if (selected == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = if (showDate) "${shortDate(record.startedAtEpochMs)} · ${timeLabel(record.startedAtEpochMs)}"
                else timeLabel(record.startedAtEpochMs),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "${formatDuration(record.durationMs)} · ${record.sha256.take(8)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Segno discreto, sulla stessa riga: la lista non si allarga di un pixel.
                if (hasTranscript) TranscriptBadge()
            }
        }
        IconButton(onClick = { player.toggle(record) }) {
            Icon(
                imageVector = if (player.current?.id == record.id && player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(R.string.contact_play),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun PlayerBar(player: TrackPlayerState) {
    val record = player.current ?: return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = ContactLabels.displayWithNumber(
                    contactName = record.contactName,
                    phoneNumber = record.phoneNumber,
                    fallbackTitle = record.liveTitle,
                    unknown = stringResource(R.string.vault_unknown_contact),
                ),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatDuration(player.positionMs),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                )
                Slider(
                    value = player.progressFraction,
                    onValueChange = { player.seekTo(it) },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text(
                    text = formatDuration(record.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun BackHeader(title: String, subtitle: String?, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.Rounded.ArrowBack, contentDescription = stringResource(R.string.day_back))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, trailing: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(
                trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyCard(title: String, body: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// --------------------------------------------------------------- PORTA CON TE

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExportSheet(
    records: List<RecordingEntity>,
    baseName: String,
    onExport: suspend (List<RecordingEntity>, String, Boolean, Boolean, Boolean, Boolean) -> File?,
    onShare: (File, String) -> Boolean,
    onDismiss: () -> Unit,
) {
    var audio by rememberSaveable { mutableStateOf(true) }
    var csv by rememberSaveable { mutableStateOf(true) }
    var json by rememberSaveable { mutableStateOf(true) }
    var manifest by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var archive by remember { mutableStateOf<File?>(null) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.export_title)

    GenomaSheet(onDismiss = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.export_content_title) + ": " + stringResource(R.string.selection_count, records.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ToggleRow(stringResource(R.string.export_include_audio), audio) { audio = it }
            ToggleRow(stringResource(R.string.export_include_csv), csv) { csv = it }
            ToggleRow(stringResource(R.string.export_include_json), json) { json = it }
            ToggleRow(stringResource(R.string.export_include_manifest), manifest) { manifest = it }

            if (failed) {
                Text(stringResource(R.string.export_empty), color = MaterialTheme.colorScheme.error)
            }

            val current = archive
            if (current == null) {
                Button(
                    onClick = {
                        busy = true
                        scope.launch {
                            val file = onExport(records, baseName, audio, csv, json, manifest)
                            archive = file
                            failed = file == null
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                ) { Text(stringResource(R.string.export_create)) }
            } else {
                Text(
                    text = stringResource(R.string.export_ready, current.name, formatBytes(current.length())),
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(
                    onClick = { onShare(current, title) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.export_share))
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.export_cancel))
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ------------------------------------------------------------------- PLAYER

@Composable
private fun rememberTrackPlayer(): TrackPlayerState {
    val state = remember { TrackPlayerState() }
    DisposableEffect(Unit) { onDispose { state.release() } }
    LaunchedEffect(state.playing) {
        while (state.playing) {
            state.refresh()
            delay(250)
        }
    }
    return state
}

class TrackPlayerState {
    private var player: MediaPlayer? = null

    var current by mutableStateOf<RecordingEntity?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set

    val progressFraction: Float
        get() {
            val total = current?.durationMs ?: 0L
            return if (total <= 0L) 0f else (positionMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }

    fun toggle(record: RecordingEntity) {
        if (current?.id == record.id) {
            if (playing) player?.pause() else player?.start()
            playing = !playing
            return
        }
        release()
        val file = File(record.filePath)
        if (!file.exists()) return
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                start()
            }
            current = record
            playing = true
            positionMs = 0L
        }.onFailure { release() }
    }

    fun seekTo(fraction: Float) {
        val total = current?.durationMs ?: return
        val target = (total * fraction.coerceIn(0f, 1f)).toLong()
        player?.seekTo(target.toInt())
        positionMs = target
    }

    fun refresh() {
        val mp = player ?: return
        runCatching {
            positionMs = mp.currentPosition.toLong()
            if (!mp.isPlaying) playing = false
        }
    }

    fun release() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        current = null
        playing = false
        positionMs = 0L
    }
}

// ------------------------------------------------------- SCARICO PER PERIODO

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CalendarExportSheet(
    viewModel: ShiftViewModel,
    selectedDate: LocalDate,
    visibleMonth: YearMonth,
    firstDayOfWeek: DayOfWeek,
    onDismiss: () -> Unit,
) {
    val zone = remember { ZoneId.systemDefault() }
    var preset by rememberSaveable { mutableStateOf(CalendarExportPreset.MONTH) }
    var customStartMonth by rememberSaveable { mutableIntStateOf(visibleMonth.monthValue) }
    var customStartYear by rememberSaveable { mutableIntStateOf(visibleMonth.year) }
    var customEndMonth by rememberSaveable { mutableIntStateOf(visibleMonth.monthValue) }
    var customEndYear by rememberSaveable { mutableIntStateOf(visibleMonth.year) }
    var overFiveYearsConfirmed by rememberSaveable { mutableStateOf(false) }

    val busy by viewModel.rangeExportBusy.collectAsStateWithLifecycle()
    val exportFile by viewModel.rangeExportFile.collectAsStateWithLifecycle()
    val exportError by viewModel.rangeExportError.collectAsStateWithLifecycle()

    val locale = Locale.getDefault()
    val bounds = remember(
        preset,
        selectedDate,
        visibleMonth,
        firstDayOfWeek,
        customStartMonth,
        customStartYear,
        customEndMonth,
        customEndYear,
    ) {
        computeCalendarRange(
            preset = preset,
            selectedDate = selectedDate,
            visibleMonth = visibleMonth,
            firstDayOfWeek = firstDayOfWeek,
            customStart = YearMonth.of(customStartYear, customStartMonth),
            customEnd = YearMonth.of(customEndYear, customEndMonth),
            zone = zone,
            locale = locale,
        )
    }

    var preview by remember { mutableStateOf(RangeExportPreview(0, 0, 0, 0L)) }
    LaunchedEffect(bounds.fromMs, bounds.toMs, bounds.isValid) {
        overFiveYearsConfirmed = false
        viewModel.clearRangeExport()
        preview = if (bounds.isValid) {
            viewModel.previewRange(bounds.fromMs, bounds.toMs)
        } else {
            RangeExportPreview(0, 0, 0, 0L)
        }
    }

    val sheetTitle = stringResource(R.string.calendar_export_sheet_title)
    val availableYears = remember {
        val nowYear = LocalDate.now().year
        ((nowYear - 10)..(nowYear + 1)).toList()
    }

    GenomaSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(sheetTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = stringResource(R.string.calendar_export_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val presets = listOf(
                CalendarExportPreset.DAY to R.string.calendar_export_preset_day,
                CalendarExportPreset.WEEK to R.string.calendar_export_preset_week,
                CalendarExportPreset.MONTH to R.string.calendar_export_preset_month,
                CalendarExportPreset.YEAR to R.string.calendar_export_preset_year,
                CalendarExportPreset.CUSTOM to R.string.calendar_export_preset_custom,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { (item, labelRes) ->
                    val selected = preset == item
                    FilterChip(
                        selected = selected,
                        onClick = { preset = item },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .selectable(selected = selected, role = Role.RadioButton) { preset = item },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }

            if (preset == CalendarExportPreset.CUSTOM) {
                MonthYearPickerRow(
                    title = stringResource(R.string.calendar_export_from_label),
                    month = customStartMonth,
                    year = customStartYear,
                    years = availableYears,
                    onMonthChange = { customStartMonth = it },
                    onYearChange = { customStartYear = it },
                )
                MonthYearPickerRow(
                    title = stringResource(R.string.calendar_export_to_label),
                    month = customEndMonth,
                    year = customEndYear,
                    years = availableYears,
                    onMonthChange = { customEndMonth = it },
                    onYearChange = { customEndYear = it },
                )
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = bounds.humanLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!bounds.isValid) {
                        Text(
                            text = stringResource(R.string.calendar_export_inverted_range),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else if (preview.isEmpty) {
                        Text(
                            text = stringResource(R.string.calendar_export_empty_range),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.calendar_export_summary_recordings, preview.recordingCount),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = stringResource(
                                R.string.calendar_export_summary_messages,
                                preview.messageCount,
                                preview.mediaCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = stringResource(
                                R.string.calendar_export_summary_size,
                                formatBytes(preview.estimatedBytes),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = stringResource(R.string.calendar_export_summary_manifest),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (bounds.isValid && bounds.exceedsFiveYears && !overFiveYearsConfirmed) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = stringResource(R.string.calendar_export_over_5y_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        Text(
                            text = stringResource(R.string.calendar_export_over_5y_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        OutlinedButton(
                            onClick = { overFiveYearsConfirmed = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Text(stringResource(R.string.calendar_export_over_5y_confirm))
                        }
                    }
                }
            }

            if (busy) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = stringResource(R.string.calendar_export_progress),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            exportError?.let { code ->
                Text(
                    text = if (code == "EMPTY_RANGE") {
                        stringResource(R.string.calendar_export_empty_range)
                    } else {
                        stringResource(R.string.calendar_export_error)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            val readyFile = exportFile
            if (readyFile == null) {
                val canCreate = bounds.isValid &&
                    !preview.isEmpty &&
                    !busy &&
                    (!bounds.exceedsFiveYears || overFiveYearsConfirmed)
                Button(
                    onClick = { viewModel.exportRange(preset, bounds.fromMs, bounds.toMs) },
                    enabled = canCreate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("confirm_calendar_export"),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.export_create))
                }
            } else {
                Text(
                    text = stringResource(R.string.export_ready, readyFile.name, formatBytes(readyFile.length())),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
                Button(
                    onClick = { viewModel.shareArchive(readyFile, sheetTitle) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("share_calendar_export"),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.export_share))
                }
                // T-211: seconda strada, esplicita. Il file resta anche dopo la disinstallazione.
                val ctx = LocalContext.current
                OutlinedButton(
                    onClick = {
                        val res = viewModel.saveToDownloads(readyFile, readyFile.name, "application/zip")
                        val msg = if (res.ok) {
                            ctx.getString(R.string.save_done_downloads, res.name)
                        } else {
                            ctx.getString(R.string.save_failed)
                        }
                        Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("save_calendar_export"),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.save_to_downloads))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.export_cancel))
                }
            }
        }
    }
}

@Composable
private fun MonthYearPickerRow(
    title: String,
    month: Int,
    year: Int,
    years: List<Int>,
    onMonthChange: (Int) -> Unit,
    onYearChange: (Int) -> Unit,
) {
    var monthMenuOpen by remember { mutableStateOf(false) }
    var yearMenuOpen by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    val monthName = remember(month, locale) {
        java.time.Month.of(month).getDisplayName(TextStyle.FULL, locale)
            .replaceFirstChar { it.uppercase(locale) }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.width(36.dp),
        )
        Box(Modifier.weight(1f)) {
            OutlinedButton(
                onClick = { monthMenuOpen = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(monthName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = monthMenuOpen, onDismissRequest = { monthMenuOpen = false }) {
                (1..12).forEach { m ->
                    val label = java.time.Month.of(m).getDisplayName(TextStyle.FULL, locale)
                        .replaceFirstChar { it.uppercase(locale) }
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            onMonthChange(m)
                            monthMenuOpen = false
                        },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    )
                }
            }
        }
        Box(Modifier.width(110.dp)) {
            OutlinedButton(
                onClick = { yearMenuOpen = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(year.toString())
            }
            DropdownMenu(expanded = yearMenuOpen, onDismissRequest = { yearMenuOpen = false }) {
                years.forEach { y ->
                    DropdownMenuItem(
                        text = { Text(y.toString()) },
                        onClick = {
                            onYearChange(y)
                            yearMenuOpen = false
                        },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------------- FORMATO

private fun monthLabel(month: YearMonth): String =
    month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
        .replaceFirstChar { it.uppercase(Locale.getDefault()) } + " " + month.year

private fun dayLabel(date: LocalDate): String =
    date.dayOfMonth.toString() + " " +
        date.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + date.year

private fun timeLabel(epochMs: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))

private fun shortDate(epochMs: Long): String =
    SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date(epochMs))

private fun stamp(): String =
    SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

private val dayFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)


/** Giorno locale del messaggio: il calendario ragiona in giorni, non in millisecondi. */
private fun MessageEntity.dayEpochLocal(): Long =
    java.time.Instant.ofEpochMilli(sentAtEpochMs)
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalDate()
        .toEpochDay()


@Composable
private fun MessageSummaryRow(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Rounded.Email,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LiveEntryCard(onOpen: () -> Unit) {
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Rounded.Mic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.live_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(R.string.live_entry_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EntryCard(
    title: String,
    hint: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag(testTag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

