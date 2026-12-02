package com.genoma.shiftrecorder.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.genoma.shiftrecorder.R
import com.genoma.shiftrecorder.engine.audio.shizuku.ShizukuGuide

/**
 * Guida passo-passo per Shizuku: dice cosa manca e porta nel posto giusto.
 * Un click senza effetto sarebbe un difetto, non un'attesa.
 */
@Composable
fun ShizukuGuideDialog(
    status: ShizukuGuide.State,
    onOpenApp: () -> Unit,
    onRecheck: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title: Int
    val body: Int
    when {
        !status.installed -> {
            title = R.string.shizuku_guide_title_missing
            body = R.string.shizuku_guide_body_missing
        }
        !status.running -> {
            title = R.string.shizuku_guide_title_stopped
            body = R.string.shizuku_guide_body_stopped
        }
        !status.granted -> {
            title = R.string.shizuku_guide_title_permission
            body = R.string.shizuku_guide_body_permission
        }
        !status.shellCapture -> {
            title = R.string.shizuku_guide_title_shell
            body = R.string.shizuku_guide_body_shell
        }
        else -> {
            title = R.string.shizuku_guide_title_ready
            body = R.string.shizuku_guide_body_ready
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(body)) },
        confirmButton = {
            TextButton(onClick = onOpenApp) {
                Text(
                    stringResource(
                        if (status.installed) {
                            R.string.shizuku_guide_open_app
                        } else {
                            R.string.shizuku_guide_install
                        },
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onRecheck) {
                Text(stringResource(R.string.shizuku_guide_recheck))
            }
        },
    )
}
