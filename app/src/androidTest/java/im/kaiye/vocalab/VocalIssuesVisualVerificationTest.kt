package im.kaiye.vocalab

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import im.kaiye.vocalab.core.AppThemeMode
import im.kaiye.vocalab.data.model.PronunciationReport
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.data.model.WordFeedback
import im.kaiye.vocalab.data.model.WordPronunciationScore
import im.kaiye.vocalab.data.model.WordRating
import im.kaiye.vocalab.ui.components.AccuracyDrillItem
import im.kaiye.vocalab.ui.components.AccuracyDrillStage
import im.kaiye.vocalab.ui.components.AccuracyDrillSubStep
import im.kaiye.vocalab.ui.components.MasteryStatus
import im.kaiye.vocalab.ui.components.PhraseMastery
import im.kaiye.vocalab.ui.components.PronunciationReportBottomSheet
import im.kaiye.vocalab.ui.components.findMinimalPair
import im.kaiye.vocalab.ui.screens.AccuracyDrillFloatingBottomBar
import im.kaiye.vocalab.ui.screens.AccuracyDrillHeader
import im.kaiye.vocalab.ui.screens.AccuracyListenStage
import im.kaiye.vocalab.ui.screens.AccuracyWordDrillStage
import im.kaiye.vocalab.ui.screens.resolveAccuracyDrillNextLabel
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class VocalIssuesVisualVerificationTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun saveScreen(name: String) {
        rule.waitForIdle()
        Thread.sleep(500)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val outDir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "vocal-issues-shots"
        ).apply { mkdirs() }
        FileOutputStream(File(outDir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
    }

    @Test
    fun captureAllVisualFixesLightAndDark() {
        var darkMode by mutableStateOf(false)
        var scene by mutableStateOf(0) // 0 = EarTraining, 1 = ReportSheet, 2 = AccuracyListen, 3 = AccuracyWordScore

        val sampleWords = listOf(
            WordFeedback("Yesterday", "/ˈjestərdeɪ/", WordRating.GOOD, ""),
            WordFeedback("I", "/aɪ/", WordRating.GOOD, ""),
            WordFeedback("finished", "/ˈfɪnɪʃt/", WordRating.FAIR, "词尾 -ed 发清辅音 /t/，不要拖出额外元音。"),
            WordFeedback("the", "/ðə/", WordRating.NEEDS_WORK, "舌尖轻抵上下齿间振动声带，不要发成 /d/。"),
            WordFeedback("structured", "/ˈstrʌktʃərd/", WordRating.NEEDS_WORK, "注意 /str/ 辅音群清晰连贯，词尾 /d/ 轻收。"),
            WordFeedback("output", "/ˈaʊtpʊt/", WordRating.GOOD, ""),
            WordFeedback("for", "/fər/", WordRating.GOOD, ""),
            WordFeedback("the", "/ðə/", WordRating.FAIR, "弱读轻快自然即可。"),
            WordFeedback("result", "/rɪˈzʌlt/", WordRating.GOOD, ""),
            WordFeedback("file", "/faɪl/", WordRating.GOOD, ""),
            WordFeedback("and", "/ənd/", WordRating.GOOD, ""),
            WordFeedback("today", "/təˈdeɪ/", WordRating.GOOD, ""),
            WordFeedback("wiring", "/ˈwaɪərɪŋ/", WordRating.NEEDS_WORK, "双唇圆唇起音 /w/，避免和 /v/ 混淆。"),
            WordFeedback("main", "/meɪn/", WordRating.GOOD, ""),
            WordFeedback("flow", "/floʊ/", WordRating.FAIR, "收尾双元音 /oʊ/ 嘴唇逐渐收圆。")
        )
        val sampleReport = PronunciationReport(
            targetText = "Yesterday I finished the structured output for the result file, and today I'm wiring it into the main flow.",
            transcript = "Yesterday I finished the structured output for the result file, and today I'm wiring it into the main flow.",
            overallScore = 76,
            accuracyScore = 68,
            fluencyScore = 81,
            intonationScore = 79,
            rhythmScore = 78,
            summaryFeedback = "整体语流连贯，重点打磨 structured 与 wiring 的辅音起始与 /ð/ 咬舌摩擦。",
            wordFeedbacks = sampleWords,
            usage = TokenUsageResult(
                operation = UsageOperation.ACCENT_SCORING,
                modelName = "gemini-4-hydrogen",
                promptTokens = 210L,
                candidatesTokens = 140L,
                thoughtsTokens = 0L,
                totalTokens = 350L,
                audioSeconds = 5.4,
                costUsd = 0.0003,
                label = "站会同步昨日与今日进展"
            )
        )
        var selectedWord by mutableStateOf<WordFeedback?>(null)

        val drillItem = AccuracyDrillItem(
            word = "three",
            occurrenceCount = 3,
            sentenceText = "We have three tasks left before we ship the release.",
            sentenceTitle = "发版前进度对齐",
            ipaUs = "/wi hæv θri tæsks lɛft bɪˈfɔr wi ʃɪp ðə rɪˈlis/",
            ipaUk = "/wiː hæv θriː tɑːsks left/",
            wordIpa = "/θriː/",
            minimalPair = findMinimalPair("three"),
            useEntryMemoryAudio = true,
            baselineAccuracyScore = 68
        )
        val sampleWordScore = WordPronunciationScore(
            targetWord = "three",
            expectedIpa = "/θriː/",
            score = 86,
            rating = WordRating.GOOD,
            heardText = "three",
            tipZh = "咬舌清音 /θ/ 清晰自然，长元音 /iː/ 饱满到位，继续保持。",
            usage = TokenUsageResult(
                operation = UsageOperation.ACCENT_SCORING,
                modelName = "gemini-3.5-flash-lite",
                promptTokens = 65L,
                candidatesTokens = 38L,
                thoughtsTokens = 0L,
                totalTokens = 103L,
                audioSeconds = 1.0,
                costUsd = 0.0001,
                label = "单词专练 · three"
            )
        )

        rule.setContent {
            val isDark = darkMode
            DisposableEffect(isDark) {
                rule.activity.enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    }
                )
                onDispose {}
            }

            VocaLabTheme(darkTheme = isDark) {
                when (scene) {
                    0 -> {
                        VocaLabAuthenticatedShell(
                            currentUserId = "ui-visual-verification",
                            userDisplayName = "Visual Test",
                            userEmail = "visual@vocalab.local",
                            isAnonymousAccount = false,
                            onAccountLinked = {},
                            openEarTrainingTrigger = 1,
                            themeMode = if (isDark) AppThemeMode.DARK else AppThemeMode.LIGHT,
                            onSelectThemeMode = {}
                        )
                    }
                    1 -> {
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            PronunciationReportBottomSheet(
                                report = sampleReport,
                                settings = UserSettings(),
                                mastery = PhraseMastery(MasteryStatus.NONE),
                                hasUserRecording = true,
                                isPlayingDemo = false,
                                isLoadingDemoTts = false,
                                isReplayingUser = false,
                                onReplayUserRecording = {},
                                selectedWord = selectedWord,
                                onSelectWord = { selectedWord = it },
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
                    2, 3 -> {
                        val isDrill = scene == 3
                        val stage = if (isDrill) AccuracyDrillStage.DRILL else AccuracyDrillStage.LISTEN
                        val subStep = AccuracyDrillSubStep.WORD_REPEAT_1
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                                AccuracyDrillHeader(
                                    stage = stage,
                                    showStageBar = true,
                                    recentAccuracyAverage = 74,
                                    accuracyDrillCount = 4,
                                    onExit = {}
                                )
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 112.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        if (!isDrill) {
                                            AccuracyListenStage(
                                                item = drillItem,
                                                itemIndex = 0,
                                                totalItems = 3,
                                                settings = UserSettings(),
                                                playingKey = null,
                                                ttsLoadingKey = null,
                                                onPlayWord = {},
                                                onPlaySentence = {},
                                                onPlayMine = {},
                                                onSkipWord = {}
                                            )
                                        } else {
                                            AccuracyWordDrillStage(
                                                item = drillItem,
                                                itemIndex = 0,
                                                totalItems = 3,
                                                subStep = subStep,
                                                playingKey = null,
                                                ttsLoadingKey = null,
                                                hasMicPermission = true,
                                                isRecording = false,
                                                isScoringWord = false,
                                                wordScore = sampleWordScore,
                                                wordScoreFailed = false,
                                                amplitude = 0f,
                                                recordingSec = 0f,
                                                hasTempRecording = true,
                                                tempDurationSec = 1.0f,
                                                errorMsg = null,
                                                onRequestPermission = {},
                                                onPlayWord = {},
                                                onPlaySentence = {},
                                                onToggleRecord = {},
                                                onCancelRecord = {},
                                                onRetryWordScore = {},
                                                onReplayTemp = {},
                                                onSkipWord = {}
                                            )
                                        }
                                    }

                                    AccuracyDrillFloatingBottomBar(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                    ) {
                                        Button(
                                            onClick = {},
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(50.dp)
                                                .testTag(if (isDrill) "accuracy_drill_next_button" else "accuracy_listen_start_drill_button")
                                        ) {
                                            Text(
                                                text = if (isDrill) {
                                                    resolveAccuracyDrillNextLabel(drillItem, 0, 3, subStep)
                                                } else {
                                                    "开始跟读"
                                                },
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Scene 0: Ear Training light & dark
        rule.waitForIdle()
        if (rule.onAllNodesWithTag("ear_order_toggle_row").fetchSemanticsNodes().isEmpty()) {
            rule.onNodeWithTag("nav_tab_ear_training").performClick()
            rule.waitForIdle()
        }
        val seqBounds = rule.onNodeWithTag("ear_order_sequential").assertIsDisplayed().getBoundsInRoot()
        val shufBounds = rule.onNodeWithTag("ear_order_shuffle").assertIsDisplayed().getBoundsInRoot()
        assertTrue(
            "Equal width segments on device: seq=${seqBounds.right - seqBounds.left} shuf=${shufBounds.right - shufBounds.left}",
            abs(((seqBounds.right - seqBounds.left) - (shufBounds.right - shufBounds.left)).value) <= 1.5f
        )
        saveScreen("01-ear-order-light")
        rule.runOnUiThread { darkMode = true }
        saveScreen("02-ear-order-dark")

        // Scene 1: Pronunciation Report Bottom Sheet (initial -> expanded + scrolled + selected word tip)
        rule.runOnUiThread {
            darkMode = false
            selectedWord = null
            scene = 1
        }
        rule.waitForIdle()
        rule.onNodeWithTag("pronunciation_report_drag_handle").assertIsDisplayed()
        saveScreen("03-report-sheet-initial-light")

        rule.onNodeWithTag("pronunciation_report_expand_toggle").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("flow").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("收尾双元音 /oʊ/ 嘴唇逐渐收圆。").performScrollTo().assertIsDisplayed()
        saveScreen("04-report-sheet-expanded-scrolled-light")

        rule.runOnUiThread { darkMode = true }
        rule.waitForIdle()
        saveScreen("05-report-sheet-expanded-dark")

        // Scene 2: Accuracy Drill Listen stage (fixed floating bottom button without scrolling)
        rule.runOnUiThread {
            darkMode = false
            scene = 2
        }
        rule.waitForIdle()
        rule.onNodeWithTag("accuracy_drill_bottom_bar").assertIsDisplayed()
        rule.onNodeWithTag("accuracy_listen_start_drill_button").assertIsDisplayed()
        saveScreen("06-accuracy-listen-floating-light")

        // Scene 3: Accuracy Drill Word-Level Scoring + fixed floating bottom button (light & dark)
        rule.runOnUiThread {
            darkMode = false
            scene = 3
        }
        rule.waitForIdle()
        rule.onNodeWithTag("accuracy_word_score_card").assertIsDisplayed()
        rule.onNodeWithTag("accuracy_drill_bottom_bar").assertIsDisplayed()
        rule.onNodeWithTag("accuracy_drill_next_button").assertIsDisplayed()
        saveScreen("07-accuracy-word-score-light")

        rule.runOnUiThread { darkMode = true }
        rule.waitForIdle()
        saveScreen("08-accuracy-word-score-dark")
    }
}
