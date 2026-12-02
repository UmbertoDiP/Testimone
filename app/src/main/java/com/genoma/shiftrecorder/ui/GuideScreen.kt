package com.genoma.shiftrecorder.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.genoma.shiftrecorder.R

/**
 * Guida iniziale in cinque passi: si apre al primo avvio e resta richiamabile dalla testata.
 * Il contenuto vive in questa lista, cosi' ogni release aggiorna la spiegazione insieme alle funzioni.
 */
@Composable
fun GuideScreen(
    onFinish: () -> Unit,
    onOpenTargets: () -> Unit,
) {
    data class Page(val icon: ImageVector, val title: Int, val body: Int)

    val pages = remember {
        listOf(
            Page(Icons.Rounded.Mic, R.string.guide_one_title, R.string.guide_one_body),
            Page(Icons.Rounded.CalendarMonth, R.string.guide_two_title, R.string.guide_two_body),
            Page(Icons.Rounded.Lock, R.string.guide_three_title, R.string.guide_three_body),
            Page(Icons.Rounded.Email, R.string.guide_four_title, R.string.guide_four_body),
            Page(Icons.Rounded.Archive, R.string.guide_five_title, R.string.guide_five_body),
        )
    }
    var index by rememberSaveable { mutableIntStateOf(0) }
    BackHandler {
        if (index > 0) index-- else onFinish()
    }
    val page = pages[index]
    val last = index == pages.lastIndex

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                pages.indices.forEach { step ->
                    Box(
                        Modifier
                            .size(if (step == index) 10.dp else 8.dp)
                            .background(
                                if (step <= index) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                                CircleShape,
                            ),
                    )
                }
            }
            TextButton(onClick = onFinish) { Text(stringResource(R.string.guide_skip)) }
        }

        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(
                page.icon,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(page.title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(page.body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.guide_step, index + 1, pages.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (index == 3) {
                OutlinedButton(
                    onClick = onOpenTargets,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.guide_action_targets))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (index > 0) {
                    OutlinedButton(
                        onClick = { index-- },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.guide_back)) }
                }
                Button(
                    onClick = { if (last) onFinish() else index++ },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        if (last) Icons.Rounded.Share else Icons.Rounded.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (last) R.string.guide_start else R.string.guide_next))
                }
            }
        }
    }
}
