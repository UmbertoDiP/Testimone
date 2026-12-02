package com.genoma.shiftrecorder.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Contrasto WCAG 2.1 su TUTTE le coppie testo/sfondo dei due temi.
 * Se un colore cambia e scende sotto soglia, questo test fallisce: la leggibilita' non e' un'opinione.
 */
class ThemeContrastTest {

    private fun luminance(argb: Long): Double {
        val r = ((argb shr 16) and 0xFF) / 255.0
        val g = ((argb shr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        fun channel(c: Double) = if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    private fun ratio(foreground: Long, background: Long): Double {
        val a = luminance(foreground)
        val b = luminance(background)
        val hi = maxOf(a, b)
        val lo = minOf(a, b)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun assertText(name: String, fg: Long, bg: Long) {
        val value = ratio(fg, bg)
        assertTrue("$name: contrasto $value < 4.5", value >= 4.5)
    }

    private fun assertGraphic(name: String, fg: Long, bg: Long) {
        val value = ratio(fg, bg)
        assertTrue("$name: contrasto $value < 3.0", value >= 3.0)
    }

    @Test
    fun lightTextPairsAreReadable() {
        assertText("onBackground/background", ShiftPalette.LightOnBackground, ShiftPalette.LightBackground)
        assertText("onSurface/surface", ShiftPalette.LightOnSurface, ShiftPalette.LightSurface)
        assertText("onSurfaceVariant/surfaceVariant", ShiftPalette.LightOnSurfaceVariant, ShiftPalette.LightSurfaceVariant)
        assertText("onPrimary/primary", ShiftPalette.LightOnPrimary, ShiftPalette.LightPrimary)
        assertText("onPrimaryContainer/primaryContainer", ShiftPalette.LightOnPrimaryContainer, ShiftPalette.LightPrimaryContainer)
        assertText("onSecondary/secondary", ShiftPalette.LightOnSecondary, ShiftPalette.LightSecondary)
        assertText("onError/error", ShiftPalette.LightOnError, ShiftPalette.LightError)
    }

    @Test
    fun darkTextPairsAreReadable() {
        assertText("onBackground/background", ShiftPalette.DarkOnBackground, ShiftPalette.DarkBackground)
        assertText("onSurface/surface", ShiftPalette.DarkOnSurface, ShiftPalette.DarkSurface)
        assertText("onSurfaceVariant/surfaceVariant", ShiftPalette.DarkOnSurfaceVariant, ShiftPalette.DarkSurfaceVariant)
        assertText("onPrimary/primary", ShiftPalette.DarkOnPrimary, ShiftPalette.DarkPrimary)
        assertText("onPrimaryContainer/primaryContainer", ShiftPalette.DarkOnPrimaryContainer, ShiftPalette.DarkPrimaryContainer)
        assertText("onSecondary/secondary", ShiftPalette.DarkOnSecondary, ShiftPalette.DarkSecondary)
        assertText("onError/error", ShiftPalette.DarkOnError, ShiftPalette.DarkError)
    }

    @Test
    fun graphicsStayVisibleInBothThemes() {
        assertGraphic("light primary/background", ShiftPalette.LightPrimary, ShiftPalette.LightBackground)
        assertGraphic("light outline/surfaceVariant", ShiftPalette.LightOutline, ShiftPalette.LightSurfaceVariant)
        assertGraphic("light error/surface", ShiftPalette.LightError, ShiftPalette.LightSurface)
        assertGraphic("dark primary/background", ShiftPalette.DarkPrimary, ShiftPalette.DarkBackground)
        assertGraphic("dark outline/surfaceVariant", ShiftPalette.DarkOutline, ShiftPalette.DarkSurfaceVariant)
        assertGraphic("dark error/surface", ShiftPalette.DarkError, ShiftPalette.DarkSurface)
    }

    @Test
    fun theTwoThemesAreActuallyDifferent() {
        assertTrue(
            "lo sfondo chiaro deve essere piu' luminoso di quello scuro",
            luminance(ShiftPalette.LightBackground) > luminance(ShiftPalette.DarkBackground),
        )
    }

    @Test
    fun themeModeRoundTripsAndFallsBackToAuto() {
        ThemeMode.entries.forEach { mode ->
            assertEquals(mode, ThemeMode.fromKey(mode.name))
        }
        assertEquals(ThemeMode.AUTO, ThemeMode.fromKey(null))
        assertEquals(ThemeMode.AUTO, ThemeMode.fromKey("boh"))
    }
}
