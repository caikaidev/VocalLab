package im.kaiye.vocalab.ui.screens

import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.performScrollTo
import im.kaiye.vocalab.core.DailyPassageStoreSnapshot
import im.kaiye.vocalab.data.audio.DailyPassageLoopMode
import im.kaiye.vocalab.data.audio.DailyPassagePlaybackStatus
import im.kaiye.vocalab.data.audio.DailyPassageSpeed
import im.kaiye.vocalab.data.audio.DailyPassageUiState
import im.kaiye.vocalab.data.audio.IntensiveListeningStep
import im.kaiye.vocalab.data.model.DailyPassageCatalog
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DailyPassageUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `blind step hides text and compare follows playback with manual return`() {
        val passage = DailyPassageCatalog.passages.first()
        var uiState by mutableStateOf(
            DailyPassageUiState(
                passage = passage,
                recommendedPassageId = passage.id,
                step = IntensiveListeningStep.BLIND_LISTEN,
                status = DailyPassagePlaybackStatus.PLAYING,
                speed = DailyPassageSpeed.SPEED_0_8,
                loopMode = DailyPassageLoopMode.SENTENCE_LOOP,
                currentSentenceIndex = 0,
                currentWordIndex = 2,
                completedPasses = 1
            )
        )
        var checkedIn = false
        lateinit var view: View

        composeRule.setContent {
            view = LocalView.current
            VocaLabTheme {
                DailyPassageViewport(Modifier.fillMaxSize()) {
                    DailyPassageContent(
                        state = uiState,
                        passages = listOf(passage),
                        progress = DailyPassageStoreSnapshot(),
                        playingAudioKey = null,
                        recordingAmplitude = 0f,
                        recordingSeconds = 0f,
                        shadowRecordingActive = false,
                        hasShadowRecording = true,
                        shadowDurationSec = 6.2f,
                        retellRecordingActive = false,
                        hasRetellRecording = true,
                        retellDurationSec = 11.5f,
                        onSelectPassage = {},
                        onSelectStep = { uiState = uiState.copy(step = it) },
                        onAdvanceStep = {
                            uiState.step.next()?.let { uiState = uiState.copy(step = it) }
                        },
                        onSeekSentence = {},
                        onToggleChinese = {},
                        onToggleBlindPeek = {},
                        onToggleRetellPeek = {},
                        onSetShadowSentenceOnly = {},
                        onSelectComprehension = {},
                        onPlayKeyPhrase = {},
                        onToggleShadowRecord = {},
                        onPlayShadowRecording = {},
                        onToggleRetellRecord = {},
                        onPlayRetellRecording = {},
                        onCompleteCheckIn = { checkedIn = true }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("karaoke_passage_view").assertDoesNotExist()
        composeRule.onNodeWithTag("daily_return_to_sentence").assertDoesNotExist()
        composeRule.onNodeWithTag("daily_blind_stage_card").assertIsDisplayed()
        composeRule.onNodeWithTag("daily_passage_player_card").assertDoesNotExist()

        // Advance to Step 2: Karaoke view + active word + sentence loop badge rendered
        composeRule.onNodeWithTag("daily_step_text_compare").performScrollTo().performClick()
        composeRule.onNodeWithTag("daily_compare_stage_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("karaoke_passage_view").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("karaoke_active_word_0_2", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("karaoke_sentence_loop_badge", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        // No performScrollTo here: the playing sentence itself must bring the row into view.
        val last = passage.sentences.lastIndex
        composeRule.runOnIdle { uiState = uiState.copy(currentSentenceIndex = last, currentWordIndex = 0) }
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onNodeWithTag("karaoke_sentence_$last").assertIsDisplayed()
        composeRule.onNodeWithTag("daily_return_to_sentence").assertDoesNotExist()
        composeRule.onNodeWithTag("daily_viewport").performTouchInput {
            swipeDown()
        }
        composeRule.mainClock.advanceTimeBy(3000)
        composeRule.onNodeWithTag("daily_return_to_sentence").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onNodeWithTag("karaoke_sentence_$last").assertIsDisplayed()
        composeRule.onNodeWithTag("daily_return_to_sentence").assertDoesNotExist()
        composeRule.runOnIdle { uiState = uiState.copy(currentSentenceIndex = 0) }
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onNodeWithTag("karaoke_sentence_0").assertIsDisplayed()

        composeRule.runOnIdle { assertTrue(view.keepScreenOn) }
        for (status in listOf(
            DailyPassagePlaybackStatus.PAUSED,
            DailyPassagePlaybackStatus.PLAYING,
            DailyPassagePlaybackStatus.COMPLETED
        )) {
            composeRule.runOnIdle { uiState = uiState.copy(status = status) }
            composeRule.runOnIdle {
                assertEquals(status == DailyPassagePlaybackStatus.PLAYING, view.keepScreenOn)
            }
        }

        // Step 3: Shadow recording stage
        composeRule.onNodeWithTag("daily_step_shadow_read").performScrollTo().performClick()
        composeRule.onNodeWithTag("daily_shadow_stage_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("daily_shadow_record_button").performScrollTo().assertIsDisplayed()

        // Step 4: Retell & check-in
        composeRule.onNodeWithTag("daily_step_retell_checkin").performScrollTo().performClick()
        composeRule.onNodeWithTag("daily_retell_stage_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("daily_complete_checkin_button").performScrollTo().performClick()
        assertTrue(checkedIn)
    }

    @Test fun phraseTransportCanFoldWithoutPausingAndResumeFromPill() {
        var playing by mutableStateOf(true)
        var folded by mutableStateOf<ListeningSource?>(null)
        composeRule.setContent {
            VocaLabTheme {
                val target = ListeningTarget(ListeningSource.PHRASES, playing)
                if (target.expanded(folded)) {
                    ListeningControls(
                        target.source, "第 1/2 句", false, true, 0.5f,
                        {}, {}, { playing = false }, { folded = target.source }, null
                    )
                } else {
                    ListeningPill(target, Modifier) {
                        if (playing) folded = null else playing = true
                    }
                }
            }
        }
        composeRule.onNodeWithTag("daily_speed_selector").assertDoesNotExist()
        composeRule.onNodeWithTag("daily_loop_selector").assertDoesNotExist()
        composeRule.onNodeWithTag("listening_collapse").performClick()
        composeRule.onNodeWithTag("ear_training_player_bar").assertDoesNotExist()
        assertTrue(playing)
        composeRule.onNodeWithTag("listening_shortcut").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("ear_training_play_pause_button").performClick()
        assertTrue(!playing)
        composeRule.onNodeWithTag("ear_training_player_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("listening_shortcut").performClick()
        composeRule.onNodeWithTag("ear_training_player_bar").assertIsDisplayed()
    }

    @Test fun dailyTransportOnlyOffersSupportedActions() {
        var speed: DailyPassageSpeed? = null
        var loop: DailyPassageLoopMode? = null
        var folded = false
        var paused = false
        composeRule.setContent {
            VocaLabTheme {
                ListeningControls(
                    ListeningSource.DAILY, "第 1/8 句", false, true, 0.1f,
                    {}, {}, { paused = true }, { folded = true },
                    DailyOptions(DailyPassageSpeed.SPEED_0_8, DailyPassageLoopMode.PASSAGE_LOOP,
                        { speed = it }, { loop = it }, {})
                )
            }
        }
        composeRule.onNodeWithTag("daily_speed_selector").performClick()
        composeRule.onNodeWithTag("daily_speed_1_2x").performClick()
        assertEquals(DailyPassageSpeed.SPEED_1_2, speed)
        composeRule.onNodeWithTag("daily_loop_selector").performClick()
        composeRule.onNodeWithTag("daily_loop_sentence_loop").performClick()
        assertEquals(DailyPassageLoopMode.SENTENCE_LOOP, loop)
        composeRule.onNodeWithTag("listening_collapse").performClick()
        assertTrue(folded && !paused)
        composeRule.onNodeWithTag("daily_player_play_pause").performClick()
        assertTrue(paused)
    }
}
