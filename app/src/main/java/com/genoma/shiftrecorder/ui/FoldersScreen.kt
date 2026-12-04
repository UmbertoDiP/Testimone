package com.genoma.shiftrecorder.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.data.vault.ContactKey
import com.genoma.shiftrecorder.data.vault.FolderDao
import com.genoma.shiftrecorder.data.vault.FolderEntity
import com.genoma.shiftrecorder.data.vault.FoldersRepository
import com.genoma.shiftrecorder.data.vault.RecordingEntity
import com.genoma.shiftrecorder.data.vault.RecordingGrouping
import com.genoma.shiftrecorder.data.vault.RecordingTargetEntity
import java.util.Locale

/** Un contatto noto all'app: registrazioni e soggetti del turno, con la chiave del registro. */
internal data class KnownContact(
    val key: String,
    val displayName: String?,
    val number: String?,
) {
    val label: String get() = displayName?.takeIf { it.isNotBlank() } ?: number ?: key
}

/** La stessa chiave di [RecordingGrouping.keyOf]: il numero vince, il nome c'e' solo se manca. */
internal fun contactKeyOf(key: ContactKey): String? = key.number ?: key.nameKey

/**
 * Contatti gia' noti: le registrazioni (raggruppate come in tutto il resto dell'app) piu'
 * i soggetti scelti per il turno, deduplicati sulla chiave del registro.
 */
internal fun knownContacts(
    recordings: List<RecordingEntity>,
    targets: List<RecordingTargetEntity>,
    unknownLabel: String,
): List<KnownContact> {
    val byKey = linkedMapOf<String, KnownContact>()
    RecordingGrouping.byContact(recordings, unknownLabel).forEach { group ->
        val key = contactKeyOf(group.key) ?: return@forEach
        byKey[key] = KnownContact(key = key, displayName = group.displayName, number = group.number)
    }
    targets.forEach { target ->
        val key = RecordingGrouping.normalizeNumber(target.normalizedNumber) ?: return@forEach
        val existing = byKey[key]
        when {
            existing == null ->
                byKey[key] = KnownContact(key, target.displayName, target.normalizedNumber)
            existing.displayName.isNullOrBlank() && !target.displayName.isNullOrBlank() ->
                byKey[key] = existing.copy(displayName = target.displayName)
        }
    }
    return byKey.values.sortedWith(
        compareBy(
            { it.displayName.isNullOrBlank() },
            { it.displayName?.lowercase(Locale.ROOT) ?: "" },
            { it.number ?: "" },
        ),
    )
}

/** Palette a indici: il DB salva un numero, il tema decide il colore (chiaro/scuro coerenti). */
@Composable
internal fun folderColor(index: Int): Color {
    val palette = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
        Color(0xFF2E7D32),
        Color(0xFFB26A00),
        Color(0xFFAD1457),
        Color(0xFF00838F),
        Color(0xFF5E35B1),
    )
    val slot = ((index % palette.size) + palette.size) % palette.size
    return palette[slot]
}

private data class FolderEditor(
    val id: String?,
    val name: String,
    val colorIndex: Int,
)

/**
 * Fascicoli: un fascicolo per committente. Si creano qui, si rinominano e si archiviano;
 * i contatti si collegano dal dettaglio, cosi' le voci future finiscono da sole nel posto giusto.
 */
@Composable
fun FoldersScreen(viewModel: ShiftViewModel, onBack: () -> Unit) {
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val contactFolders by viewModel.contactFolders.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val targets by viewModel.targets.collectAsStateWithLifecycle()
    val unknownLabel = stringResource(R.string.contact_unknown)
    val known = remember(recordings, targets, unknownLabel) {
        knownContacts(recordings, targets, unknownLabel)
    }

    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var editor by remember { mutableStateOf<FolderEditor?>(null) }
    var archiveTarget by remember { mutableStateOf<FolderEntity?>(null) }

    val selected = folders.firstOrNull { it.id == selectedId }
    // Un fascicolo archiviato sparisce dagli attivi: il dettaglio non deve restare appeso.
    LaunchedEffect(selectedId, folders) {
        if (selectedId != null && selected == null) selectedId = null
    }
    BackHandler(enabled = selected != null) { selectedId = null }

    if (selected != null) {
        FolderDetail(
            viewModel = viewModel,
            folder = selected,
            known = known,
            onBack = { selectedId = null },
        )
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 16.dp)
                .testTag("folders_screen"),
            contentPadding = PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionScreenHeader(
                    title = stringResource(R.string.folders_title),
                    subtitle = stringResource(R.string.folders_subtitle),
                    backContentDescription = stringResource(R.string.folders_back),
                    onBack = onBack,
                    action = {
                        IconButton(
                            onClick = { editor = FolderEditor(id = null, name = "", colorIndex = 1) },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("folders_add"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.folders_create))
                        }
                    },
                )
            }

            if (folders.isEmpty()) {
                item {
                    SectionEmptyStateCard(
                        title = stringResource(R.string.folders_empty_title),
                        body = stringResource(R.string.folders_empty_body),
                    )
                }
            }

            items(folders, key = { it.id }) { folder ->
                FolderRow(
                    folder = folder,
                    contactCount = contactFolders.count { it.value == folder.id },
                    onOpen = { selectedId = folder.id },
                    onRename = {
                        editor = FolderEditor(
                            id = folder.id,
                            name = folder.name,
                            colorIndex = folder.colorIndex,
                        )
                    },
                    onArchive = { archiveTarget = folder },
                )
            }

            item {
                Text(
                    stringResource(R.string.folders_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    editor?.let { target ->
        FolderEditorDialog(
            isNew = target.id == null,
            initialName = target.name,
            initialColor = target.colorIndex,
            takenNames = folders
                .filter { it.id != target.id }
                .map { it.name.lowercase(Locale.ROOT) }
                .toSet(),
            onConfirm = { name, color ->
                val id = target.id
                if (id == null) viewModel.createFolder(name, color) else viewModel.renameFolder(id, name, color)
                editor = null
            },
            onDismiss = { editor = null },
        )
    }

    archiveTarget?.let { folder ->
        AlertDialog(
            onDismissRequest = { archiveTarget = null },
            title = { Text(stringResource(R.string.folders_archive_title)) },
            text = { Text(stringResource(R.string.folders_archive_body, folder.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.archiveFolder(folder.id)
                        archiveTarget = null
                    },
                ) {
                    Text(
                        stringResource(R.string.folders_archive_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { archiveTarget = null }) {
                    Text(stringResource(R.string.folders_cancel))
                }
            },
        )
    }
}

@Composable
private fun FolderRow(
    folder: FolderEntity,
    contactCount: Int,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().testTag("folder_row"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(folderColor(folder.colorIndex)),
            )
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        folder.name,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (folder.reserved) ReservedBadge()
                }
                Text(
                    stringResource(R.string.folders_contacts_count, contactCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.folders_actions),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.folders_rename)) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    if (folder.id != FolderDao.DEFAULT_FOLDER_ID) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.folders_archive)) },
                            onClick = {
                                menuOpen = false
                                onArchive()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReservedBadge() {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            stringResource(R.string.folders_reserved_badge),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun FolderDetail(
    viewModel: ShiftViewModel,
    folder: FolderEntity,
    known: List<KnownContact>,
    onBack: () -> Unit,
) {
    val links by remember(folder.id) { viewModel.folderContacts(folder.id) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var pickerOpen by remember(folder.id) { mutableStateOf(false) }
    val linkedKeys = links.map { it.contactKey }.toSet()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
            .testTag("folder_detail"),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = stringResource(R.string.folders_back))
                }
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(folderColor(folder.colorIndex)),
                        )
                        Text(
                            folder.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        stringResource(R.string.folders_contacts_count, links.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (folder.reserved) ReservedBadge()
            }
        }

        if (links.isEmpty()) {
            item {
                SectionEmptyStateCard(
                    title = stringResource(R.string.folders_detail_empty_title),
                    body = stringResource(R.string.folders_detail_empty_body),
                )
            }
        }

        items(links, key = { it.contactKey + "|" + it.contactKind }) { link ->
            val info = known.firstOrNull { it.key == link.contactKey }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            info?.label ?: link.contactKey,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = info?.number ?: link.contactKey
                        if (subtitle != (info?.label ?: link.contactKey)) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.clearContactFolder(link.contactKey, link.contactKind) }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.folders_unlink),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            SectionPrimaryCta(
                label = stringResource(R.string.folders_assign),
                icon = Icons.Rounded.Folder,
                onClick = { pickerOpen = true },
                testTag = "folder_assign_contacts",
            )
        }
    }

    if (pickerOpen) {
        ContactPickerSheet(
            folderName = folder.name,
            contacts = known,
            linkedKeys = linkedKeys,
            onToggle = { contact, checked ->
                if (checked) {
                    viewModel.assignContactToFolder(folder.id, contact.key)
                } else {
                    viewModel.clearContactFolder(contact.key)
                }
            },
            onDismiss = { pickerOpen = false },
        )
    }
}

@Composable
private fun ContactPickerSheet(
    folderName: String,
    contacts: List<KnownContact>,
    linkedKeys: Set<String>,
    onToggle: (KnownContact, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    GenomaSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(R.string.folders_assign_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.folders_assign_body, folderName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (contacts.isEmpty()) {
                Text(
                    stringResource(R.string.folders_assign_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            contacts.forEach { contact ->
                val checked = contact.key in linkedKeys
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Checkbox) { onToggle(contact, !checked) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            contact.label,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        contact.number?.takeIf { it != contact.label }?.let { number ->
                            Text(
                                number,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.folders_close))
            }
        }
    }
}

@Composable
private fun FolderEditorDialog(
    isNew: Boolean,
    initialName: String,
    initialColor: Int,
    takenNames: Set<String>,
    onConfirm: (String, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var color by remember { mutableIntStateOf(initialColor) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    val maxLength = FoldersRepository.MAX_NAME

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isNew) R.string.folders_create_title else R.string.folders_edit_title,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(maxLength)
                        errorRes = null
                    },
                    label = { Text(stringResource(R.string.folders_name_label)) },
                    placeholder = { Text(stringResource(R.string.folders_name_hint)) },
                    singleLine = true,
                    isError = errorRes != null,
                    supportingText = {
                        Text(
                            errorRes?.let { stringResource(it) }
                                ?: stringResource(R.string.folders_name_counter, name.length, maxLength),
                            color = if (errorRes != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("folder_name_field"),
                )
                Text(stringResource(R.string.folders_color_label), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (0 until 8).forEach { index ->
                        ColorSwatch(
                            index = index,
                            selected = color == index,
                            description = stringResource(R.string.folders_color_description, index + 1),
                            onClick = { color = index },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val clean = name.trim()
                    when {
                        clean.isEmpty() -> errorRes = R.string.folders_name_error
                        clean.lowercase(Locale.ROOT) in takenNames -> errorRes = R.string.folders_name_taken
                        else -> onConfirm(clean, color)
                    }
                },
                modifier = Modifier.testTag("folder_create_confirm"),
            ) {
                Text(stringResource(R.string.folders_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.folders_cancel)) }
        },
    )
}

@Composable
private fun ColorSwatch(
    index: Int,
    selected: Boolean,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(folderColor(index))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                shape = CircleShape,
            )
            .clickable(onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun SectionScreenHeader(
    title: String,
    subtitle: String? = null,
    backContentDescription: String,
    onBack: () -> Unit,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            Icon(Icons.Rounded.ArrowBack, contentDescription = backContentDescription)
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        action?.invoke()
    }
}

@Composable
internal fun SectionEmptyStateCard(
    title: String,
    body: String,
    testTag: String? = null,
) {
    val modifier = if (testTag != null) {
        Modifier.fillMaxWidth().testTag(testTag)
    } else {
        Modifier.fillMaxWidth()
    }
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun SectionPrimaryCta(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String? = null,
) {
    val finalModifier = modifier
        .fillMaxWidth()
        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .let { if (testTag != null) it.testTag(testTag) else it }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = finalModifier,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

