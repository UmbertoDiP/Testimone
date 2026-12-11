package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.data.vault.MessageEntity
import java.io.File

/** Lettura integrale di un messaggio WhatsApp: testo intero, selezionabile e copiabile. */
@Composable
fun MessageDetailSheet(
    entry: MessageEntity,
    onMarkRead: () -> Unit,
    onOpenMedia: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Una sola marcatura per apertura: il flusso del vault aggiorna la riga senza rientrare qui.
    LaunchedEffect(entry.id) { onMarkRead() }
    val clipboard = LocalClipboardManager.current
    var copied by remember(entry.id) { mutableStateOf(false) }
    val kind = remember(entry.id, entry.mediaKind, entry.mediaMime, entry.mediaName, entry.mediaPath) {
        MessagesFilterEngine.classifyMessageKind(entry)
    }
    val typeLabel = when (kind) {
        WhatsAppMediaFilter.AUDIO -> stringResource(R.string.report_kind_audio)
        WhatsAppMediaFilter.VIDEO -> stringResource(R.string.report_kind_video)
        WhatsAppMediaFilter.IMAGE -> stringResource(R.string.report_kind_image)
        WhatsAppMediaFilter.DOCUMENT -> stringResource(R.string.report_kind_document)
        else -> stringResource(R.string.messages_kind_text)
    }
    val mediaPresent = MessagesFilterEngine.hasMedia(entry)
    val mediaName = entry.mediaName ?: entry.mediaPath?.substringAfterLast('/')
    val mediaExists = remember(entry.mediaPath) {
        val path = entry.mediaPath
        !path.isNullOrBlank() && File(path).let { it.exists() && it.canRead() }
    }
    val title = entry.threadTitle.ifBlank { stringResource(R.string.vault_unknown_contact) }
    val metaLine = buildString {
        append(formatDateTime(entry.sentAtEpochMs))
        append(" · ").append(typeLabel)
        if (entry.mediaBytes > 0L) append(" · ").append(formatBytes(entry.mediaBytes))
        val sender = entry.sender?.takeIf { it.isNotBlank() && !it.equals(entry.threadTitle, ignoreCase = true) }
        if (sender != null) append(" · ").append(sender)
    }

    GenomaSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag("message_detail_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("message_detail_close"),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.perm_close))
                }
            }

            if (mediaName != null) {
                Text(
                    text = stringResource(R.string.messages_media, mediaName),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            HorizontalDivider()

            Text(
                text = stringResource(R.string.messages_detail_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val body = entry.body.trim()
            SelectionContainer {
                Text(
                    text = if (body.isEmpty()) stringResource(R.string.messages_detail_no_body) else entry.body,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("message_detail_body"),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(entry.body))
                        copied = true
                    },
                    modifier = Modifier.testTag("message_detail_copy"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (copied) R.string.messages_detail_copied else R.string.messages_detail_copy,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (mediaPresent && mediaExists) {
                    OutlinedButton(
                        onClick = onOpenMedia,
                        modifier = Modifier.testTag("message_detail_open_media"),
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.messages_detail_open_media),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}