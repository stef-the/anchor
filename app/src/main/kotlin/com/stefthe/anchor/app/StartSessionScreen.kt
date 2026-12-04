package com.stefthe.anchor.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stefthe.anchor.app.ui.ChoiceChip
import com.stefthe.anchor.app.ui.DurationPresets
import com.stefthe.anchor.app.ui.GlassCard
import com.stefthe.anchor.app.ui.GradientButton
import com.stefthe.anchor.app.ui.LockGlyph
import com.stefthe.anchor.app.ui.ScreenHeader
import com.stefthe.anchor.app.ui.TouchMin

@Composable
fun StartSessionScreen(
    state: StartSessionState,
    blockedCount: Int,
    onStart: () -> StartResult,
) {
    var minutes by remember { mutableIntStateOf(state.minutes) }
    var message by remember { mutableStateOf("") }
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.page(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenHeader("Set your focus", "New session")
        DurationCard(minutes) {
            state.setMinutes(it)
            minutes = state.minutes
        }
        PartnerLockCard(state)
        Text(
            "$blockedCount apps will be blocked",
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurfaceVariant,
        )
        GradientButton("Start session", { message = startMessage(onStart()) }, enabled = blockedCount > 0)
        if (message.isNotEmpty()) {
            Text(
                message,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleMedium,
                color = scheme.tertiary,
            )
        }
    }
}

@Composable
private fun DurationCard(
    minutes: Int,
    onChange: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    GlassCard {
        Text("Focus for $minutes minutes", style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DurationPresets.forEach { ChoiceChip("${it}m", minutes == it, { onChange(it) }, Modifier.weight(1f)) }
        }
        Slider(
            value = minutes.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = StartSessionState.MIN_MINUTES.toFloat()..StartSessionState.MAX_MINUTES.toFloat(),
            colors =
                SliderDefaults.colors(
                    thumbColor = scheme.primary,
                    activeTrackColor = scheme.primary,
                    inactiveTrackColor = scheme.outlineVariant,
                ),
            modifier = TouchMin.semantics { contentDescription = "Session length in minutes" },
        )
    }
}

@Composable
private fun PartnerLockCard(state: StartSessionState) {
    var lock by remember { mutableStateOf(state.partnerLock) }
    val scheme = MaterialTheme.colorScheme
    GlassCard(accent = if (lock) scheme.tertiary else null) {
        Row(
            TouchMin.toggleable(value = lock, enabled = state.partnerPinSet, role = Role.Switch) {
                state.setPartnerLock(it)
                lock = state.partnerLock
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LockGlyph(28.dp, if (state.partnerPinSet) scheme.tertiary else scheme.outline)
            Text(
                when {
                    state.partnerPinSet -> "Partner Lock"
                    state.pinUnreadable -> "Partner Lock (stored PIN unreadable)"
                    else -> "Partner Lock (set a partner PIN first)"
                },
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            Switch(
                checked = lock,
                enabled = state.partnerPinSet,
                onCheckedChange = null,
                colors =
                    SwitchDefaults.colors(
                        checkedTrackColor = scheme.tertiary,
                        checkedThumbColor = scheme.onTertiary,
                    ),
            )
        }
    }
}
