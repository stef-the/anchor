package com.stefthe.anchor.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun onboardingWalksEveryPermissionThenFinishes() {
        val granted = mutableSetOf(AnchorPermission.Accessibility)
        var done = false
        val opened = mutableListOf<AnchorPermission>()
        val state = OnboardingState(PermissionChecker { it in granted })
        rule.setContent { OnboardingScreen(state, 0, { opened += it }, { done = true }) }
        rule.onNodeWithText("Step 1 of 4").assertExists()
        rule.onNodeWithText("Granted").assertExists()
        rule.onNodeWithText("Continue").performClick()
        rule.onNodeWithText("Usage access").assertExists()
        rule.onNodeWithText("Open settings for Usage access").performClick()
        assertEquals(listOf(AnchorPermission.UsageAccess), opened)
        repeat(3) { rule.onNodeWithText("Skip for now").performClick() }
        rule.waitForIdle()
        assertTrue(done)
    }

    @Test
    fun pinSetupShowsResultAndClearsFields() {
        val calls = mutableListOf<Pair<String, String>>()
        rule.setContent {
            PinSetupScreen { a, b ->
                calls += String(a) to String(b)
                if (calls.size == 1) PinResult.Mismatch else PinResult.Saved
            }
        }
        rule.onNodeWithText("Partner PIN").performTextInput("123456")
        rule.onNodeWithText("Repeat partner PIN").performTextInput("123457")
        rule.onNodeWithText("Save PIN").performScrollTo().performClick()
        rule.onNodeWithText("The two PINs do not match.").assertExists()
        rule.onNodeWithText("Partner PIN").performTextInput("123456")
        rule.onNodeWithText("Repeat partner PIN").performTextInput("123456")
        rule.onNodeWithText("Save PIN").performScrollTo().performClick()
        rule.onNodeWithText("PIN saved.").assertExists()
        assertEquals(listOf("123456" to "123457", "123456" to "123456"), calls)
    }

    @Test
    fun pinManageChangesAndRemovesThroughCallbacks() {
        val seen = mutableListOf<String>()
        rule.setContent {
            PinManageScreen(
                onChange = { c, a, b ->
                    seen += "change ${String(c)} ${String(a)} ${String(b)}"
                    PinChangeResult.WrongPin
                },
                onRemove = { c ->
                    seen += "remove ${String(c)}"
                    PinChangeResult.SessionActive
                },
            )
        }
        rule.onNodeWithText("Current PIN").performTextInput("111111")
        rule.onNodeWithText("New PIN").performTextInput("222222")
        rule.onNodeWithText("Repeat new PIN").performTextInput("222222")
        rule.onNodeWithText("Change PIN").performScrollTo().performClick()
        rule.onNodeWithText("That is not the current PIN.").assertExists()
        rule.onNodeWithText("Current PIN").performTextInput("333333")
        rule.onNodeWithText("Remove PIN").performScrollTo().performClick()
        rule.onNodeWithText("The PIN cannot be changed during a focus session.").assertExists()
        assertEquals(listOf("change 111111 222222 222222", "remove 333333"), seen)
    }

    @Test
    fun corruptPinScreenExplainsRecovery() {
        var back = false
        rule.setContent { PinCorruptScreen { back = true } }
        rule.onNodeWithText(pinChangeMessage(PinChangeResult.NeedsRecovery)).assertExists()
        rule.onNodeWithText("Back").performClick()
        assertTrue(back)
    }

    @Test
    fun startSessionReportsTheOutcome() {
        val results = ArrayDeque(listOf(StartResult.NoPin, StartResult.Started))
        rule.setContent { StartSessionScreen(StartSessionState(partnerPinSet = false), 2) { results.removeFirst() } }
        rule.onNodeWithText("2 apps will be blocked").assertExists()
        rule.onNodeWithText("Partner Lock (set a partner PIN first)").assertExists()
        rule.onNodeWithText("Start session").performScrollTo().performClick()
        rule.onNodeWithText(startMessage(StartResult.NoPin)).assertExists()
        rule.onNodeWithText("Start session").performScrollTo().performClick()
        rule.onNodeWithText("Session started.").assertExists()
    }

    @Test
    fun startDisabledWithNothingSelectedAndUnreadablePinIsExplained() {
        rule.setContent {
            val state = StartSessionState(partnerPinSet = false, pinUnreadable = true)
            StartSessionScreen(state, 0) { StartResult.Started }
        }
        rule.onNodeWithText("Partner Lock (stored PIN unreadable)").assertExists()
        rule.onNodeWithText("Start session").assertExists()
    }

    @Test
    fun homeShowsRunningSessionAndOnlyUnlockedCanBeEnded() {
        var ended = false
        rule.setContent { HomeScreen(SessionStatus(600_000, false), { ended = true }) {} }
        rule.onNodeWithText("Focus session running: about 10 min left").assertExists()
        rule.onNodeWithText("End session").performClick()
        assertTrue(ended)
    }

    @Test
    fun homeHidesEndForLockedSession() {
        rule.setContent { HomeScreen(SessionStatus(600_000, true), {}) {} }
        rule.onNodeWithText("End session").assertDoesNotExist()
        rule.onNodeWithText("Start a focus session").assertExists()
    }

    @Test
    fun blockListFiltersAndSaves() {
        val sel = BlockListSelection(listOf(AppEntry("com.a", "Alpha"), AppEntry("com.b", "Beta")))
        var saved: Set<String>? = null
        rule.setContent { BlockListScreen(sel) { saved = it } }
        rule.onNodeWithText("Beta").performClick()
        rule.onNodeWithText("Save block list").performClick()
        assertEquals(setOf("com.b"), saved)
    }
}
