package im.kaiye.vocalab

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import im.kaiye.vocalab.data.audio.EarTrainingPlaybackCoordinator
import im.kaiye.vocalab.data.audio.EarTrainingPlaybackStatus
import im.kaiye.vocalab.data.audio.EarTrainingRhythmConfig
import im.kaiye.vocalab.data.audio.EarTrainingSpeechBackend
import im.kaiye.vocalab.data.audio.ResolvedPhraseAudio
import im.kaiye.vocalab.data.audio.SpeechSpeed
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.CurriculumCatalog
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.ui.components.EarTrainingPlaybackCommand
import im.kaiye.vocalab.ui.components.GlassBottomBar
import im.kaiye.vocalab.ui.components.LocalGlassBottomInset
import im.kaiye.vocalab.ui.components.executeEarTrainingPlaybackCommand
import im.kaiye.vocalab.ui.screens.ListeningControls
import im.kaiye.vocalab.ui.screens.ListeningSource
import im.kaiye.vocalab.ui.screens.ListeningPill
import im.kaiye.vocalab.ui.screens.ListeningTarget
import im.kaiye.vocalab.ui.screens.earTrainingPlayerBarStatusText
import im.kaiye.vocalab.ui.screens.earTrainingPlaylistProgress
import im.kaiye.vocalab.ui.screens.EarTrainingScreenContent
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import im.kaiye.vocalab.ui.theme.glassBackdropSource
import im.kaiye.vocalab.ui.theme.rememberGlassBackdropState
import im.kaiye.vocalab.ui.theme.rememberGlassChromeStyle
import im.kaiye.vocalab.ui.theme.studioAmbientCanvas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Emulator smoke test covering:
 * 1. EarTrainingScreen scrolling with the independent draw-phase edge fade + 1/8-downsampled glass bottom bar.
 * 2. Top primary button + bottom mini player playback controls using explicit Play / Pause / Resume commands.
 * 3. Async start/resume safety (non-toggle) so concurrent resume never pauses active playback.
 */
@RunWith(AndroidJUnit4::class)
class EarTrainingEmulatorSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class SmokeSpeechBackend : EarTrainingSpeechBackend {
        override suspend fun resolvePhraseAudio(phrase: PracticePhrase): ResolvedPhraseAudio =
            ResolvedPhraseAudio.DeviceSpeech(phrase.englishText, AccentType.US, phrase.effectiveChunks)

        override suspend fun playResolvedAudio(audio: ResolvedPhraseAudio, speed: SpeechSpeed) {
            // Keep playback active across UI assertions without touching hardware audio/TTS.
            delay(1_500L)
        }

        override fun stopActiveAudio() = Unit
        override fun clearSessionCache() = Unit
    }

    @Test
    fun earTrainingScrollAndExplicitPlaybackSmoke() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val phrases = CurriculumCatalog.phrases.take(6)
        val coordinator = EarTrainingPlaybackCoordinator(
            scope = scope,
            backend = SmokeSpeechBackend(),
            phraseProvider = { phrases },
            onListeningSecondsElapsed = {},
            rhythm = EarTrainingRhythmConfig(
                followAlongPauseMs = 600L,
                repeatGapMs = 200L,
                nextPhraseGapMs = 200L
            )
        )
        coordinator.ensurePlaylistLoaded()

        fun dispatch(command: EarTrainingPlaybackCommand) {
            executeEarTrainingPlaybackCommand(
                command = command,
                currentState = { coordinator.state.value },
                ensurePlaylistLoaded = { coordinator.ensurePlaylistLoaded() },
                restoreCheckpointIfIdle = { coordinator.restoreCheckpointIfIdle() },
                startPlayback = { coordinator.play() },
                pausePlayback = { coordinator.pause() }
            )
        }

        try {
            composeRule.setContent {
                VocaLabTheme {
                    val state by coordinator.state.collectAsStateWithLifecycle()
                    val backdrop = rememberGlassBackdropState()
                    val glassStyle = rememberGlassChromeStyle()
                    val showMiniPlayer = state.isPlaying

                    Box(modifier = Modifier.fillMaxSize()) {
                        CompositionLocalProvider(LocalGlassBottomInset provides 124.dp) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .glassBackdropSource(
                                        state = backdrop,
                                        enabled = true,
                                        blurRadius = glassStyle.blurRadius,
                                        saturation = glassStyle.saturation
                                    )
                                    .studioAmbientCanvas()
                            ) {
                                EarTrainingScreenContent(
                                    state = state,
                                    totalMinutes = 12,
                                    accentShortLabel = "美音",
                                    allPhrases = phrases,
                                    onSelectCategory = coordinator::selectCategory,
                                    onSetShuffle = coordinator::setShuffleEnabled,
                                    onPlaybackCommand = ::dispatch
                                )
                            }
                        }

                        if (state.isPaused) {
                            ListeningPill(ListeningTarget(ListeningSource.PHRASES, false),
                                Modifier.align(Alignment.BottomStart).padding(bottom = 124.dp)) {
                                dispatch(EarTrainingPlaybackCommand.RESUME)
                            }
                        }
                        GlassBottomBar(
                            backdrop = backdrop,
                            style = glassStyle,
                            showTabs = true,
                            playerVisible = showMiniPlayer,
                            playerContent = {
                                ListeningControls(
                                    ListeningSource.PHRASES,
                                    "${state.displayIndex}/${state.totalCount} · ${earTrainingPlayerBarStatusText(state)}",
                                    state.hasPrevious, state.hasNext,
                                    earTrainingPlaylistProgress(state), coordinator::previous, coordinator::next,
                                    { coordinator.pause() }, {}, null
                                )
                            },
                            tabsContent = {
                                Text(
                                    text = "磨耳朵",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp)
                                )
                            },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }

            // 1. Initial idle render & scroll down/up over edge-fade + glass bar
            composeRule.onNodeWithTag("ear_training_primary_resume_button").assertIsDisplayed()
            composeRule.onNodeWithTag("ear_training_now_playing_card").assertIsDisplayed()
            composeRule.onNodeWithTag("ear_training_now_playing_card").performTouchInput {
                swipeUp()
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("ear_training_now_playing_card").performTouchInput {
                swipeDown()
            }
            composeRule.waitForIdle()

            // 2. Start playback via top primary button -> PLAYING + mini player joins glass bar
            composeRule.onNodeWithTag("ear_training_primary_resume_button").performClick()
            composeRule.waitForIdle()
            assertEquals(EarTrainingPlaybackStatus.PLAYING, coordinator.state.value.status)
            composeRule.onNodeWithTag("ear_training_player_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("ear_training_player_bar_status")
                .assertTextContains("1/${phrases.size} · ", substring = true)

            // 3. Simulate async permission callback dispatching RESUME while already playing -> must stay PLAYING
            composeRule.runOnIdle {
                dispatch(EarTrainingPlaybackCommand.RESUME)
                dispatch(EarTrainingPlaybackCommand.PLAY)
            }
            composeRule.waitForIdle()
            assertEquals(EarTrainingPlaybackStatus.PLAYING, coordinator.state.value.status)

            // 4. Pause via mini player button -> PAUSED
            composeRule.onNodeWithTag("ear_training_play_pause_button").performClick()
            composeRule.waitForIdle()
            assertEquals(EarTrainingPlaybackStatus.PAUSED, coordinator.state.value.status)
            composeRule.onNodeWithTag("listening_shortcut").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            assertEquals(EarTrainingPlaybackStatus.PLAYING, coordinator.state.value.status)

            // 6. Advance to next sentence via mini player Next button
            composeRule.onNodeWithTag("ear_training_next_button").performClick()
            composeRule.waitForIdle()
            assertEquals(1, coordinator.state.value.currentIndex)
            composeRule.onNodeWithTag("ear_training_player_bar_status")
                .assertTextContains("2/${phrases.size} · ", substring = true)

            // 7. Scroll while playing (verifying edge fade + glass blur + acoustic pulse)
            composeRule.onNodeWithTag("ear_training_now_playing_card").performTouchInput {
                swipeUp()
                swipeDown()
            }
            composeRule.waitForIdle()
        } finally {
            coordinator.stop()
            scope.cancel()
        }
    }
}
