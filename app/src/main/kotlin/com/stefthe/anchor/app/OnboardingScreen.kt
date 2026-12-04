package com.stefthe.anchor.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stefthe.anchor.app.ui.CheckGlyph
import com.stefthe.anchor.app.ui.GhostButton
import com.stefthe.anchor.app.ui.GlassCard
import com.stefthe.anchor.app.ui.GradientButton
import com.stefthe.anchor.app.ui.StepDots

@Composable
fun OnboardingScreen(
    state: OnboardingState,
    resumeTick: Int,
    onOpenSettings: (AnchorPermission) -> Unit,
    onDone: () -> Unit,
) {
    // Plain-class state: re-read after returning from Settings (resumeTick) and after each step change.
    var stepIndex by remember { mutableIntStateOf(state.index) }
    remember(resumeTick) { state.refresh() }
    val step = if (stepIndex >= 0) state.current else null
    if (step == null) {
        LaunchedEffect(Unit) { onDone() }
        return
    }
    val granted = state.isGranted(step)
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.page(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            "Step ${state.index + 1} of ${AnchorPermission.entries.size}",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.primary,
        )
        StepDots(AnchorPermission.entries.size, state.index)
        GlassCard(accent = if (granted) scheme.primary else null) {
            Text(step.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            Text(step.reason, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (granted) CheckGlyph(20.dp, scheme.primary)
                Text(
                    if (granted) "Granted" else "Not granted yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (granted) scheme.primary else scheme.tertiary,
                )
            }
        }
        if (!granted) GradientButton("Open settings for ${step.title}", { onOpenSettings(step) })
        val advance = {
            state.next()
            stepIndex = state.index
        }
        if (granted) GradientButton("Continue", advance) else GhostButton("Skip for now", advance)
    }
}
