package im.kaiye.vocalab.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FloatingRecordingDockTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun idleDockCarriesDemoAndSpeedControlsAlongsideTheRecordButton() {
        var demoClicked = false
        var slowClicked = false
        rule.setContent {
            VocaLabTheme(darkTheme = false) {
                FloatingRecordingDock(
                    dockState = RecordingDockState.IDLE,
                    amplitude = 0f,
                    recordingSec = 0f,
                    recordingMaxSec = 20f,
                    userRecordingSec = 0f,
                    isPlayingDemo = false,
                    isLoadingDemoTts = false,
                    slowMode = false,
                    isReplayingUser = false,
                    accentScoreFailed = false,
                    isAnalyzing = false,
                    onPlayDemo = { demoClicked = true },
                    onToggleSlowSpeech = { slowClicked = true },
                    onRecordButtonClick = {},
                    onCancelRecording = {},
                    onReplayUserRecording = {},
                    onRetryScoring = {}
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag("play_demo_tts_button").assertIsDisplayed()
        rule.onNodeWithTag("accent_record_button").assertIsDisplayed()
        rule.onNodeWithTag("slow_speed_chip").assertIsDisplayed()

        // "听标准示范" must sit clear of the record pill — the original occlusion bug.
        val demoBounds = rule.onNodeWithTag("play_demo_tts_button").getBoundsInRoot()
        val recordBounds = rule.onNodeWithTag("accent_record_button").getBoundsInRoot()
        val speedBounds = rule.onNodeWithTag("slow_speed_chip").getBoundsInRoot()
        assertTrue(demoBounds.right < recordBounds.left)
        assertTrue(speedBounds.left > recordBounds.right)

        // All three dock controls must meet >=48dp touch targets and align on the same centerline.
        assertTrue(demoBounds.right - demoBounds.left >= 47.5.dp)
        assertTrue(demoBounds.bottom - demoBounds.top >= 47.5.dp)
        assertTrue(recordBounds.bottom - recordBounds.top >= 47.5.dp)
        assertTrue(speedBounds.right - speedBounds.left >= 47.5.dp)
        assertTrue(speedBounds.bottom - speedBounds.top >= 47.5.dp)
        val demoCenterY = (demoBounds.top + demoBounds.bottom) / 2
        val recordCenterY = (recordBounds.top + recordBounds.bottom) / 2
        val speedCenterY = (speedBounds.top + speedBounds.bottom) / 2
        assertTrue(abs((demoCenterY - recordCenterY).value) <= 1f)
        assertTrue(abs((speedCenterY - recordCenterY).value) <= 1f)

        rule.onNodeWithTag("play_demo_tts_button").performClick()
        assertTrue(demoClicked)
        rule.onNodeWithTag("slow_speed_chip").performClick()
        assertTrue(slowClicked)
    }

    @Test
    fun recordingStateHidesSideControlsWhileReplayStateKeepsThem() {
        val dockState = mutableStateOf(RecordingDockState.RECORDING)
        rule.setContent {
            VocaLabTheme(darkTheme = false) {
                FloatingRecordingDock(
                    dockState = dockState.value,
                    amplitude = 0.4f,
                    recordingSec = 1.2f,
                    recordingMaxSec = 20f,
                    userRecordingSec = 0f,
                    isPlayingDemo = false,
                    isLoadingDemoTts = false,
                    slowMode = false,
                    isReplayingUser = false,
                    accentScoreFailed = false,
                    isAnalyzing = false,
                    onPlayDemo = {},
                    onToggleSlowSpeech = {},
                    onRecordButtonClick = {},
                    onCancelRecording = {},
                    onReplayUserRecording = {},
                    onRetryScoring = {}
                )
            }
        }

        // Recording keeps the tray for waveform + cancel/finish; side controls step aside.
        rule.onNodeWithTag("accent_cancel_recording_button").assertIsDisplayed()
        rule.onNodeWithTag("accent_record_button").assertIsDisplayed()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithTag("play_demo_tts_button").fetchSemanticsNodes().isEmpty()
        }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithTag("slow_speed_chip").fetchSemanticsNodes().isEmpty()
        }

        rule.runOnUiThread { dockState.value = RecordingDockState.REPLAY_READY }
        rule.waitForIdle()
        rule.onNodeWithTag("replay_user_recording_button").assertIsDisplayed()
        rule.onNodeWithTag("play_demo_tts_button").assertIsDisplayed()
        rule.onNodeWithTag("slow_speed_chip").assertIsDisplayed()
    }
}
