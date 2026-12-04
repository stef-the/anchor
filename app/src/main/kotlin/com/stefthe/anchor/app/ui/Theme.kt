package com.stefthe.anchor.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal val LocalDark = compositionLocalOf { true }

private val AnchorShapes =
    Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(36.dp),
    )

/** Anchor look over Material 3: custom scheme, type and shapes on a full-screen vertical gradient. */
@Composable
fun AnchorTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val scheme = if (dark) AnchorDarkScheme else AnchorLightScheme
    MaterialTheme(colorScheme = scheme, typography = AnchorTypography, shapes = AnchorShapes) {
        CompositionLocalProvider(LocalDark provides dark) {
            Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = scheme.onBackground) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(backgroundStops(dark)))) { content() }
            }
        }
    }
}
