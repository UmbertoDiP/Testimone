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
 *
 * T-206: questi valori SONO il pannello. La mappa dei ruoli vive in
 * `cloud/admin/shared/theme.mjs` e il test `palette-parity.test.mjs` confronta le due
 * copie: se il pannello cambia colore e l'app no (o viceversa), la suite fallisce.
 * App e pannello sono la stessa app, quindi non possono avere due palette.
 */
object ShiftPalette {
    // Ruolo del tema -> costante Material3. Fra parentesi il ruolo in theme.mjs.
    const val LightPrimary = 0xFF0A69D0            // primary
    const val LightOnPrimary = 0xFFFFFFFF          // onPrimary
    const val LightPrimaryContainer = 0xFFEAF1FE   // primarySoft
    const val LightOnPrimaryContainer = 0xFF0B1B45 // ink
    const val LightSecondary = 0xFF33415C          // code
    const val LightOnSecondary = 0xFFFFFFFF        // surface
    const val LightTertiary = 0xFFB45309           // warn
    const val LightOnTertiary = 0xFFFFFFFF         // onPrimary
    const val LightBackground = 0xFFF4F6FF         // canvas
    const val LightOnBackground = 0xFF0B1B45       // ink
    const val LightSurface = 0xFFFFFFFF            // surface
    const val LightOnSurface = 0xFF0B1B45          // ink
    const val LightSurfaceVariant = 0xFFEEF2FF     // elevated
    const val LightOnSurfaceVariant = 0xFF4C5A74   // muted
    const val LightOutline = 0xFF4C5A74            // muted (bordo interattivo, non linea di card)
    const val LightError = 0xFFB91C1C              // danger
    const val LightOnError = 0xFFFFFFFF            // onPrimary

    const val DarkPrimary = 0xFF6FB0FF             // primary
    const val DarkOnPrimary = 0xFF0B1220           // onPrimary
    const val DarkPrimaryContainer = 0xFF12233D    // primarySoft
    const val DarkOnPrimaryContainer = 0xFFE8EEFF  // ink
    const val DarkSecondary = 0xFFB9C7E2           // code
    const val DarkOnSecondary = 0xFF121B33         // surface
    const val DarkTertiary = 0xFFFBBF24            // warn
    const val DarkOnTertiary = 0xFF0B1220          // onPrimary
    const val DarkBackground = 0xFF0B1220          // canvas
    const val DarkOnBackground = 0xFFE8EEFF        // ink
    const val DarkSurface = 0xFF121B33             // surface
    const val DarkOnSurface = 0xFFE8EEFF           // ink
    const val DarkSurfaceVariant = 0xFF1A2545      // elevated
    const val DarkOnSurfaceVariant = 0xFFA9B6D3    // muted
    const val DarkOutline = 0xFFA9B6D3             // muted
    const val DarkError = 0xFFF87171               // danger
    const val DarkOnError = 0xFF0B1220             // onPrimary

    /** Velo dietro i fogli modali: stesso valore del pannello (`--scrim`). */
    const val Scrim = 0x73040A18

    /**
     * Accenti delle cartelle: contenuto, non tema. Restano fissi in entrambi i temi perche' il
     * pallino deve essere riconoscibile sempre uguale; il test verifica che la spunta bianca
     * sopra ognuno resti leggibile.
     */
    val FolderAccents = listOf(0xFF2E7D32, 0xFF9A5B00, 0xFFAD1457, 0xFF00838F, 0xFF5E35B1)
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
    tertiary = Color(ShiftPalette.LightTertiary),
    onTertiary = Color(ShiftPalette.LightOnTertiary),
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
    tertiary = Color(ShiftPalette.DarkTertiary),
    onTertiary = Color(ShiftPalette.DarkOnTertiary),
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
