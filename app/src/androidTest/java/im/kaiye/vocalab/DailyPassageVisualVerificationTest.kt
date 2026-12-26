package im.kaiye.vocalab

import android.graphics.Bitmap
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import im.kaiye.vocalab.core.AppThemeMode
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

class DailyPassageVisualVerificationTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun saveScreen(name: String, delayMs: Long = 350L) {
        rule.waitForIdle()
        if (delayMs > 0L) Thread.sleep(delayMs)
        // Apply playback state updates to the Compose test clock before taking the shot.
        rule.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val outDir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "vocal-daily-shots"
        ).apply { mkdirs() }
        FileOutputStream(File(outDir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
    }

    @Test
    fun verifyDailyPassageFlowAndKaraokeAnimation() {
        var darkMode by mutableStateOf(false)

        lateinit var view: View
        rule.setContent {
            view = LocalView.current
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
                    currentUserId = "daily-passage-visual-test",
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
        if (rule.onAllNodesWithTag("public_key_onboarding_dismiss_button").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag("public_key_onboarding_dismiss_button").performClick()
            rule.waitForIdle()
        }

        // 1. Navigate to Ear Training tab (磨耳朵)
        rule.onNodeWithTag("nav_tab_ear_training").assertIsDisplayed().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("ear_submode_switcher").assertIsDisplayed()
        saveScreen("01-ear-training-switcher")

        // 2. Switch to Daily Passage (每日精听) -> Step 1 Blind Listen
        rule.onNodeWithTag("ear_submode_daily_passage").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("daily_passage_hero_card").assertIsDisplayed()
        rule.onNodeWithTag("daily_blind_stage_card").performScrollTo().assertIsDisplayed()
        saveScreen("02-daily-blind-listen")

        // 3. Open Passage Library sheet & verify built-in 10 passages
        rule.onNodeWithTag("daily_passage_library_button").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("daily_passage_library_sheet").assertIsDisplayed()
        saveScreen("03-daily-passage-library")
        // Select a rich work passage for karaoke demo
        rule.onNodeWithTag("daily_lib_item_work_standup_sprint").performClick()
        rule.waitForIdle()

        // 4. Advance to Step 2: Text Compare + live 60fps Karaoke capsule playback!
        rule.onNodeWithTag("daily_step_text_compare").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("listening_shortcut").performClick()
        rule.onNodeWithTag("listening_collapse").performClick()
        rule.runOnIdle { assertTrue(view.keepScreenOn) }
        rule.onNodeWithTag("listening_shortcut").performClick()
        rule.onNodeWithTag("daily_speed_selector").performClick()
        rule.onNodeWithTag("daily_speed_normal").assertIsDisplayed()
        rule.onNodeWithTag("daily_speed_slow").assertIsDisplayed()
        saveScreen("03b-speed-menu")
        rule.onNodeWithTag("daily_speed_slow").performClick()
        rule.onNodeWithTag("daily_speed_selector").assertContentDescriptionEquals("语速 慢速")
        rule.onNodeWithTag("daily_loop_selector").performClick()
        rule.onNodeWithTag("daily_loop_sentence_loop").performClick()
        saveScreen("04-karaoke-slow-line1", delayMs = 1300L)
        saveScreen("05-karaoke-slow-line2-wrap", delayMs = 1900L)

        // Switch back to normal while playing
        rule.onNodeWithTag("daily_speed_selector").performClick()
        rule.onNodeWithTag("daily_speed_normal").performClick()
        rule.onNodeWithTag("daily_speed_selector").assertContentDescriptionEquals("语速 正常速")
        saveScreen("06-karaoke-normal-sentence-loop", delayMs = 1200L)

        // Pause playback and scroll down to inspect Chinese summary + key phrases
        rule.onNodeWithTag("daily_player_play_pause").performClick()
        rule.waitForIdle()
        rule.runOnIdle { assertFalse(view.keepScreenOn) }
        rule.onNodeWithTag("daily_summary_keyphrases_card").performScrollTo().assertIsDisplayed()
        saveScreen("07-daily-summary-keyphrases")

        // 5. Step 3: Shadowing Read + Recorder panel (recorder is right at top of Step 3!)
        rule.onNodeWithTag("daily_step_shadow_read").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("daily_shadow_stage_card").performScrollTo().assertIsDisplayed()
        saveScreen("08-daily-shadow-step")

        // 6. Step 4: Retell & Check-in
        rule.onNodeWithTag("daily_step_retell_checkin").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("daily_retell_stage_card").performScrollTo().assertIsDisplayed()
        saveScreen("09-daily-retell-stage")

        // The viewport extends behind the floating bottom bar. Scroll the check-in
        // controls clear of it before tapping, even when performScrollTo sees them.
        rule.onNodeWithTag("daily_viewport").performTouchInput { swipeUp(startY = center.y) }
        rule.onNodeWithTag("daily_comprehension_95").assertIsDisplayed().performClick().assertIsSelected()
        saveScreen("09b-daily-checkin-controls")
        rule.onNodeWithTag("daily_complete_checkin_button").assertIsDisplayed().performClick()
        rule.onNodeWithTag("daily_passage_hero_card").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("daily_passage_checked_in_badge").assertIsDisplayed()
        saveScreen("10-daily-checked-in")

        // 7. Dark Mode Karaoke verification (live mid-sentence capsule!)
        rule.onNodeWithTag("daily_step_text_compare").performScrollTo().performClick()
        rule.runOnUiThread { darkMode = true }
        rule.onNodeWithTag("karaoke_sentence_1").performScrollTo()
        rule.waitForIdle()
        rule.onNodeWithTag("listening_shortcut").performClick()
        saveScreen("11-daily-karaoke-dark", delayMs = 1400L)
        rule.onNodeWithTag("daily_player_play_pause").performClick()
        rule.waitForIdle()
    }
}
