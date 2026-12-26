package im.kaiye.vocalab

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import im.kaiye.vocalab.core.AppThemeMode
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeButtonsVisualVerificationTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun saveScreen(name: String) {
        rule.waitForIdle()
        Thread.sleep(500)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val outDir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "home-buttons-shots"
        ).apply { mkdirs() }
        FileOutputStream(File(outDir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
    }

    @Test
    fun verifyHomeButtonsLightDarkLongDetailsAndTyping() {
        var darkMode by mutableStateOf(false)

        rule.setContent {
            val isDark = darkMode
            DisposableEffect(isDark) {
                rule.activity.enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
                onDispose {}
            }

            VocaLabTheme(darkTheme = isDark) {
                VocaLabAuthenticatedShell(
                    currentUserId = "ui-visual-verification",
                    userDisplayName = "Visual Test",
                    userEmail = "visual@vocalab.local",
                    isAnonymousAccount = false,
                    onAccountLinked = {},
                    openEarTrainingTrigger = 0,
                    themeMode = if (isDark) AppThemeMode.DARK else AppThemeMode.LIGHT,
                    onSelectThemeMode = {}
                )
            }
        }

        rule.waitForIdle()
        // Dismiss public key onboarding card if present so shots reflect steady-state home screen.
        if (rule.onAllNodesWithTag("public_key_onboarding_dismiss_button").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag("public_key_onboarding_dismiss_button").performClick()
            rule.waitForIdle()
        }

        // Verify all key home controls are displayed and properly proportioned.
        val settingsBounds = rule.onNodeWithTag("top_bar_settings_button").assertIsDisplayed().getBoundsInRoot()
        val pickerBounds = rule.onNodeWithTag("open_phrase_picker_button").assertIsDisplayed().getBoundsInRoot()
        val prevBounds = rule.onNodeWithTag("prev_phrase_button").assertIsDisplayed().getBoundsInRoot()
        val nextBounds = rule.onNodeWithTag("next_phrase_button").assertIsDisplayed().getBoundsInRoot()
        val modeBounds = rule.onNodeWithTag("practice_mode_toggle_button").assertIsDisplayed().getBoundsInRoot()
        val detailsBounds = rule.onNodeWithTag("toggle_phrase_details_button").assertIsDisplayed().getBoundsInRoot()
        val demoBounds = rule.onNodeWithTag("play_demo_tts_button").assertIsDisplayed().getBoundsInRoot()
        val recordBounds = rule.onNodeWithTag("accent_record_button").assertIsDisplayed().getBoundsInRoot()
        val speedBounds = rule.onNodeWithTag("slow_speed_chip").assertIsDisplayed().getBoundsInRoot()
        val barBounds = rule.onNodeWithTag("glass_bottom_bar").assertIsDisplayed().getBoundsInRoot()

        // Touch target >= 48dp on top-bar settings and all three audio dock buttons.
        assertTrue("settings width >= 48dp", settingsBounds.right - settingsBounds.left >= 47.5.dp)
        assertTrue("settings height >= 48dp", settingsBounds.bottom - settingsBounds.top >= 47.5.dp)
        assertTrue("demo >= 48dp", demoBounds.right - demoBounds.left >= 47.5.dp && demoBounds.bottom - demoBounds.top >= 47.5.dp)
        assertTrue("record >= 48dp", recordBounds.bottom - recordBounds.top >= 47.5.dp)
        assertTrue("speed >= 48dp", speedBounds.right - speedBounds.left >= 47.5.dp && speedBounds.bottom - speedBounds.top >= 47.5.dp)

        // Zero overlap between card header controls, dock controls, and bottom bar.
        assertTrue("picker clear of prev", pickerBounds.right < prevBounds.left)
        assertTrue("prev clear of next", prevBounds.right <= nextBounds.left)
        assertTrue("next clear of mode", nextBounds.right < modeBounds.left)
        assertTrue("details clear of dock", detailsBounds.bottom < recordBounds.top)
        assertTrue("demo clear of record", demoBounds.right < recordBounds.left)
        assertTrue("speed clear of record", speedBounds.left > recordBounds.right)
        assertTrue("dock clear of bottom bar", recordBounds.bottom < barBounds.top)

        // Dock centerline alignment
        val demoMidY = (demoBounds.top + demoBounds.bottom) / 2
        val recordMidY = (recordBounds.top + recordBounds.bottom) / 2
        val speedMidY = (speedBounds.top + speedBounds.bottom) / 2
        assertTrue("demo aligned with record", abs((demoMidY - recordMidY).value) <= 1f)
        assertTrue("speed aligned with record", abs((speedMidY - recordMidY).value) <= 1f)

        // 1. Light mode default home
        saveScreen("home-light")

        // 2. Dark mode default home
        rule.runOnUiThread { darkMode = true }
        saveScreen("home-dark")

        // 3. Back to light: navigate to a longer phrase + expand details + toggle slow active state
        rule.runOnUiThread { darkMode = false }
        repeat(5) {
            rule.onNodeWithTag("next_phrase_button").performClick()
        }
        rule.waitForIdle()
        saveScreen("home-long-sentence")
        rule.onNodeWithTag("toggle_phrase_details_button").performClick()
        rule.onNodeWithTag("slow_speed_chip").assertTextEquals("正常速").performClick()
        rule.onNodeWithTag("slow_speed_chip").assertTextEquals("慢速")
        rule.waitForIdle()
        val detailsContent = rule.onNodeWithTag("phrase_details_content").assertIsDisplayed().getBoundsInRoot()
        val recordAfterExpand = rule.onNodeWithTag("accent_record_button").getBoundsInRoot()
        assertTrue(
            "expanded details (${detailsContent.bottom}) clear of dock (${recordAfterExpand.top})",
            detailsContent.bottom < recordAfterExpand.top
        )
        saveScreen("home-details-expanded")

        // 4. Typing mode (verifies mode pill + hidden audio dock + typing buttons)
        rule.onNodeWithTag("practice_mode_toggle_button").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("typing_practice_content").assertIsDisplayed()
        assertTrue(
            "audio dock hidden in typing mode",
            rule.onAllNodesWithTag("accent_record_button").fetchSemanticsNodes().isEmpty()
        )
        saveScreen("home-typing")

        // 5. Dark mode typing / expanded check (switch back to speaking first, dark expanded)
        rule.onNodeWithTag("practice_mode_toggle_button").performClick()
        rule.runOnUiThread { darkMode = true }
        rule.waitForIdle()
        saveScreen("home-dark-expanded")
    }
}
