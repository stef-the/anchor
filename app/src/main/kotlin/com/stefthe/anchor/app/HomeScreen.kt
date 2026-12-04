package com.stefthe.anchor.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stefthe.anchor.app.ui.AnchorMark
import com.stefthe.anchor.app.ui.GhostButton
import com.stefthe.anchor.app.ui.GlassCard
import com.stefthe.anchor.app.ui.GradientButton
import com.stefthe.anchor.app.ui.LockGlyph
import com.stefthe.anchor.app.ui.NavCard
import com.stefthe.anchor.app.ui.ProgressRing
import com.stefthe.anchor.app.ui.readout
import com.stefthe.anchor.app.ui.ringFraction

@Composable
fun HomeScreen(
    status: SessionStatus?,
    onEndSession: () -> Unit,
    onOpen: (HomeTarget) -> Unit,
) {
    Column(Modifier.page(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (status == null) IdleHero() else ActiveSession(status, onEndSession)
        GradientButton("Start a focus session", { onOpen(HomeTarget.Start) }, enabled = status == null)
        NavCard("Choose apps to block", "Pick what Anchor keeps you out of") { onOpen(HomeTarget.BlockList) }
        NavCard("Partner PIN", "Let someone else hold the key") { onOpen(HomeTarget.Pin) }
        NavCard("Permissions", "What Anchor needs to work") { onOpen(HomeTarget.Permissions) }
    }
}

@Composable
private fun IdleHero() {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.padding(top = 24.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(160.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(scheme.primary.copy(alpha = 0.32f), Color.Transparent))),
            contentAlignment = Alignment.Center,
        ) { AnchorMark(88.dp) }
        Text("Anchor", style = MaterialTheme.typography.displayMedium, modifier = Modifier.semantics { heading() })
        Text(
            "Hold steady. Let the noise drift past.",
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ActiveSession(
    status: SessionStatus,
    onEndSession: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (value, unit) = readout(status.minutesLeft)
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ProgressRing(ringFraction(status.minutesLeft), Modifier.size(260.dp)) {
            Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, style = MaterialTheme.typography.displayLarge)
                Text(unit.uppercase(), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
        }
        Text(
            "Focus session running: about ${status.minutesLeft} min left",
            Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        if (status.locked) {
            GlassCard(accent = scheme.tertiary) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LockGlyph(28.dp, scheme.tertiary)
                    Text(
                        "Partner Lock is on. Only the partner PIN, entered on the block screen, ends it early.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else {
            GhostButton("End session", onEndSession)
        }
    }
}
