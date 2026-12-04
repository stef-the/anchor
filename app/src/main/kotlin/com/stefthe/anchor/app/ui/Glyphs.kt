package com.stefthe.anchor.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp

/** Anchor mark drawn on a 100x100 grid; decorative. */
@Composable
internal fun AnchorMark(
    size: Dp,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 100f
        val stroke = Stroke(width = 7f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawCircle(tint, radius = 8f * u, center = Offset(50f * u, 16f * u), style = stroke)
        val path =
            Path().apply {
                moveTo(50f * u, 24f * u)
                lineTo(50f * u, 88f * u)
                moveTo(36f * u, 38f * u)
                lineTo(64f * u, 38f * u)
                moveTo(18f * u, 52f * u)
                lineTo(22f * u, 62f * u)
                arcTo(Rect(22f * u, 32f * u, 78f * u, 88f * u), 180f, -180f, false)
                lineTo(82f * u, 52f * u)
            }
        drawPath(path, tint, style = stroke)
    }
}

/** Check mark for granted states; decorative. */
@Composable
internal fun CheckGlyph(
    size: Dp,
    tint: Color,
) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val path =
            Path().apply {
                moveTo(s * 0.2f, s * 0.54f)
                lineTo(s * 0.42f, s * 0.74f)
                lineTo(s * 0.8f, s * 0.28f)
            }
        drawPath(path, tint, style = Stroke(width = s * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Padlock for Partner Lock moments; decorative. */
@Composable
internal fun LockGlyph(
    size: Dp,
    tint: Color,
) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val stroke = Stroke(width = s * 0.1f, cap = StrokeCap.Round)
        drawArc(tint, 180f, 180f, false, Offset(s * 0.28f, s * 0.1f), Size(s * 0.44f, s * 0.5f), style = stroke)
        drawRoundRect(
            tint,
            Offset(s * 0.2f, s * 0.44f),
            Size(s * 0.6f, s * 0.46f),
            androidx.compose.ui.geometry
                .CornerRadius(s * 0.1f),
        )
    }
}

/** Right-pointing chevron; decorative. */
@Composable
internal fun ChevronGlyph(
    size: Dp,
    tint: Color,
) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val path =
            Path().apply {
                moveTo(s * 0.35f, s * 0.2f)
                lineTo(s * 0.65f, s * 0.5f)
                lineTo(s * 0.35f, s * 0.8f)
            }
        drawPath(path, tint, style = Stroke(width = s * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
