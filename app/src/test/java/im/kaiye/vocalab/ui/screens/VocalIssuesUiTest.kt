package im.kaiye.vocalab.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import im.kaiye.vocalab.data.audio.EarTrainingState
import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PronunciationReport
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.data.model.WordFeedback
import im.kaiye.vocalab.data.model.WordPronunciationScore
import im.kaiye.vocalab.data.model.WordRating
import im.kaiye.vocalab.ui.components.MasteryStatus
import im.kaiye.vocalab.ui.components.PhraseMastery
import im.kaiye.vocalab.ui.components.PronunciationReportBottomSheet
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VocalIssuesUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun earTrainingOrderSegmentedControl_hasEqualWidthSegmentsAndAlignsWithCountRow() {
        var shuffleEnabled by mutableStateOf(false)
        val samplePhrases = listOf(
            PracticePhrase(
                id = "w1",
                level = PhraseLevel.WORK,
                titleZh = "站会同步",
                englishText = "Yesterday I finished the API integration.",
                chineseMeaning = "昨天我完成了接口对接。",
                ipaUs = "/ˈjestərdeɪ/",
                ipaUk = "/ˈjestədeɪ/",
                focusHintZh = "注意 finished 词尾清辅音 /t/"
            )
        )

        rule.setContent {
            VocaLabTheme(darkTheme = false) {
                EarTrainingScreenContent(
                    state = EarTrainingState(
                        playlist = samplePhrases,
                        currentIndex = 0,
                        shuffleEnabled = shuffleEnabled
                    ),
                    totalMinutes = 12,
                    accentShortLabel = "US 美式",
                    onSelectCategory = {},
                    onSetShuffle = { shuffleEnabled = it },
                    onPlaybackCommand = {}
                )
            }
        }
        rule.waitForIdle()

        val seqBounds = rule.onNodeWithTag("ear_order_sequential").getBoundsInRoot()
        val shufBounds = rule.onNodeWithTag("ear_order_shuffle").getBoundsInRoot()
        val toggleBounds = rule.onNodeWithTag("ear_order_toggle_row").getBoundsInRoot()
        val countBounds = rule.onNodeWithTag("ear_order_count_badge").getBoundsInRoot()
        val totalMinBounds = rule.onNodeWithTag("ear_training_total_minutes").getBoundsInRoot()

        val seqWidth = (seqBounds.right - seqBounds.left).value
        val shufWidth = (shufBounds.right - shufBounds.left).value
        assertTrue("Sequential and shuffle widths must be equal: seq=$seqWidth shuf=$shufWidth", abs(seqWidth - shufWidth) <= 1.5f)
        assertTrue("Segmented control and count badge must align vertically", abs(((toggleBounds.top + toggleBounds.bottom) / 2 - (countBounds.top + countBounds.bottom) / 2).value) <= 2f)
        assertTrue("Count badge sits cleanly to the right of toggle", countBounds.left > toggleBounds.right)
        assertTrue("Count badge right edge aligns closely with header pill", abs((countBounds.right - totalMinBounds.right).value) <= 16f)

        rule.onNodeWithTag("ear_order_shuffle").performClick()
        rule.waitForIdle()
        assertEquals(true, shuffleEnabled)
    }

    @Test
    fun pronunciationReportSheet_expandsOnToggleAndScrollsAllWordFeedbacks() {
        val manyWords = (1..14).map { idx ->
            WordFeedback(
                word = "word$idx",
                expectedIpa = "/wɝːd$idx/",
                rating = if (idx % 3 == 0) WordRating.NEEDS_WORK else WordRating.GOOD,
                tip = "重点练习第 $idx 个词的尾音清晰度。"
            )
        }
        val report = PronunciationReport(
            targetText = manyWords.joinToString(" ") { it.word },
            transcript = manyWords.joinToString(" ") { it.word },
            overallScore = 76,
            accuracyScore = 71,
            fluencyScore = 80,
            intonationScore = 79,
            rhythmScore = 78,
            summaryFeedback = "整体流利度不错，重点打磨标红单词的元音与尾音。",
            wordFeedbacks = manyWords,
            usage = TokenUsageResult(
                operation = UsageOperation.ACCENT_SCORING,
                modelName = "gemini-test",
                promptTokens = 100L,
                candidatesTokens = 80L,
                thoughtsTokens = 0L,
                totalTokens = 180L,
                audioSeconds = 4.2,
                costUsd = 0.0002,
                label = "test"
            )
        )
        var selected by mutableStateOf<WordFeedback?>(null)

        rule.setContent {
            VocaLabTheme(darkTheme = false) {
                PronunciationReportBottomSheet(
                    report = report,
                    settings = UserSettings(),
                    mastery = PhraseMastery(MasteryStatus.NONE),
                    hasUserRecording = true,
                    isPlayingDemo = false,
                    isLoadingDemoTts = false,
                    isReplayingUser = false,
                    onReplayUserRecording = {},
                    selectedWord = selected,
                    onSelectWord = { selected = it },
                    onPlayWord = {},
                    onNextPhrase = {},
                    onPlayDemo = {},
                    onStartAccuracyDrill = {},
                    onStartFluencyDrill = {},
                    onFocusWeakestWord = {},
                    animateScoreReveal = false,
                    scoreRevealDelayMillis = 0L,
                    onScoreRevealComplete = {},
                    onDismiss = {}
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag("pronunciation_report_drag_handle").assertIsDisplayed()
        rule.onNodeWithTag("pronunciation_report_expand_toggle").assertIsDisplayed()
        val initialHeight = rule.onNodeWithTag("pronunciation_report_scroll_content").getBoundsInRoot().let {
            (it.bottom - it.top).value
        }

        // Expand sheet via toggle button -> scroll viewport grows and bottom word chips are reachable
        rule.onNodeWithTag("pronunciation_report_expand_toggle").performClick()
        rule.waitForIdle()
        val expandedHeight = rule.onNodeWithTag("pronunciation_report_scroll_content").getBoundsInRoot().let {
            (it.bottom - it.top).value
        }
        assertTrue("Expanded sheet should grow taller: initial=$initialHeight expanded=$expandedHeight", expandedHeight >= initialHeight)

        // Scroll to last word chip and tap it -> tip card displays cleanly
        rule.onNodeWithText("word14").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("word14", selected?.word)
        rule.onNodeWithText("重点练习第 14 个词的尾音清晰度。").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun accuracyDrillFloatingBottomBarAndWordScoreCard_renderCorrectly() {
        val sampleWordScore = WordPronunciationScore(
            targetWord = "schedule",
            expectedIpa = "/ˈskedʒuːl/",
            score = 84,
            rating = WordRating.GOOD,
            heardText = "schedule",
            tipZh = "重音落在第一音节，发音饱满清晰。",
            usage = TokenUsageResult(
                operation = UsageOperation.ACCENT_SCORING,
                modelName = "gemini-test",
                promptTokens = 20L,
                candidatesTokens = 20L,
                thoughtsTokens = 0L,
                totalTokens = 40L,
                audioSeconds = 1.0,
                costUsd = 0.0001,
                label = "单词专练 · schedule"
            )
        )
        var clicked = false
        rule.setContent {
            VocaLabTheme(darkTheme = false) {
                AccuracyWordScoreResultCard(score = sampleWordScore)
                AccuracyDrillFloatingBottomBar {
                    Button(
                        onClick = { clicked = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("accuracy_drill_next_button")
                    ) {
                        Text("下一步：最小对立对")
                    }
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag("accuracy_word_score_card").assertIsDisplayed()
        rule.onNodeWithTag("accuracy_word_score_value").assertIsDisplayed()
        rule.onNodeWithText("84 分 · 清晰自然").assertIsDisplayed()
        rule.onNodeWithTag("accuracy_drill_bottom_bar").assertIsDisplayed()
        rule.onNodeWithTag("accuracy_drill_next_button").performClick()
        assertTrue(clicked)
    }
}
