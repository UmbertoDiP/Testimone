package com.genoma.shiftrecorder

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.genoma.shiftrecorder.cloud.CloudPrefs
import com.genoma.shiftrecorder.security.AppLock
import com.genoma.shiftrecorder.service.shift.ShiftSettings
import com.genoma.shiftrecorder.ui.ShiftRoot
import com.genoma.shiftrecorder.ui.ShiftViewModel
import com.genoma.shiftrecorder.ui.theme.ShiftRecorderTheme
import com.genoma.shiftrecorder.ui.theme.ThemeMode

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialAdmin = CloudPrefs(applicationContext).role == "admin"
        applySecureFlag(AppLock.isFlagSecureEnabled(applicationContext, initialAdmin))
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
                val lockState by viewModel.appLockState.collectAsStateWithLifecycle()
                LaunchedEffect(lockState.flagSecureEnabled) {
                    applySecureFlag(lockState.flagSecureEnabled)
                }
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

    private fun applySecureFlag(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
