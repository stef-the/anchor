package com.stefthe.anchor.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

private val Touch = Modifier.heightIn(min = 48.dp)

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
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Step ${state.index + 1} of ${AnchorPermission.entries.size}")
        Text(step.title, Modifier.semantics { heading() })
        Text(step.reason)
        Text(if (granted) "Granted" else "Not granted yet")
        if (!granted) {
            Button(onClick = { onOpenSettings(step) }, modifier = Touch.fillMaxWidth()) {
                Text("Open settings for ${step.title}")
            }
        }
        Button(
            onClick = {
                state.next()
                stepIndex = state.index
            },
            modifier = Touch.fillMaxWidth(),
        ) { Text(if (granted) "Continue" else "Skip for now") }
    }
}

@Composable
fun BlockListScreen(
    selection: BlockListSelection,
    onSave: (Set<String>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search apps") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        LazyColumn(Modifier.weight(1f)) {
            items(selection.filter(query), key = { it.packageName }) { app ->
                val checked = version >= 0 && selection.isSelected(app.packageName)
                Row(
                    Touch
                        .fillMaxWidth()
                        .toggleable(value = checked, role = Role.Checkbox) {
                            selection.toggle(app.packageName)
                            version++
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Text(app.label, Modifier.padding(start = 8.dp))
                }
            }
        }
        Button(onClick = { onSave(selection.selected) }, modifier = Touch.fillMaxWidth()) { Text("Save block list") }
    }
}

@Composable
fun PinSetupScreen(onSubmit: (CharArray, CharArray) -> PinResult) {
    // TextField needs a String; it is cleared on submit and converted to CharArray immediately.
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Hand the phone to your partner. They choose a PIN of 6 or more digits that only they know.")
        PinField("Partner PIN", first) { first = it }
        PinField("Repeat partner PIN", second) { second = it }
        Button(
            onClick = {
                message = pinMessage(onSubmit(first.toCharArray(), second.toCharArray()))
                first = ""
                second = ""
            },
            modifier = Touch.fillMaxWidth(),
        ) { Text("Save PIN") }
        if (message.isNotEmpty()) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
private fun PinField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
) = OutlinedTextField(
    value = value,
    onValueChange = onChange,
    label = { Text(label) },
    singleLine = true,
    visualTransformation = PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    modifier = Modifier.fillMaxWidth(),
)

internal fun pinMessage(result: PinResult): String =
    when (result) {
        PinResult.Saved -> "PIN saved."
        PinResult.AlreadySet -> "A partner PIN is already set and cannot be replaced here."
        PinResult.TooShort -> "PIN must be at least 6 digits."
        PinResult.TooLong -> "PIN must be at most 64 digits."
        PinResult.NotDigits -> "PIN must contain digits only."
        PinResult.Mismatch -> "The two PINs do not match."
    }

@Composable
fun StartSessionScreen(
    state: StartSessionState,
    blockedCount: Int,
    onStart: () -> Unit,
) {
    var minutes by remember { mutableIntStateOf(state.minutes) }
    var lock by remember { mutableStateOf(state.partnerLock) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Focus for $minutes minutes")
        Slider(
            value = minutes.toFloat(),
            onValueChange = {
                state.setMinutes(it.toInt())
                minutes = state.minutes
            },
            valueRange = StartSessionState.MIN_MINUTES.toFloat()..StartSessionState.MAX_MINUTES.toFloat(),
            modifier = Touch.semantics { contentDescription = "Session length in minutes" },
        )
        Row(
            Touch.toggleable(value = lock, enabled = state.partnerPinSet, role = Role.Switch) {
                state.setPartnerLock(it)
                lock = state.partnerLock
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Switch(
                checked = lock,
                enabled = state.partnerPinSet,
                onCheckedChange = null,
            )
            Text(if (state.partnerPinSet) "Partner Lock" else "Partner Lock (set a partner PIN first)")
        }
        Text("$blockedCount apps will be blocked")
        Button(onClick = onStart, enabled = blockedCount > 0, modifier = Touch.fillMaxWidth()) {
            Text("Start session")
        }
    }
}

@Composable
fun HomeScreen(
    onPermissions: () -> Unit,
    onBlockList: () -> Unit,
    onPin: () -> Unit,
    onStart: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = onStart, modifier = Touch.fillMaxWidth()) { Text("Start a focus session") }
        OutlinedButton(onClick = onBlockList, modifier = Touch.fillMaxWidth()) { Text("Choose apps to block") }
        OutlinedButton(onClick = onPin, modifier = Touch.fillMaxWidth()) { Text("Partner PIN") }
        OutlinedButton(onClick = onPermissions, modifier = Touch.fillMaxWidth()) { Text("Permissions") }
    }
}
