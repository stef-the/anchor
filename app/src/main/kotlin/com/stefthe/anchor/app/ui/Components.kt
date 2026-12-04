package com.stefthe.anchor.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

internal val TouchMin = Modifier.heightIn(min = 48.dp)

private val ButtonShape = RoundedCornerShape(20.dp)

/** Primary action: horizontal gradient fill with a soft glow. Disabled falls back to a flat muted fill. */
@Composable
internal fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val fill =
        if (enabled) {
            Brush.horizontalGradient(
                scheme.buttonStops(),
            )
        } else {
            Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.surfaceVariant))
        }
    val glow = if (enabled) scheme.primary else Color.Transparent
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .shadow(if (enabled) 14.dp else 0.dp, ButtonShape, ambientColor = glow, spotColor = glow)
            .clip(ButtonShape)
            .background(fill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) scheme.onPrimary else scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Secondary action: translucent with a border. */
@Composable
internal fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(ButtonShape)
            .background(scheme.surfaceVariant.copy(alpha = 0.35f))
            .border(BorderStroke(1.dp, scheme.outline), ButtonShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface, textAlign = TextAlign.Center)
    }
}

/** Translucent card with a hairline border. */
@Composable
internal fun GlassCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surface.copy(alpha = if (LocalDark.current) 0.55f else 0.72f))
            .border(1.dp, accent?.copy(alpha = 0.6f) ?: scheme.outlineVariant, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** Screen title block: small caps eyebrow over a heavy heading. */
@Composable
internal fun ScreenHeader(
    title: String,
    eyebrow: String? = null,
) {
    Column(Modifier.padding(top = 8.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (eyebrow != null) {
            Text(
                eyebrow.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
    }
}

/** Animated sweep-gradient ring; [fraction] of the circle is lit. Content sits in the middle. */
@Composable
internal fun ProgressRing(
    fraction: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val sweep by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(450), label = "ring")
    val scheme = MaterialTheme.colorScheme
    val track = scheme.outlineVariant.copy(alpha = 0.5f)
    val stops = listOf(scheme.primary, scheme.secondary, scheme.primary)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.minDimension * 0.075f
            val inset = w
            val box = Size(size.width - inset * 2, size.height - inset * 2)
            val tl = Offset(inset, inset)
            drawArc(track, 0f, 360f, false, tl, box, style = Stroke(w))
            rotate(-90f) {
                val brush = Brush.sweepGradient(stops, center)
                drawArc(
                    scheme.primary.copy(alpha = 0.18f),
                    0f,
                    360f * sweep,
                    false,
                    tl,
                    box,
                    style = Stroke(w * 2.2f, cap = StrokeCap.Round),
                )
                drawArc(brush, 0f, 360f * sweep, false, tl, box, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

/** Stepper: [count] dots, the current one stretched and lit. */
@Composable
internal fun StepDots(
    count: Int,
    current: Int,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val on = i == current
            Box(
                Modifier
                    .size(width = if (on) 28.dp else 10.dp, height = 10.dp)
                    .clip(CircleShape)
                    .background(
                        if (on) {
                            scheme.primary
                        } else if (i < current) {
                            scheme.primary.copy(alpha = 0.5f)
                        } else {
                            scheme.outlineVariant
                        },
                    ),
            )
        }
    }
}

/** Rounded check box: filled gradient with a check when [checked]. Visual only; the row owns the toggle. */
@Composable
internal fun CheckBadge(checked: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .size(28.dp)
            .clip(shape)
            .background(
                if (checked) {
                    Brush.linearGradient(
                        scheme.buttonStops(),
                    )
                } else {
                    Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                },
            ).border(2.dp, if (checked) Color.Transparent else scheme.outline, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) CheckGlyph(20.dp, scheme.onPrimary)
    }
}

/** Tappable navigation card: title, optional subtitle, chevron. */
@Composable
internal fun NavCard(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(scheme.surface.copy(alpha = if (LocalDark.current) 0.5f else 0.7f))
            .border(1.dp, scheme.outlineVariant, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
        ChevronGlyph(20.dp, scheme.primary)
    }
}

/** Pill-shaped choice used for duration presets. */
@Composable
internal fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (selected) scheme.primary else scheme.surfaceVariant.copy(alpha = 0.4f))
            .border(1.dp, if (selected) Color.Transparent else scheme.outline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (selected) scheme.onPrimary else scheme.onSurface
        Text(label, style = MaterialTheme.typography.labelLarge, color = ink)
    }
}
