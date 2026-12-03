package com.stefthe.anchor.app

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.stefthe.anchor.core.Clock
import com.stefthe.anchor.partnerlock.SecretStore
import com.stefthe.anchor.partnerlock.pin.PinHasher
import java.io.File

private enum class Screen { Home, Permissions, BlockList, Pin, Start }

/** Wires the screens to the logic classes. Starting a session is the seam: see [StartedSession]. */
@Composable
fun AnchorApp(
    context: Context,
    clock: Clock,
    resumeTick: Int,
    onSessionStarted: (StartedSession) -> Unit = {},
) {
    val gateway = remember { AndroidPermissionGateway(context) }
    val store: SecretStore =
        remember { AesGcmSecretStore(File(context.filesDir, "partner_pin.bin"), KeystoreKeys::aesKey) }
    val blockStore = remember { BlockListStore(context) }
    val selection = remember { BlockListSelection(InstalledApps(context).list(), blockStore.load()) }
    val pinSetup = remember { PinSetup(PinHasher(), store) }
    var screen by remember { mutableStateOf(Screen.Home) }
    val home = { screen = Screen.Home }

    MaterialTheme {
        when (screen) {
            Screen.Home ->
                HomeScreen(
                    onPermissions = { screen = Screen.Permissions },
                    onBlockList = { screen = Screen.BlockList },
                    onPin = { screen = Screen.Pin },
                    onStart = { screen = Screen.Start },
                )
            Screen.Permissions -> {
                val state = remember { OnboardingState(gateway) }
                OnboardingScreen(state, resumeTick, { context.startActivity(gateway.settingsIntent(it)) }, home)
            }
            Screen.BlockList ->
                BlockListScreen(selection) {
                    blockStore.save(it)
                    home()
                }
            Screen.Pin ->
                PinSetupScreen { a, b ->
                    val result = pinSetup.submit(a, b)
                    if (result == PinResult.Saved) home()
                    result
                }
            Screen.Start -> {
                val state = remember { StartSessionState(clock, pinSetup.isSet()) }
                StartSessionScreen(state, selection.selected.size) {
                    state.start(selection.selected)?.let(onSessionStarted)
                }
            }
        }
    }
}
