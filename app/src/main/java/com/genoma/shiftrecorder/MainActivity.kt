package com.genoma.shiftrecorder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.genoma.shiftrecorder.service.shift.ShiftSettings
import com.genoma.shiftrecorder.ui.ShiftRoot
import com.genoma.shiftrecorder.ui.ShiftViewModel
import com.genoma.shiftrecorder.ui.theme.ShiftRecorderTheme
import com.genoma.shiftrecorder.ui.theme.ThemeMode

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings = remember { ShiftSettings(applicationContext) }
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            // Prima apertura: si parte dal tema del sistema e lo si memorizza.
            // Dopo: vale sempre l'ultima scelta dell'utente.
            var mode by remember {
                mutableStateOf(
                    ThemeMode.fromKey(settings.themeMode()).takeUnless { it == ThemeMode.AUTO }
                        ?: (if (systemDark) ThemeMode.DARK else ThemeMode.LIGHT).also {
                            settings.setThemeMode(it.name)
                        },
                )
            }
            ShiftRecorderTheme(mode = mode) {
                val viewModel: ShiftViewModel = viewModel()
                ShiftRoot(
                    viewModel = viewModel,
                    themeMode = mode,
                    onChangeTheme = { chosen ->
                        settings.setThemeMode(chosen.name)
                        mode = chosen
                    },
                )
            }
        }
    }
}
