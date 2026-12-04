package com.stefthe.anchor.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stefthe.anchor.app.ui.GhostButton
import com.stefthe.anchor.app.ui.GlassCard
import com.stefthe.anchor.app.ui.GradientButton
import com.stefthe.anchor.app.ui.LockGlyph
import com.stefthe.anchor.app.ui.PinEntry
import com.stefthe.anchor.app.ui.ScreenHeader

@Composable
private fun PinNote(text: String) {
    val amber = MaterialTheme.colorScheme.tertiary
    GlassCard(accent = amber) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LockGlyph(28.dp, amber)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Message(text: String) {
    if (text.isNotEmpty()) {
        Text(
            text,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.tertiary,
        )
    }
}

@Composable
fun PinSetupScreen(onSubmit: (CharArray, CharArray) -> PinResult) {
    // TextField needs a String; it is cleared on submit and converted to CharArray immediately.
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    Column(Modifier.page(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenHeader("Choose a PIN", "Partner Lock")
        PinNote("Hand the phone to your partner. They choose a PIN of 6 or more digits that only they know.")
        PinEntry("Partner PIN", first) { first = it }
        PinEntry("Repeat partner PIN", second) { second = it }
        GradientButton("Save PIN", {
            message = pinMessage(onSubmit(first.toCharArray(), second.toCharArray()))
            first = ""
            second = ""
        })
        Message(message)
    }
}

@Composable
fun PinManageScreen(
    onChange: (CharArray, CharArray, CharArray) -> PinChangeResult,
    onRemove: (CharArray) -> PinChangeResult,
) {
    var current by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    fun clearFields() {
        current = ""
        first = ""
        second = ""
    }
    Column(Modifier.page(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenHeader("Your partner PIN", "Partner Lock")
        PinNote("A partner PIN is set. Changing or removing it needs the current PIN, and is refused during a session.")
        PinEntry("Current PIN", current) { current = it }
        PinEntry("New PIN", first) { first = it }
        PinEntry("Repeat new PIN", second) { second = it }
        GradientButton("Change PIN", {
            message = pinChangeMessage(onChange(current.toCharArray(), first.toCharArray(), second.toCharArray()))
            clearFields()
        })
        GhostButton("Remove PIN", {
            message = pinChangeMessage(onRemove(current.toCharArray()))
            clearFields()
        })
        Message(message)
    }
}

@Composable
fun PinCorruptScreen(onBack: () -> Unit) {
    Column(Modifier.page(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenHeader("PIN unreadable", "Partner Lock")
        PinNote(pinChangeMessage(PinChangeResult.NeedsRecovery))
        GhostButton("Back", onBack)
    }
}

internal fun pinMessage(result: PinResult): String =
    when (result) {
        PinResult.Saved -> "PIN saved."
        PinResult.AlreadySet -> "A partner PIN is already set and cannot be replaced here."
        PinResult.TooShort -> "PIN must be at least 6 digits."
        PinResult.TooLong -> "PIN must be at most 64 digits."
        PinResult.NotDigits -> "PIN must contain digits only."
        PinResult.Mismatch -> "The two PINs do not match."
    }
