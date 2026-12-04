package com.stefthe.anchor.app.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** Anchor palette: deep navy to indigo to teal, aqua as the signal colour, amber for lock/PIN moments. */
internal object Palette {
    val Abyss = Color(0xFF070D22)
    val Indigo = Color(0xFF1A1F5C)
    val DeepTeal = Color(0xFF0B4A5A)
    val Aqua = Color(0xFF2DD4BF)
    val Sky = Color(0xFF38BDF8)
    val Amber = Color(0xFFFFB547)
    val Ink = Color(0xFF04161F)
    val Mist = Color(0xFFEAF2FF)
    val MistDim = Color(0xFFB4C2DE)

    val DayTop = Color(0xFFF6F9FF)
    val DayMid = Color(0xFFE2EAFF)
    val DayBottom = Color(0xFFD3F0EE)
    val Teal = Color(0xFF0B6E78)
    val Blue = Color(0xFF1D4ED8)
    val AmberDeep = Color(0xFF8A4B00)
    val Navy = Color(0xFF0B1630)
    val NavyDim = Color(0xFF3B4A6B)
}

internal val AnchorDarkScheme: ColorScheme =
    darkColorScheme(
        primary = Palette.Aqua,
        onPrimary = Palette.Ink,
        secondary = Palette.Sky,
        onSecondary = Palette.Ink,
        tertiary = Palette.Amber,
        onTertiary = Palette.Ink,
        background = Palette.Abyss,
        onBackground = Palette.Mist,
        surface = Palette.Indigo,
        onSurface = Palette.Mist,
        surfaceVariant = Color(0xFF232A6B),
        onSurfaceVariant = Palette.MistDim,
        outline = Color(0xFF6F82B3),
        outlineVariant = Color(0xFF34407F),
        error = Color(0xFFFF8A80),
        onError = Palette.Ink,
    )

internal val AnchorLightScheme: ColorScheme =
    lightColorScheme(
        primary = Palette.Teal,
        onPrimary = Color.White,
        secondary = Palette.Blue,
        onSecondary = Color.White,
        tertiary = Palette.AmberDeep,
        onTertiary = Color.White,
        background = Palette.DayTop,
        onBackground = Palette.Navy,
        surface = Color.White,
        onSurface = Palette.Navy,
        surfaceVariant = Color(0xFFDCE6FA),
        onSurfaceVariant = Palette.NavyDim,
        outline = Color(0xFF5B6B8F),
        outlineVariant = Color(0xFFB7C4E0),
        error = Color(0xFFB3261E),
        onError = Color.White,
    )

/** Page background, top to bottom. */
internal fun backgroundStops(dark: Boolean): List<Color> =
    with(Palette) { if (dark) listOf(Abyss, Indigo, DeepTeal) else listOf(DayTop, DayMid, DayBottom) }

/** Gradient-button fill, left to right; [ColorScheme.onPrimary] must read on both ends. */
internal fun ColorScheme.buttonStops(): List<Color> = listOf(primary, secondary)

/** WCAG 2.x contrast ratio between two opaque colours. */
internal fun contrastRatio(
    a: Color,
    b: Color,
): Float {
    val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (hi + 0.05f) / (lo + 0.05f)
}
