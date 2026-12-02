package com.genoma.shiftrecorder.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Palette dei due temi in ARGB puro: il test di contrasto la legge senza Compose
 * e nessuna schermata sceglie un colore per conto suo.
 */
object ShiftPalette {
    const val LightPrimary = 0xFF047857
    const val LightOnPrimary = 0xFFFFFFFF
    const val LightPrimaryContainer = 0xFFD1FAE5
    const val LightOnPrimaryContainer = 0xFF064E3B
    const val LightSecondary = 0xFF1D4ED8
    const val LightOnSecondary = 0xFFFFFFFF
    const val LightBackground = 0xFFF8FAFC
    const val LightOnBackground = 0xFF0F172A
    const val LightSurface = 0xFFFFFFFF
    const val LightOnSurface = 0xFF0F172A
    const val LightSurfaceVariant = 0xFFE2E8F0
    const val LightOnSurfaceVariant = 0xFF1E293B
    const val LightOutline = 0xFF475569
    const val LightError = 0xFFB91C1C
    const val LightOnError = 0xFFFFFFFF

    const val DarkPrimary = 0xFF34D399
    const val DarkOnPrimary = 0xFF05221A
    const val DarkPrimaryContainer = 0xFF064E3B
    const val DarkOnPrimaryContainer = 0xFFA7F3D0
    const val DarkSecondary = 0xFF60A5FA
    const val DarkOnSecondary = 0xFF0B1B33
    const val DarkBackground = 0xFF0B0F14
    const val DarkOnBackground = 0xFFE5E7EB
    const val DarkSurface = 0xFF111827
    const val DarkOnSurface = 0xFFE5E7EB
    const val DarkSurfaceVariant = 0xFF1F2937
    const val DarkOnSurfaceVariant = 0xFFCBD5E1
    const val DarkOutline = 0xFF94A3B8
    const val DarkError = 0xFFF87171
    const val DarkOnError = 0xFF2A0A0A
}

/** Preferenza del tema: segue il sistema finche' l'utente non sceglie. */
enum class ThemeMode {
    AUTO,
    LIGHT,
    DARK;

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.name == key } ?: AUTO
    }
}

private val LightScheme = lightColorScheme(
    primary = Color(ShiftPalette.LightPrimary),
    onPrimary = Color(ShiftPalette.LightOnPrimary),
    primaryContainer = Color(ShiftPalette.LightPrimaryContainer),
    onPrimaryContainer = Color(ShiftPalette.LightOnPrimaryContainer),
    secondary = Color(ShiftPalette.LightSecondary),
    onSecondary = Color(ShiftPalette.LightOnSecondary),
    background = Color(ShiftPalette.LightBackground),
    onBackground = Color(ShiftPalette.LightOnBackground),
    surface = Color(ShiftPalette.LightSurface),
    onSurface = Color(ShiftPalette.LightOnSurface),
    surfaceVariant = Color(ShiftPalette.LightSurfaceVariant),
    onSurfaceVariant = Color(ShiftPalette.LightOnSurfaceVariant),
    outline = Color(ShiftPalette.LightOutline),
    error = Color(ShiftPalette.LightError),
    onError = Color(ShiftPalette.LightOnError),
)

private val DarkScheme = darkColorScheme(
    primary = Color(ShiftPalette.DarkPrimary),
    onPrimary = Color(ShiftPalette.DarkOnPrimary),
    primaryContainer = Color(ShiftPalette.DarkPrimaryContainer),
    onPrimaryContainer = Color(ShiftPalette.DarkOnPrimaryContainer),
    secondary = Color(ShiftPalette.DarkSecondary),
    onSecondary = Color(ShiftPalette.DarkOnSecondary),
    background = Color(ShiftPalette.DarkBackground),
    onBackground = Color(ShiftPalette.DarkOnBackground),
    surface = Color(ShiftPalette.DarkSurface),
    onSurface = Color(ShiftPalette.DarkOnSurface),
    surfaceVariant = Color(ShiftPalette.DarkSurfaceVariant),
    onSurfaceVariant = Color(ShiftPalette.DarkOnSurfaceVariant),
    outline = Color(ShiftPalette.DarkOutline),
    error = Color(ShiftPalette.DarkError),
    onError = Color(ShiftPalette.DarkOnError),
)

@Composable
fun ShiftRecorderTheme(mode: ThemeMode = ThemeMode.AUTO, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.AUTO -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        typography = Typography(),
    ) {
        // Icone di sistema (batteria, orologio, tasti) sempre leggibili sul tema attivo.
        SystemBarsAppearance(dark = dark)
        // La Surface radice fissa il colore del testo: senza, ogni Text fuori da una Surface
        // eredita il nero di default e in tema scuro diventa illeggibile.
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            content = content,
        )
    }
}

@Composable
private fun SystemBarsAppearance(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val activity = view.context as? Activity ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
}
