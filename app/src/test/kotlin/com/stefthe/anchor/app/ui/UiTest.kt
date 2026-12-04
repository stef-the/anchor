package com.stefthe.anchor.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UiTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun ringFractionIsRelativeToTheNextPreset() {
        assertEquals(0f, ringFraction(0), 0f)
        assertEquals(1f, ringFraction(25), 0f)
        assertEquals(10f / 15f, ringFraction(10), 1e-6f)
        assertEquals(1f, ringFraction(500), 0f)
    }

    @Test
    fun readoutSwitchesToHoursAtSixtyMinutes() {
        assertEquals("24" to "min", readout(24))
        assertEquals("0" to "min", readout(-3))
        assertEquals("1:05" to "h", readout(65))
        assertEquals("4:00" to "h", readout(240))
    }

    private fun ColorScheme.textPairs(): List<Pair<Color, Color>> =
        listOf(
            onBackground to background,
            onSurface to surface,
            onSurfaceVariant to surface,
            onSurfaceVariant to background,
            primary to background,
            tertiary to background,
            tertiary to surface,
            onTertiary to tertiary,
        ) + buttonStops().map { onPrimary to it }

    @Test
    fun paletteMeetsTextContrast() {
        for ((name, scheme) in listOf("dark" to AnchorDarkScheme, "light" to AnchorLightScheme)) {
            val stops = backgroundStops(name == "dark")
            for ((fg, bg) in scheme.textPairs()) assertTrue("$name $fg on $bg", contrastRatio(fg, bg) >= 4.5f)
            for (bg in stops) {
                assertTrue("$name body on $bg", contrastRatio(scheme.onBackground, bg) >= 4.5f)
                assertTrue("$name dim on $bg", contrastRatio(scheme.onSurfaceVariant, bg) >= 4.5f)
                assertTrue("$name amber on $bg", contrastRatio(scheme.tertiary, bg) >= 4.5f)
                assertTrue("$name aqua on $bg", contrastRatio(scheme.primary, bg) >= 4.5f)
            }
        }
    }

    @Test
    fun componentsRenderInBothThemes() {
        val dark = androidx.compose.runtime.mutableStateOf(true)
        rule.setContent {
            AnchorTheme(dark.value) {
                Column {
                    ScreenHeader("Title", "Eyebrow")
                    AnchorMark(48.dp)
                    ProgressRing(0.5f, Modifier.size(100.dp)) {}
                    StepDots(3, 1)
                    CheckBadge(true)
                    PinEntry("Pin", "123") {}
                    ChoiceChip("15m", true, {})
                }
            }
        }
        rule.onNodeWithText("Title").assertExists()
        dark.value = false
        rule.waitForIdle()
        rule.onNodeWithText("EYEBROW").assertExists()
    }
}
