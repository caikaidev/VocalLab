package im.kaiye.vocalab.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.data.model.WordPronunciationScore
import im.kaiye.vocalab.data.model.WordRating
import im.kaiye.vocalab.ui.ACCURACY_ITEM_LOCAL_AUDIO_KEY
import im.kaiye.vocalab.ui.FLUENCY_DRILL_TEMP_AUDIO_KEY
import im.kaiye.vocalab.ui.USER_ACCENT_AUDIO_KEY
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.components.AccuracyDrillItem
import im.kaiye.vocalab.ui.components.AccuracyDrillSession
import im.kaiye.vocalab.ui.components.AccuracyDrillStage
import im.kaiye.vocalab.ui.components.AccuracyDrillSubStep
import im.kaiye.vocalab.ui.components.AnalyzingSketchWaveform
import im.kaiye.vocalab.ui.components.LiveWaveformBars
import im.kaiye.vocalab.ui.components.MicPermissionCard
import im.kaiye.vocalab.ui.components.buildAccuracyRetestSummary
import im.kaiye.vocalab.ui.components.colorFor
import im.kaiye.vocalab.ui.components.containerColorFor
import im.kaiye.vocalab.ui.components.resolveAccuracyDrillSingleWordTarget
import im.kaiye.vocalab.ui.components.scoreBand
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalSemanticScoreColors

@Composable
fun AccuracyDrillOverlay(
    session: AccuracyDrillSession,
    viewModel: VocaLabViewModel,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val playingKey by viewModel.playingAudioKey.collectAsStateWithLifecycle()
    val ttsLoadingKey by viewModel.ttsLoadingKey.collectAsStateWithLifecycle()
    val amplitude by viewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val recordingSec by viewModel.recordingSeconds.collectAsStateWithLifecycle()

    val isDrillRecording by viewModel.drillRecordingActive.collectAsStateWithLifecycle()
    val hasDrillTempRecording by viewModel.hasDrillTempRecording.collectAsStateWithLifecycle()
    val drillTempDurationSec by viewModel.drillTempDurationSec.collectAsStateWithLifecycle()
    val drillError by viewModel.drillError.collectAsStateWithLifecycle()
    val isDrillWordScoring by viewModel.drillWordScoring.collectAsStateWithLifecycle()
    val drillWordScore by viewModel.drillWordScore.collectAsStateWithLifecycle()
    val drillWordScoreFailed by viewModel.drillWordScoreFailed.collectAsStateWithLifecycle()

    val isAccentRecording by viewModel.accentRecordingActive.collectAsStateWithLifecycle()
    val isAccentAnalyzing by viewModel.accentAnalyzing.collectAsStateWithLifecycle()
    val accentScoreFailed by viewModel.accentScoreFailed.collectAsStateWithLifecycle()
    val accentError by viewModel.accentError.collectAsStateWithLifecycle()
    val hasLatestAccentRecording by viewModel.hasLatestAccentRecording.collectAsStateWithLifecycle()
    val latestAccentDurationSec by viewModel.latestAccentDurationSec.collectAsStateWithLifecycle()

    val recentAccuracyAvg by viewModel.recentAccuracyAverage.collectAsStateWithLifecycle()
    val accuracyDrillCount by viewModel.accuracyDrillCount.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var pendingRecordAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        val pending = pendingRecordAction
        pendingRecordAction = null
        if (granted) {
            pending?.invoke()
        }
    }

    fun runWithMicPermission(action: () -> Unit) {
        if (hasMicPermission) {
            action()
        } else {
            pendingRecordAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    BackHandler {
        onExit()
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("accuracy_drill_overlay")
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            AccuracyDrillHeader(
                stage = session.stage,
                showStageBar = !session.isEmpty,
                recentAccuracyAverage = recentAccuracyAvg,
                accuracyDrillCount = accuracyDrillCount,
                onExit = onExit
            )

            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )

            val scrollState = rememberScrollState()
            LaunchedEffect(
                session.stage,
                session.currentItemIndex,
                session.drillSubStep,
                session.retestReport != null
            ) {
                scrollState.scrollTo(0)
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (session.isEmpty) {
                        AccuracyDrillEmptyState()
                    } else {
                        when (session.stage) {
                            AccuracyDrillStage.LISTEN -> {
                                val item = session.currentItem ?: return@Column
                                AccuracyListenStage(
                                    item = item,
                                    itemIndex = session.currentItemIndex,
                                    totalItems = session.items.size,
                                    settings = settings,
                                    playingKey = playingKey,
                                    ttsLoadingKey = ttsLoadingKey,
                                    onPlayWord = {
                                        viewModel.playSpeech(
                                            audioKey = accuracyWordAudioKey(item.word),
                                            text = item.word,
                                            label = "目标词 · ${item.word}",
                                            slowOverride = false
                                        )
                                    },
                                    onPlaySentence = {
                                        viewModel.playSpeech(
                                            audioKey = accuracySentenceAudioKey(item.sentenceText),
                                            text = item.sentenceText,
                                            label = item.sentenceTitle,
                                            slowOverride = false
                                        )
                                    },
                                    onPlayMine = { viewModel.playAccuracyItemLocalRecording(item) },
                                    onSkipWord = { viewModel.skipAccuracyCurrentWord() }
                                )
                            }

                            AccuracyDrillStage.DRILL -> {
                                val item = session.currentItem ?: return@Column
                                AccuracyWordDrillStage(
                                    item = item,
                                    itemIndex = session.currentItemIndex,
                                    totalItems = session.items.size,
                                    subStep = session.drillSubStep,
                                    playingKey = playingKey,
                                    ttsLoadingKey = ttsLoadingKey,
                                    hasMicPermission = hasMicPermission,
                                    isRecording = isDrillRecording,
                                    isScoringWord = isDrillWordScoring,
                                    wordScore = drillWordScore,
                                    wordScoreFailed = drillWordScoreFailed,
                                    amplitude = amplitude,
                                    recordingSec = recordingSec,
                                    hasTempRecording = hasDrillTempRecording,
                                    tempDurationSec = drillTempDurationSec,
                                    errorMsg = drillError,
                                    onRequestPermission = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    onPlayWord = { word ->
                                        viewModel.playSpeech(
                                            audioKey = accuracyWordAudioKey(word),
                                            text = word,
                                            label = "单词 · $word",
                                            slowOverride = false
                                        )
                                    },
                                    onPlaySentence = {
                                        viewModel.playSpeech(
                                            audioKey = accuracySentenceAudioKey(item.sentenceText),
                                            text = item.sentenceText,
                                            label = item.sentenceTitle,
                                            slowOverride = false
                                        )
                                    },
                                    onToggleRecord = {
                                        runWithMicPermission { viewModel.toggleDrillRecording() }
                                    },
                                    onCancelRecord = { viewModel.cancelDrillRecording() },
                                    onRetryWordScore = { viewModel.retryDrillWordScoring() },
                                    onReplayTemp = { viewModel.playDrillTempRecording() },
                                    onSkipWord = { viewModel.skipAccuracyCurrentWord() }
                                )
                            }

                            AccuracyDrillStage.RETEST -> {
                                val retestItem = session.retestItem ?: return@Column
                                AccuracyRetestStage(
                                    session = session,
                                    retestItem = retestItem,
                                    settings = settings,
                                    hasMicPermission = hasMicPermission,
                                    isRecording = isAccentRecording,
                                    isAnalyzing = isAccentAnalyzing,
                                    errorMsg = accentError,
                                    amplitude = amplitude,
                                    recordingSec = recordingSec,
                                    hasUserRecording = hasLatestAccentRecording,
                                    userRecordingSec = latestAccentDurationSec,
                                    isReplayingUser = playingKey == USER_ACCENT_AUDIO_KEY,
                                    onRequestPermission = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    onReplayUser = { viewModel.playUserAccentRecording() }
                                )
                            }
                        }
                    }
                }

                // Fixed floating bottom action bar — always accessible without scrolling
                AccuracyDrillFloatingBottomBar(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    if (session.isEmpty) {
                        Button(
                            onClick = onExit,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("accuracy_drill_empty_back_button")
                        ) {
                            Text(
                                text = "返回先跟读攒数据",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    } else {
                        when (session.stage) {
                            AccuracyDrillStage.LISTEN -> {
                                Button(
                                    onClick = { viewModel.advanceAccuracyToDrill() },
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("accuracy_listen_start_drill_button")
                                ) {
                                    Text(
                                        text = "开始跟读",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }

                            AccuracyDrillStage.DRILL -> {
                                val item = session.currentItem
                                val nextLabel = if (item != null) {
                                    resolveAccuracyDrillNextLabel(
                                        item = item,
                                        itemIndex = session.currentItemIndex,
                                        totalItems = session.items.size,
                                        subStep = session.drillSubStep
                                    )
                                } else {
                                    "下一步"
                                }
                                Button(
                                    onClick = { viewModel.advanceAccuracyStep() },
                                    enabled = !isDrillRecording && !isDrillWordScoring,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("accuracy_drill_next_button")
                                ) {
                                    Text(
                                        text = nextLabel,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }

                            AccuracyDrillStage.RETEST -> {
                                if (session.retestReport != null) {
                                    Button(
                                        onClick = onExit,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                            .testTag("accuracy_retest_done_button")
                                    ) {
                                        Text(
                                            text = "完成",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (accentScoreFailed && !isAccentAnalyzing && !isAccentRecording) {
                                            OutlinedButton(
                                                onClick = { viewModel.retryAccentScoring() },
                                                shape = RoundedCornerShape(50),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(44.dp)
                                                    .testTag("accuracy_retest_retry_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Refresh,
                                                    contentDescription = "重新评分",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("重新评分")
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (isAccentRecording) {
                                                OutlinedButton(
                                                    onClick = { viewModel.cancelRecording() },
                                                    shape = RoundedCornerShape(50),
                                                    modifier = Modifier.height(50.dp)
                                                ) {
                                                    Text("取消")
                                                }
                                            }

                                            Button(
                                                onClick = {
                                                    runWithMicPermission { viewModel.toggleAccentRecording() }
                                                },
                                                enabled = !isAccentAnalyzing,
                                                shape = RoundedCornerShape(50),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (isAccentRecording) {
                                                        MaterialTheme.colorScheme.tertiary
                                                    } else {
                                                        MaterialTheme.colorScheme.primary
                                                    },
                                                    contentColor = if (isAccentRecording) {
                                                        MaterialTheme.colorScheme.onTertiary
                                                    } else {
                                                        MaterialTheme.colorScheme.onPrimary
                                                    }
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(50.dp)
                                                    .testTag("accuracy_retest_record_button")
                                            ) {
                                                Icon(
                                                    imageVector = if (isAccentRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                                    contentDescription = when {
                                                        isAccentAnalyzing -> "评分中"
                                                        isAccentRecording -> "结束并评分"
                                                        else -> "开始复测录音"
                                                    },
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = when {
                                                        isAccentAnalyzing -> "评分中…"
                                                        isAccentRecording -> "结束并评分"
                                                        accentScoreFailed -> "重新录制复测"
                                                        else -> "开始复测录音"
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
        }
    }
}

private fun accuracyWordAudioKey(word: String): String =
    "accuracy_word_${word.lowercase()}"

private fun accuracySentenceAudioKey(sentenceText: String): String =
    "accuracy_sentence_${sentenceText.hashCode()}"

@Composable
internal fun AccuracyDrillHeader(
    stage: AccuracyDrillStage,
    showStageBar: Boolean,
    recentAccuracyAverage: Int?,
    accuracyDrillCount: Int,
    onExit: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "准确度专练",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                val avgText = recentAccuracyAverage?.let { "$it 分" } ?: "—"
                Text(
                    text = "近 10 次准确度均分 $avgText · 已专练 $accuracyDrillCount 次",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("accuracy_drill_stats_line")
                )
            }
            IconButton(
                onClick = onExit,
                modifier = Modifier.testTag("accuracy_drill_exit_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "退出专练",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (showStageBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccuracyDrillStage.entries.forEach { item ->
                    val isCompleted = item.stepIndex < stage.stepIndex
                    val isCurrent = item == stage
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    when {
                                        isCurrent -> MaterialTheme.colorScheme.primary
                                        isCompleted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    }
                                )
                        )
                        Text(
                            text = "${item.stepIndex + 1}. ${item.labelZh}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = when {
                                isCurrent -> MaterialTheme.colorScheme.primary
                                isCompleted -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.outline
                            },
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AccuracyDrillFloatingBottomBar(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.96f),
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("accuracy_drill_bottom_bar")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            content()
        }
    }
}

internal fun resolveAccuracyDrillNextLabel(
    item: AccuracyDrillItem,
    itemIndex: Int,
    totalItems: Int,
    subStep: AccuracyDrillSubStep
): String {
    val pair = item.minimalPair
    return when (subStep) {
        AccuracyDrillSubStep.WORD_REPEAT_1 -> "下一步：目标词第 2 遍"
        AccuracyDrillSubStep.WORD_REPEAT_2 ->
            if (pair != null) "下一步：最小对立对" else "下一步：整句跟读"
        AccuracyDrillSubStep.MINIMAL_PAIR_TARGET ->
            "下一步：跟读对立词「${pair?.contrastWord.orEmpty()}」"
        AccuracyDrillSubStep.MINIMAL_PAIR_CONTRAST -> "下一步：整句跟读"
        AccuracyDrillSubStep.FULL_SENTENCE ->
            if (itemIndex < totalItems - 1) {
                "下一个词（${itemIndex + 2}/$totalItems）"
            } else {
                "进入复测"
            }
    }
}

@Composable
private fun AccuracyDrillEmptyState() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("accuracy_drill_empty_card")
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "暂时还没有薄弱词数据",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "先完成几句日常跟读评分，系统会自动积累你的高频薄弱词。攒出薄弱词后，再进入准确度专练即可逐词对听、练习最小对立对并完成整句复测。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun AccuracyListenStage(
    item: AccuracyDrillItem,
    itemIndex: Int,
    totalItems: Int,
    settings: UserSettings,
    playingKey: String?,
    ttsLoadingKey: String?,
    onPlayWord: () -> Unit,
    onPlaySentence: () -> Unit,
    onPlayMine: () -> Unit,
    onSkipWord: () -> Unit
) {
    val semantic = LocalSemanticScoreColors.current
    val baselineBand = scoreBand(item.baselineAccuracyScore)
    val wordKey = accuracyWordAudioKey(item.word)
    val sentenceKey = accuracySentenceAudioKey(item.sentenceText)
    val isPlayingWord = playingKey == wordKey
    val isLoadingWord = ttsLoadingKey == wordKey
    val isPlayingSentence = playingKey == sentenceKey
    val isLoadingSentence = ttsLoadingKey == sentenceKey
    val isPlayingMine = playingKey == ACCURACY_ITEM_LOCAL_AUDIO_KEY
    val ipaText = if (settings.accentEnum == AccentType.UK) item.ipaUk else item.ipaUs

    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
    val highlightedSentence = remember(item.sentenceText, item.word, highlightBg, highlightFg) {
        buildHighlightedWordSentence(
            sentence = item.sentenceText,
            targetWord = item.word,
            highlightBg = highlightBg,
            highlightFg = highlightFg
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "对听 · 目标词 ${itemIndex + 1}/$totalItems",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        TextButton(
            onClick = onSkipWord,
            modifier = Modifier.testTag("accuracy_listen_skip_word_button")
        ) {
            Text(if (itemIndex < totalItems - 1) "跳过此词" else "跳到复测")
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = item.word,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("accuracy_target_word_text")
                    )
                    if (item.wordIpa.isNotBlank()) {
                        Text(
                            text = item.wordIpa,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (item.occurrenceCount > 0) {
                    Surface(
                        color = semantic.containerColorFor(baselineBand.tier),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "薄弱 ${item.occurrenceCount} 次",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.colorFor(baselineBand.tier),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Text(
                text = "已练原句 · ${item.sentenceTitle}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
            Text(
                text = highlightedSentence,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (ipaText.isNotBlank()) {
                Text(
                    text = ipaText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Text(
                text = "先听清目标词的单个音素，再听它在整句里的读法；有原句录音时可以对照听一听。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "三步对听",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            AccuracyAudioActionPill(
                label = when {
                    isLoadingWord -> "合成中…"
                    isPlayingWord -> "停止朗读目标词"
                    else -> "1. 听目标词 · ${item.word}"
                },
                isActive = isPlayingWord,
                isLoading = isLoadingWord,
                icon = if (isPlayingWord) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                onClick = onPlayWord,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("accuracy_listen_play_word_button")
            )

            AccuracyAudioActionPill(
                label = when {
                    isLoadingSentence -> "合成中…"
                    isPlayingSentence -> "停止整句示范"
                    else -> "2. 听整句示范"
                },
                isActive = isPlayingSentence,
                isLoading = isLoadingSentence,
                icon = if (isPlayingSentence) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                onClick = onPlaySentence,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("accuracy_listen_play_sentence_button")
            )

            if (item.hasLocalRecording) {
                AccuracyAudioActionPill(
                    label = if (isPlayingMine) "停止回放我的整句" else "3. 听我的整句录音",
                    isActive = isPlayingMine,
                    isLoading = false,
                    icon = if (isPlayingMine) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    onClick = onPlayMine,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("accuracy_listen_play_mine_button")
                )
            }
        }
    }
}

@Composable
internal fun AccuracyWordDrillStage(
    item: AccuracyDrillItem,
    itemIndex: Int,
    totalItems: Int,
    subStep: AccuracyDrillSubStep,
    playingKey: String?,
    ttsLoadingKey: String?,
    hasMicPermission: Boolean,
    isRecording: Boolean,
    isScoringWord: Boolean,
    wordScore: WordPronunciationScore?,
    wordScoreFailed: Boolean,
    amplitude: Float,
    recordingSec: Float,
    hasTempRecording: Boolean,
    tempDurationSec: Float,
    errorMsg: String?,
    onRequestPermission: () -> Unit,
    onPlayWord: (String) -> Unit,
    onPlaySentence: () -> Unit,
    onToggleRecord: () -> Unit,
    onCancelRecord: () -> Unit,
    onRetryWordScore: () -> Unit,
    onReplayTemp: () -> Unit,
    onSkipWord: () -> Unit
) {
    val pair = item.minimalPair
    val isReplayingTemp = playingKey == FLUENCY_DRILL_TEMP_AUDIO_KEY
    val singleWordTarget = remember(item, subStep) {
        resolveAccuracyDrillSingleWordTarget(item, subStep)
    }
    val supportsSingleWordScoring = singleWordTarget != null

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "词 ${itemIndex + 1}/$totalItems · ${subStep.labelZh}",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        TextButton(
            onClick = onSkipWord,
            modifier = Modifier.testTag("accuracy_drill_skip_word_button")
        ) {
            Text(if (itemIndex < totalItems - 1) "跳过此词" else "跳到复测")
        }
    }

    // Sub-step pills
    val orderedSubSteps = remember(pair != null) {
        if (pair != null) {
            listOf(
                AccuracyDrillSubStep.WORD_REPEAT_1 to "词 ×1",
                AccuracyDrillSubStep.WORD_REPEAT_2 to "词 ×2",
                AccuracyDrillSubStep.MINIMAL_PAIR_TARGET to "对立·词",
                AccuracyDrillSubStep.MINIMAL_PAIR_CONTRAST to "对立·对",
                AccuracyDrillSubStep.FULL_SENTENCE to "整句"
            )
        } else {
            listOf(
                AccuracyDrillSubStep.WORD_REPEAT_1 to "目标词 ×1",
                AccuracyDrillSubStep.WORD_REPEAT_2 to "目标词 ×2",
                AccuracyDrillSubStep.FULL_SENTENCE to "整句 ×1"
            )
        }
    }
    val currentSubIdx = orderedSubSteps.indexOfFirst { it.first == subStep }.coerceAtLeast(0)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        orderedSubSteps.forEachIndexed { idx, (_, shortLabel) ->
            val active = idx == currentSubIdx
            val completed = idx < currentSubIdx
            Surface(
                color = when {
                    active -> MaterialTheme.colorScheme.primaryContainer
                    completed -> MaterialTheme.colorScheme.surfaceContainerLow
                    else -> MaterialTheme.colorScheme.surfaceContainerLowest
                },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    1.dp,
                    if (active) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = shortLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = when {
                            active -> MaterialTheme.colorScheme.onPrimaryContainer
                            completed -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    // Sub-step main card
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (subStep) {
                AccuracyDrillSubStep.WORD_REPEAT_1,
                AccuracyDrillSubStep.WORD_REPEAT_2 -> {
                    val passNum = if (subStep == AccuracyDrillSubStep.WORD_REPEAT_1) 1 else 2
                    val wordKey = accuracyWordAudioKey(item.word)
                    val isPlayingWord = playingKey == wordKey
                    val isLoadingWord = ttsLoadingKey == wordKey

                    Text(
                        text = "目标词孤立跟读（第 $passNum/2 次）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = item.word,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (item.wordIpa.isNotBlank()) {
                        Text(
                            text = item.wordIpa,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = if (passNum == 1) {
                            "放慢语速把每个音素咬清楚，录完可立刻回放自听。"
                        } else {
                            "再跟读一遍巩固口型与舌位，保持清晰稳定。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AccuracyAudioActionPill(
                        label = when {
                            isLoadingWord -> "合成中…"
                            isPlayingWord -> "停止示范"
                            else -> "听目标词示范"
                        },
                        isActive = isPlayingWord,
                        isLoading = isLoadingWord,
                        icon = if (isPlayingWord) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                        onClick = { onPlayWord(item.word) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                AccuracyDrillSubStep.MINIMAL_PAIR_TARGET,
                AccuracyDrillSubStep.MINIMAL_PAIR_CONTRAST -> {
                    if (pair != null) {
                        val isTargetTurn = subStep == AccuracyDrillSubStep.MINIMAL_PAIR_TARGET
                        val targetKey = accuracyWordAudioKey(pair.targetWord)
                        val contrastKey = accuracyWordAudioKey(pair.contrastWord)
                        val isPlayingTarget = playingKey == targetKey
                        val isLoadingTarget = ttsLoadingKey == targetKey
                        val isPlayingContrast = playingKey == contrastKey
                        val isLoadingContrast = ttsLoadingKey == contrastKey

                        Text(
                            text = "最小对立对 · ${pair.contrastLabelZh}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("accuracy_minimal_pair_header")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MinimalPairWordTile(
                                word = pair.targetWord,
                                ipa = pair.targetIpa,
                                roleLabel = "目标词",
                                isActive = isTargetTurn,
                                modifier = Modifier.weight(1f)
                            )
                            MinimalPairWordTile(
                                word = pair.contrastWord,
                                ipa = pair.contrastIpa,
                                roleLabel = "对立词",
                                isActive = !isTargetTurn,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text(
                            text = pair.tipZh,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AccuracyAudioActionPill(
                                label = when {
                                    isLoadingTarget -> "合成中…"
                                    isPlayingTarget -> "停止"
                                    else -> "听 ${pair.targetWord}"
                                },
                                isActive = isPlayingTarget,
                                isLoading = isLoadingTarget,
                                icon = if (isPlayingTarget) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                onClick = { onPlayWord(pair.targetWord) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("accuracy_pair_play_target_button")
                            )
                            AccuracyAudioActionPill(
                                label = when {
                                    isLoadingContrast -> "合成中…"
                                    isPlayingContrast -> "停止"
                                    else -> "听 ${pair.contrastWord}"
                                },
                                isActive = isPlayingContrast,
                                isLoading = isLoadingContrast,
                                icon = if (isPlayingContrast) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                onClick = { onPlayWord(pair.contrastWord) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("accuracy_pair_play_contrast_button")
                            )
                        }
                    }
                }

                AccuracyDrillSubStep.FULL_SENTENCE -> {
                    val sentenceKey = accuracySentenceAudioKey(item.sentenceText)
                    val isPlayingSentence = playingKey == sentenceKey
                    val isLoadingSentence = ttsLoadingKey == sentenceKey
                    val highlightBg = MaterialTheme.colorScheme.primaryContainer
                    val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
                    val highlighted = remember(item.sentenceText, item.word, highlightBg, highlightFg) {
                        buildHighlightedWordSentence(
                            sentence = item.sentenceText,
                            targetWord = item.word,
                            highlightBg = highlightBg,
                            highlightFg = highlightFg
                        )
                    }

                    Text(
                        text = "放回原句 · 整句跟读（×1，不评分）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = highlighted,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "把刚才练稳的「${item.word}」放回完整语境里自然读一遍。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AccuracyAudioActionPill(
                        label = when {
                            isLoadingSentence -> "合成中…"
                            isPlayingSentence -> "停止整句示范"
                            else -> "听整句示范"
                        },
                        isActive = isPlayingSentence,
                        isLoading = isLoadingSentence,
                        icon = if (isPlayingSentence) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                        onClick = onPlaySentence,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    if (!hasMicPermission) {
        MicPermissionCard(onRequestPermission = onRequestPermission)
    }

    val recordIdleLabel = when (subStep) {
        AccuracyDrillSubStep.WORD_REPEAT_1 -> "录「${item.word}」并评分 (1/2)"
        AccuracyDrillSubStep.WORD_REPEAT_2 -> "录「${item.word}」并评分 (2/2)"
        AccuracyDrillSubStep.MINIMAL_PAIR_TARGET -> "录目标词「${pair?.targetWord ?: item.word}」并评分"
        AccuracyDrillSubStep.MINIMAL_PAIR_CONTRAST -> "录对立词「${pair?.contrastWord.orEmpty()}」并评分"
        AccuracyDrillSubStep.FULL_SENTENCE -> "整句跟读录音"
    }

    AccuracyWordRecorderCard(
        idleButtonLabel = recordIdleLabel,
        singleWordTarget = singleWordTarget?.word,
        isRecording = isRecording,
        isScoringWord = isScoringWord,
        wordScore = wordScore,
        wordScoreFailed = wordScoreFailed,
        amplitude = amplitude,
        recordingSec = recordingSec,
        hasTempRecording = hasTempRecording,
        tempDurationSec = tempDurationSec,
        isReplayingTemp = isReplayingTemp,
        errorMsg = errorMsg,
        onToggleRecord = onToggleRecord,
        onCancelRecord = onCancelRecord,
        onRetryWordScore = onRetryWordScore,
        onReplayTemp = onReplayTemp
    )
}

@Composable
private fun MinimalPairWordTile(
    word: String,
    ipa: String,
    roleLabel: String,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = roleLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline
                }
            )
            Text(
                text = word,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (isActive) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            if (ipa.isNotBlank()) {
                Text(
                    text = ipa,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = if (isActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

@Composable
private fun AccuracyWordRecorderCard(
    idleButtonLabel: String,
    singleWordTarget: String?,
    isRecording: Boolean,
    isScoringWord: Boolean,
    wordScore: WordPronunciationScore?,
    wordScoreFailed: Boolean,
    amplitude: Float,
    recordingSec: Float,
    hasTempRecording: Boolean,
    tempDurationSec: Float,
    isReplayingTemp: Boolean,
    errorMsg: String?,
    onToggleRecord: () -> Unit,
    onCancelRecord: () -> Unit,
    onRetryWordScore: () -> Unit,
    onReplayTemp: () -> Unit
) {
    val isSingleWordMode = !singleWordTarget.isNullOrBlank()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when {
                isRecording -> {
                    LiveWaveformBars(
                        amplitude = amplitude,
                        isRecording = true,
                        barHeight = 28.dp
                    )
                    Text(
                        text = if (isSingleWordMode) {
                            "录音中 ${"%.1f".format(recordingSec)}s · 停止后自动给「$singleWordTarget」评分"
                        } else {
                            "录音中 ${"%.1f".format(recordingSec)}s · 整句热身自听"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }

                isScoringWord -> {
                    AnalyzingSketchWaveform(
                        waveHeight = 28.dp,
                        isActive = true,
                        fadeOutWhenInactive = false
                    )
                    Text(
                        text = "正在评估单词「${singleWordTarget.orEmpty()}」音素准确度…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("accuracy_word_scoring_indicator")
                    )
                }

                else -> {
                    Text(
                        text = if (isSingleWordMode) {
                            "单次录制该单词即可获得独立评分与口型纠音建议"
                        } else {
                            "整句热身仅本地自听，下一步进入整句复测正式评分"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            if (wordScore != null && !isRecording && !isScoringWord) {
                AccuracyWordScoreResultCard(score = wordScore)
            }

            if (errorMsg != null) {
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (wordScoreFailed && !isRecording && !isScoringWord) {
                OutlinedButton(
                    onClick = onRetryWordScore,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .testTag("accuracy_word_retry_score_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "重新给单词评分",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("重新评分")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isRecording) {
                    OutlinedButton(
                        onClick = onCancelRecord,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text("取消")
                    }
                }

                Button(
                    onClick = onToggleRecord,
                    enabled = !isScoringWord,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecording) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (isRecording) {
                            MaterialTheme.colorScheme.onTertiary
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("accuracy_drill_record_button")
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = when {
                            isScoringWord -> "单词评分中"
                            isRecording && isSingleWordMode -> "结束并评分"
                            isRecording -> "停止录音"
                            else -> idleButtonLabel
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            isScoringWord -> "评分中…"
                            isRecording && isSingleWordMode -> "结束并评分"
                            isRecording -> "停止录音"
                            wordScore != null -> "重录「${singleWordTarget.orEmpty()}」"
                            else -> idleButtonLabel
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (hasTempRecording && !isRecording) {
                AccuracyAudioActionPill(
                    label = if (isReplayingTemp) {
                        "停止回放"
                    } else {
                        "回放刚才录音 ${"%.1f".format(tempDurationSec)}s"
                    },
                    isActive = isReplayingTemp,
                    isLoading = false,
                    icon = if (isReplayingTemp) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    onClick = onReplayTemp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("accuracy_drill_replay_button")
                )
            }
        }
    }
}

@Composable
internal fun AccuracyWordScoreResultCard(
    score: WordPronunciationScore
) {
    val semantic = LocalSemanticScoreColors.current
    val (bg, fg, labelZh) = when (score.rating) {
        WordRating.GOOD -> Triple(semantic.goodContainer, semantic.good, "清晰自然")
        WordRating.FAIR -> Triple(semantic.fairContainer, semantic.fair, "还需打磨")
        WordRating.NEEDS_WORK -> Triple(semantic.needsWorkContainer, semantic.needsWork, "重点纠正")
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("accuracy_word_score_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = score.targetWord,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (score.expectedIpa.isNotBlank()) {
                        Text(
                            text = score.expectedIpa,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = bg,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "${score.score} 分 · $labelZh",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = fg,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("accuracy_word_score_value")
                        )
                    }
                }
            }

            if (score.heardText.isNotBlank()) {
                Text(
                    text = "识别为：“${score.heardText}”",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = score.tipZh,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("accuracy_word_score_tip")
            )
        }
    }
}

@Composable
private fun AccuracyRetestStage(
    session: AccuracyDrillSession,
    retestItem: AccuracyDrillItem,
    settings: UserSettings,
    hasMicPermission: Boolean,
    isRecording: Boolean,
    isAnalyzing: Boolean,
    errorMsg: String?,
    amplitude: Float,
    recordingSec: Float,
    hasUserRecording: Boolean,
    userRecordingSec: Float,
    isReplayingUser: Boolean,
    onRequestPermission: () -> Unit,
    onReplayUser: () -> Unit
) {
    val retestReport = session.retestReport
    val ipaText = if (settings.accentEnum == AccentType.UK) retestItem.ipaUk else retestItem.ipaUs
    val baselineScore = if (retestItem.baselineAccuracyScore > 0) {
        retestItem.baselineAccuracyScore
    } else {
        session.entryAccuracyScore
    }

    if (retestReport != null) {
        val semantic = LocalSemanticScoreColors.current
        val differentRetestTitle = if (session.isRetestDifferentFromEntry) {
            retestItem.sentenceTitle.trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }
        val summary = remember(baselineScore, retestReport.accuracyScore, differentRetestTitle) {
            buildAccuracyRetestSummary(
                entryAccuracyScore = baselineScore,
                retestAccuracyScore = retestReport.accuracyScore,
                retestSentenceTitle = differentRetestTitle
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("accuracy_retest_result_card")
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = CircleShape,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "专练完成",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Text(
                    text = "准确度复测完成",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // Band transition pills (Accuracy only, no raw score delta)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = semantic.containerColorFor(summary.entryBand.tier),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = summary.entryBand.labelZh,
                            style = MaterialTheme.typography.titleMedium,
                            color = semantic.colorFor(summary.entryBand.tier),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                    Text(
                        text = "→",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = semantic.containerColorFor(summary.retestBand.tier),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = summary.retestBand.labelZh,
                            style = MaterialTheme.typography.titleMedium,
                            color = semantic.colorFor(summary.retestBand.tier),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                Text(
                    text = summary.bandTransitionText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("accuracy_retest_band_text")
                )

                Text(
                    text = summary.statusMessageZh,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("accuracy_retest_status_text")
                )

                if (hasUserRecording) {
                    AccuracyAudioActionPill(
                        label = if (isReplayingUser) {
                            "停止回放"
                        } else {
                            "听这次复测录音 ${"%.1f".format(userRecordingSec)}s"
                        },
                        isActive = isReplayingUser,
                        isLoading = false,
                        icon = if (isReplayingUser) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        onClick = onReplayUser,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        return
    }

    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
    val highlightedRetest = remember(retestItem.sentenceText, retestItem.word, highlightBg, highlightFg) {
        buildHighlightedWordSentence(
            sentence = retestItem.sentenceText,
            targetWord = retestItem.word,
            highlightBg = highlightBg,
            highlightFg = highlightFg
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "复测 · 整句完整朗读一遍",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Text(
                text = highlightedRetest,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (ipaText.isNotBlank()) {
                Text(
                    text = ipaText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Text(
                text = "本次复测针对重点薄弱词「${retestItem.word}」所在原句走完整口音评分，并按普通练习记录保存。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (!hasMicPermission) {
        MicPermissionCard(onRequestPermission = onRequestPermission)
    }

    if (errorMsg != null) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = errorMsg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(14.dp)
            )
        }
    }

    if (isRecording || isAnalyzing) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when {
                    isRecording -> {
                        LiveWaveformBars(
                            amplitude = amplitude,
                            isRecording = true,
                            barHeight = 28.dp
                        )
                        Text(
                            text = "复测录音中 ${"%.1f".format(recordingSec)}s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }

                    isAnalyzing -> {
                        AnalyzingSketchWaveform(
                            waveHeight = 28.dp,
                            isActive = true,
                            fadeOutWhenInactive = false
                        )
                        Text(
                            text = "正在评估发音与音素准确度…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccuracyAudioActionPill(
    label: String,
    isActive: Boolean,
    isLoading: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        shape = RoundedCornerShape(50),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(50))
            .clickable(enabled = !isLoading, role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (isActive) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun buildHighlightedWordSentence(
    sentence: String,
    targetWord: String,
    highlightBg: Color,
    highlightFg: Color
): AnnotatedString {
    if (sentence.isBlank() || targetWord.isBlank()) {
        return AnnotatedString(sentence)
    }
    val pattern = Regex("(?i)(?<!\\p{L})${Regex.escape(targetWord)}(?!\\p{L})")
    val matches = pattern.findAll(sentence).toList()
    if (matches.isEmpty()) {
        return AnnotatedString(sentence)
    }
    return buildAnnotatedString {
        var cursor = 0
        for (match in matches) {
            if (match.range.first > cursor) {
                append(sentence.substring(cursor, match.range.first))
            }
            withStyle(
                SpanStyle(
                    background = highlightBg,
                    color = highlightFg,
                    fontWeight = FontWeight.SemiBold
                )
            ) {
                append(sentence.substring(match.range.first, match.range.last + 1))
            }
            cursor = match.range.last + 1
        }
        if (cursor < sentence.length) {
            append(sentence.substring(cursor))
        }
    }
}
