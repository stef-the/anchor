package com.stefthe.anchor.app.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Sans = FontFamily.SansSerif

private fun style(
    size: Int,
    line: Int,
    weight: FontWeight,
    tracking: Double = 0.0,
) = TextStyle(
    fontFamily = Sans,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = tracking.sp,
)

/** System fonts only (no downloads): character comes from heavy weights and tight heading tracking. */
internal val AnchorTypography =
    Typography(
        displayLarge = style(72, 76, FontWeight.Black, -3.0),
        displayMedium = style(48, 52, FontWeight.ExtraBold, -2.0),
        headlineLarge = style(34, 40, FontWeight.ExtraBold, -1.0),
        headlineMedium = style(28, 34, FontWeight.ExtraBold, -0.8),
        titleLarge = style(22, 28, FontWeight.Bold, -0.4),
        titleMedium = style(17, 24, FontWeight.SemiBold, -0.1),
        bodyLarge = style(16, 24, FontWeight.Normal),
        bodyMedium = style(14, 21, FontWeight.Normal),
        labelLarge = style(16, 20, FontWeight.Bold, 0.2),
        labelMedium = style(12, 16, FontWeight.SemiBold, 1.2),
    )
