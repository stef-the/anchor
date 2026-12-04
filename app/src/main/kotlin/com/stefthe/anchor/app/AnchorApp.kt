package com.stefthe.anchor.app

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

private enum class Screen { Home, Permissions, BlockList, Pin, Start }

/** Wires the screens to the logic classes and the [AppServices] session runtime. */
@Composable
fun AnchorApp(
    context: Context,
    services: AppServices,
    resumeTick: Int,
) {
    val gateway = remember { AndroidPermissionGateway(context) }
    val blockStore = remember { BlockListStore(context) }
    val selection = remember { BlockListSelection(InstalledApps(context).list(), blockStore.load()) }
    val runtime = services.runtime
    var screen by remember { mutableStateOf(Screen.Home) }
    var changes by remember { mutableIntStateOf(0) }
    val home = {
        changes++
        screen = Screen.Home
    }

    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            when (screen) {
                Screen.Home -> {
                    val status = remember(resumeTick, changes) { runtime.status() }
                    HomeScreen(status, onEndSession = { if (runtime.endUnlocked()) changes++ }) {
                        screen =
                            when (it) {
                                HomeTarget.Permissions -> Screen.Permissions
                                HomeTarget.BlockList -> Screen.BlockList
                                HomeTarget.Pin -> Screen.Pin
                                HomeTarget.Start -> Screen.Start
                            }
                    }
                }
                Screen.Permissions -> {
                    val state = remember { OnboardingState(gateway) }
                    OnboardingScreen(state, resumeTick, { context.startActivity(gateway.settingsIntent(it)) }, home)
                }
                Screen.BlockList ->
                    BlockListScreen(selection) {
                        blockStore.save(it)
                        home()
                    }
                Screen.Pin -> PinScreens(services, home)
                Screen.Start -> {
                    val pin = remember { services.pins.state() }
                    val state = remember { StartSessionState(pin is PinState.Present, pin == PinState.Corrupt) }
                    StartSessionScreen(state, selection.selected.size) {
                        state.start(runtime, selection.selected).also { if (it == StartResult.Started) home() }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinScreens(
    services: AppServices,
    done: () -> Unit,
) {
    var version by remember { mutableIntStateOf(0) }
    when (remember(version) { services.pins.state() }) {
        PinState.Absent ->
            PinSetupScreen { a, b ->
                val result = services.pinSetup.submit(a, b)
                if (result == PinResult.Saved) version++
                result
            }
        PinState.Corrupt -> PinCorruptScreen(done)
        is PinState.Present ->
            PinManageScreen(
                onChange = { c, a, b ->
                    services.pinChange.change(c, a, b).also { if (it == PinChangeResult.Changed) done() }
                },
                onRemove = { c ->
                    services.pinChange.remove(c).also { if (it == PinChangeResult.Removed) version++ }
                },
            )
    }
}
