package im.kaiye.vocalab.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import im.kaiye.vocalab.data.model.PronunciationReport
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.data.model.WordFeedback
import im.kaiye.vocalab.data.model.WordRating
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalSemanticScoreColors
import im.kaiye.vocalab.ui.theme.opticalSpecularBorder
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val REPORT_SHEET_INITIAL_HEIGHT_FRACTION = 0.80f
private const val REPORT_SHEET_FLING_VELOCITY_THRESHOLD = 150f
private const val REPORT_SHEET_SNAP_TRAVEL_FRACTION = 0.20f

internal fun resolveReportSheetTargetHeightPx(
    currentHeightPx: Float,
    initialHeightPx: Float,
    fullHeightPx: Float,
    velocityY: Float,
    wasExpanded: Boolean
): Float {
    val travelPx = (fullHeightPx - initialHeightPx).coerceAtLeast(0f)
    val snapThresholdPx = travelPx * REPORT_SHEET_SNAP_TRAVEL_FRACTION
    return when {
        velocityY < -REPORT_SHEET_FLING_VELOCITY_THRESHOLD -> fullHeightPx
        velocityY > REPORT_SHEET_FLING_VELOCITY_THRESHOLD -> initialHeightPx
        wasExpanded -> {
            if (currentHeightPx <= fullHeightPx - snapThresholdPx) initialHeightPx else fullHeightPx
        }
        else -> {
            if (currentHeightPx >= initialHeightPx + snapThresholdPx) fullHeightPx else initialHeightPx
        }
    }
}

enum class ReportPrimaryActionKind {
    NEXT_PHRASE,
    PLAY_DEMO,
    FOCUS_WEAKEST_WORD,
    FLUENCY_DRILL,
    ACCURACY_DRILL
}

data class ReportPrimaryActionSpec(
    val label: String,
    val kind: ReportPrimaryActionKind
)

fun resolveReportPrimaryAction(
    report: PronunciationReport,
    mastery: PhraseMastery
): ReportPrimaryActionSpec {
    if (report.isCfTranscribeMode) {
        val intelligibility = computeIntelligibility(report.targetText, report.transcript)
        return if (intelligibility?.isUnderstood == true) {
            ReportPrimaryActionSpec("下一句", ReportPrimaryActionKind.NEXT_PHRASE)
        } else {
            ReportPrimaryActionSpec("先听示范", ReportPrimaryActionKind.PLAY_DEMO)
        }
    }

    val weakestDimension = weakestScoreDimension(report)

    fun actionForDimension(dim: ScoreDimension): ReportPrimaryActionSpec = when (dim) {
        ScoreDimension.ACCURACY -> ReportPrimaryActionSpec("准确度专练", ReportPrimaryActionKind.ACCURACY_DRILL)
        ScoreDimension.FLUENCY -> ReportPrimaryActionSpec("流利度专练", ReportPrimaryActionKind.FLUENCY_DRILL)
        ScoreDimension.INTONATION, ScoreDimension.RHYTHM ->
            ReportPrimaryActionSpec("影子跟读（听示范）", ReportPrimaryActionKind.PLAY_DEMO)
    }

    return when {
        mastery.status == MasteryStatus.MASTERED ->
            ReportPrimaryActionSpec("下一句", ReportPrimaryActionKind.NEXT_PHRASE)
        mastery.status == MasteryStatus.BLOCKED -> {
            val blockedDim = ScoreDimension.entries
                .firstOrNull { it.labelZh == mastery.blockedLabel }
                ?: weakestDimension
            actionForDimension(blockedDim)
        }
        report.overallScore < FLOOR_LINE ->
            ReportPrimaryActionSpec("先听示范", ReportPrimaryActionKind.PLAY_DEMO)
        else -> actionForDimension(weakestDimension)
    }
}

@Composable
fun ReportFocusPointSection(
    focusSentence: String,
    modifier: Modifier = Modifier,
    footerContent: (@Composable () -> Unit)? = null
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f),
        shape = MaterialTheme.shapes.medium,
        border = opticalSpecularBorder(width = 0.85.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("report_focus_section")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "值得重练的点",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = focusSentence,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("report_focus_text")
            )
            footerContent?.invoke()
        }
    }
}

@Composable
fun ReportAudioComparisonRow(
    isPlayingDemo: Boolean,
    isLoadingDemoTts: Boolean,
    hasUserRecording: Boolean,
    isReplayingUser: Boolean,
    onPlayDemo: () -> Unit,
    onReplayUserRecording: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = if (isPlayingDemo) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            },
            shape = RoundedCornerShape(50),
            border = BorderStroke(
                width = 1.dp,
                color = if (isPlayingDemo) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                }
            ),
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .clip(RoundedCornerShape(50))
                .clickable(
                    enabled = !isLoadingDemoTts,
                    role = Role.Button,
                    onClick = onPlayDemo
                )
                .testTag("report_focus_play_demo_button")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
            ) {
                if (isLoadingDemoTts) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "合成中…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                } else {
                    Icon(
                        imageVector = if (isPlayingDemo) {
                            Icons.Rounded.Stop
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = if (isPlayingDemo) "停止示范" else "听示范",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isPlayingDemo) "停止示范" else "听示范",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isPlayingDemo) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1
                    )
                }
            }
        }

        Surface(
            color = if (isReplayingUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            },
            shape = RoundedCornerShape(50),
            border = BorderStroke(
                width = 1.dp,
                color = if (isReplayingUser) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                }
            ),
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .clip(RoundedCornerShape(50))
                .clickable(
                    enabled = hasUserRecording,
                    role = Role.Button,
                    onClick = onReplayUserRecording
                )
                .testTag("report_focus_play_mine_button")
        ) {
            val mineContentColor = when {
                !hasUserRecording -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                isReplayingUser -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
            ) {
                Icon(
                    imageVector = if (isReplayingUser) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = if (isReplayingUser) "停止回放我的录音" else "听我的",
                    tint = if (hasUserRecording) MaterialTheme.colorScheme.primary else mineContentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isReplayingUser) "停止回放" else "听我的",
                    style = MaterialTheme.typography.labelMedium,
                    color = mineContentColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun ReportDimensionBarsColumn(
    report: PronunciationReport,
    weakestDimension: ScoreDimension,
    onStartAccuracyDrill: () -> Unit,
    onStartFluencyDrill: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DimensionScoreBar(
            label = "音素准确",
            score = report.accuracyScore,
            isWeakest = weakestDimension == ScoreDimension.ACCURACY,
            onClick = onStartAccuracyDrill,
            modifier = Modifier.testTag("accuracy_dimension_row")
        )
        DimensionScoreBar(
            label = "语流连贯",
            score = report.fluencyScore,
            isWeakest = weakestDimension == ScoreDimension.FLUENCY,
            onClick = onStartFluencyDrill,
            modifier = Modifier.testTag("fluency_dimension_row")
        )
        DimensionScoreBar(
            label = "语调自然",
            score = report.intonationScore,
            isWeakest = weakestDimension == ScoreDimension.INTONATION
        )
        DimensionScoreBar(
            label = "重音节奏",
            score = report.rhythmScore,
            isWeakest = weakestDimension == ScoreDimension.RHYTHM
        )
    }
}

@Composable
fun ReportIntelligibilityRow(
    intelligibility: IntelligibilityResult,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticScoreColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("report_intelligibility_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "听懂程度：${intelligibility.matchedWords}/${intelligibility.totalWords} 词被识别",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (intelligibility.isUnderstood) {
            Surface(
                color = semantic.containerColorFor(BandTier.GOOD),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.testTag("report_intelligibility_badge")
            ) {
                Text(
                    text = "被听懂",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = semantic.colorFor(BandTier.GOOD),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun ReportBandAndInterpretation(
    overallBand: ScoreBand,
    stacked: Boolean = false,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticScoreColors.current
    if (stacked) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                color = semantic.containerColorFor(overallBand.tier),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = overallBand.labelZh,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = semantic.colorFor(overallBand.tier),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Text(
                text = overallBand.interpretationZh,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = semantic.containerColorFor(overallBand.tier),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = overallBand.labelZh,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = semantic.colorFor(overallBand.tier),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Text(
                text = overallBand.interpretationZh,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun ReportMasteryStatusText(
    mastery: PhraseMastery,
    weakestDimension: ScoreDimension,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticScoreColors.current
    when (mastery.status) {
        MasteryStatus.MASTERED -> {
            val statusText = if (mastery.viaStreak) {
                "✓ 已达标，这句可以过关了，连续两次达标，稳了"
            } else {
                "✓ 已达标，这句可以过关了"
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelLarge,
                color = semantic.colorFor(BandTier.GOOD),
                modifier = modifier
            )
        }
        MasteryStatus.ONE_MORE -> {
            Text(
                text = "还差一次 ≥80 就能过关",
                style = MaterialTheme.typography.labelLarge,
                color = semantic.colorFor(BandTier.FAIR),
                modifier = modifier
            )
        }
        MasteryStatus.BLOCKED -> {
            val blocked = mastery.blockedLabel ?: weakestDimension.labelZh
            Text(
                text = "总分够了，但『$blocked』还没过 60 的线",
                style = MaterialTheme.typography.labelLarge,
                color = semantic.colorFor(BandTier.NEEDS_WORK),
                modifier = modifier
            )
        }
        MasteryStatus.NONE -> {
            Text(
                text = "达标标准：总分 ≥80，且四项都 ≥60",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = modifier
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportWordFeedbackSection(
    wordFeedbacks: List<WordFeedback>,
    selectedWord: WordFeedback?,
    onSelectWord: (WordFeedback) -> Unit,
    onPlayWord: (String) -> Unit,
    headerText: String = "逐词音标诊断 · 点击查音",
    modifier: Modifier = Modifier
) {
    if (wordFeedbacks.isEmpty()) return
    val semantic = LocalSemanticScoreColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = headerText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            wordFeedbacks.forEach { wf ->
                val (bg, fg) = when (wf.rating) {
                    WordRating.GOOD -> semantic.goodContainer to semantic.good
                    WordRating.FAIR -> semantic.fairContainer to semantic.fair
                    WordRating.NEEDS_WORK -> semantic.needsWorkContainer to semantic.needsWork
                }
                Surface(
                    color = bg,
                    shape = RoundedCornerShape(8.dp),
                    border = if (selectedWord == wf) BorderStroke(1.dp, fg) else null,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelectWord(wf) }
                ) {
                    Text(
                        text = wf.word,
                        style = MaterialTheme.typography.labelLarge,
                        color = fg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = selectedWord != null) {
            selectedWord?.let { wf ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = wf.word,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                if (wf.expectedIpa.isNotBlank()) {
                                    Text(
                                        text = wf.expectedIpa,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Text(
                                text = wf.tip.ifBlank { "发音清晰自然。" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onPlayWord(wf.word) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "朗读单词 ${wf.word}",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReportSummaryFeedbackSection(
    summaryFeedback: String,
    showHeader: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (summaryFeedback.isBlank()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (showHeader) {
            Text(
                text = "点评全文",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
        Text(
            text = summaryFeedback,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun ReportTranscriptSection(
    targetText: String,
    transcript: String,
    showTargetText: Boolean = false,
    trailingAction: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val hasTarget = showTargetText && targetText.isNotBlank()
    val hasTranscript = transcript.isNotBlank()
    if (!hasTarget && !hasTranscript && trailingAction == null) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (hasTarget) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "原句",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
                Text(
                    text = targetText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        if (hasTranscript || trailingAction != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "你的发音",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    if (hasTranscript) {
                        Text(
                            text = "“$transcript”",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (trailingAction != null) {
                    Spacer(modifier = Modifier.width(10.dp))
                    trailingAction()
                }
            }
        }
    }
}

@Composable
fun ReportActionButtons(
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    primaryButtonTestTag: String,
    onChatAboutTopic: (() -> Unit)? = null,
    secondaryButtonTestTag: String = "report_chat_topic_button",
    primaryButtonHeight: Dp? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Button(
            onClick = onPrimaryClick,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (primaryButtonHeight != null) Modifier.height(primaryButtonHeight) else Modifier)
                .testTag(primaryButtonTestTag)
        ) {
            Text(text = primaryLabel)
        }

        if (onChatAboutTopic != null) {
            TextButton(
                onClick = onChatAboutTopic,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.testTag(secondaryButtonTestTag)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Forum,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "用这个主题聊聊",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
fun CfTranscribeReportSummarySection(
    report: PronunciationReport,
    intelligibility: IntelligibilityResult?,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticScoreColors.current
    val percent = intelligibility?.percent ?: report.overallScore.coerceIn(0, 100)
    val isUnderstood = intelligibility?.isUnderstood ?: (percent >= 90)
    val tier = if (isUnderstood) BandTier.GOOD else BandTier.NEEDS_WORK

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("cf_transcribe_summary_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("cf_transcribe_mode_badge")
                ) {
                    Text(
                        text = "临时模式 · CF 识别",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Surface(
                    color = semantic.containerColorFor(tier),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("cf_understood_badge")
                ) {
                    Text(
                        text = if (isUnderstood) "被听懂" else "未听懂",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = semantic.colorFor(tier),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${percent}%",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = semantic.colorFor(tier),
                    modifier = Modifier.testTag("cf_intelligibility_percent")
                )
                Column(
                    modifier = Modifier.padding(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "可懂度",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (intelligibility != null) {
                        Text(
                            text = "${intelligibility.matchedWords}/${intelligibility.totalWords} 词被识别（${if (isUnderstood) "≥90%" else "需 ≥90%"}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Text(
                text = "四维发音评分暂不提供（临时模式仅基于语音转写计算可懂度，不计入正式评分统计与四态判定）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ReportUsageFooter(
    report: PronunciationReport,
    settings: UserSettings,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
        if (report.isCfTranscribeMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = report.usage.modelName.ifBlank { "cf-whisper" },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.outline
                )
                Text(
                    text = "临时模式 · 不计费用",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "临时模式 · CF 识别：仅对比转写可懂度，不提供四维发音分，不计入 Gemini 正式统计。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${report.usage.modelName} · ${formatCompactTokens(report.usage.totalTokens)} tok",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.outline
                )
                Text(
                    text = settings.formatCost(report.usage.costUsd),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "本分数为 AI 单句跟读评分，只看发音四项，与雅思等考试成绩无关。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun PronunciationReportBottomSheet(
    report: PronunciationReport,
    settings: UserSettings,
    mastery: PhraseMastery,
    hasUserRecording: Boolean,
    isPlayingDemo: Boolean,
    isLoadingDemoTts: Boolean,
    isReplayingUser: Boolean,
    onReplayUserRecording: () -> Unit,
    selectedWord: WordFeedback?,
    onSelectWord: (WordFeedback) -> Unit,
    onPlayWord: (String) -> Unit,
    onNextPhrase: () -> Unit,
    onPlayDemo: () -> Unit,
    onStartAccuracyDrill: () -> Unit,
    onStartFluencyDrill: () -> Unit,
    onFocusWeakestWord: () -> Unit,
    onChatAboutTopic: (() -> Unit)? = null,
    animateScoreReveal: Boolean,
    scoreRevealDelayMillis: Long,
    onScoreRevealComplete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val motionScheme = MaterialTheme.motionScheme
    val coroutineScope = rememberCoroutineScope()

    val overallBand = scoreBand(report.overallScore)
    val weakestDimension = weakestScoreDimension(report)
    val focusSentence = remember(report) { buildReportFocusSentence(report) }
    val intelligibility = remember(report.targetText, report.transcript) {
        computeIntelligibility(report.targetText, report.transcript)
    }
    val primaryAction = remember(report, mastery) {
        resolveReportPrimaryAction(report, mastery)
    }
    val primaryActionClick: () -> Unit = when (primaryAction.kind) {
        ReportPrimaryActionKind.NEXT_PHRASE -> onNextPhrase
        ReportPrimaryActionKind.PLAY_DEMO -> onPlayDemo
        ReportPrimaryActionKind.FOCUS_WEAKEST_WORD -> onFocusWeakestWord
        ReportPrimaryActionKind.FLUENCY_DRILL -> onStartFluencyDrill
        ReportPrimaryActionKind.ACCURACY_DRILL -> onStartAccuracyDrill
    }

    val reducedMotion = isSystemReducedMotionEnabled(context)
    var skipRevealSignal by remember(report) { mutableIntStateOf(0) }
    val skipScoreReveal: () -> Unit = {
        skipRevealSignal += 1
        onScoreRevealComplete()
    }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var sheetSettled by remember(report) { mutableStateOf(false) }
    LaunchedEffect(sheetState.currentValue) {
        if (sheetState.currentValue == SheetValue.Expanded) {
            sheetSettled = true
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pronunciation_report_sheet")
        ) {
            val fullContentHeight = if (constraints.hasBoundedHeight) {
                maxHeight.coerceAtLeast(320.dp)
            } else {
                (screenHeightDp - 36.dp).coerceAtLeast(320.dp)
            }
            val initialContentHeight = (fullContentHeight * REPORT_SHEET_INITIAL_HEIGHT_FRACTION)
                .coerceAtLeast(260.dp)
                .coerceAtMost(fullContentHeight)

            val fullHeightPx = with(density) { fullContentHeight.toPx() }
            val initialHeightPx = with(density) { initialContentHeight.toPx() }
            var settledExpanded by remember(report) { mutableStateOf(false) }
            var currentHeightPx by remember(report) { mutableFloatStateOf(initialHeightPx) }
            var handleDownDragAccumPx by remember(report) { mutableFloatStateOf(0f) }
            var snapJob by remember { mutableStateOf<Job?>(null) }

            LaunchedEffect(initialHeightPx, fullHeightPx) {
                val target = if (settledExpanded) fullHeightPx else initialHeightPx
                if (snapJob?.isActive != true) {
                    currentHeightPx = target.coerceIn(initialHeightPx, fullHeightPx)
                }
            }

            fun animateHeightTo(targetPx: Float) {
                snapJob?.cancel()
                settledExpanded = targetPx >= fullHeightPx - 1f
                val startPx = currentHeightPx
                if (abs(targetPx - startPx) < 0.5f) {
                    currentHeightPx = targetPx
                    return
                }
                snapJob = coroutineScope.launch {
                    Animatable(startPx).animateTo(
                        targetValue = targetPx,
                        animationSpec = motionScheme.defaultSpatialSpec()
                    ) {
                        currentHeightPx = value
                    }
                }
            }

            fun settleHeight(velocityY: Float): Boolean {
                if (currentHeightPx <= initialHeightPx + 1f) {
                    settledExpanded = false
                    return false
                }
                if (currentHeightPx >= fullHeightPx - 1f) {
                    settledExpanded = true
                    return false
                }
                val target = resolveReportSheetTargetHeightPx(
                    currentHeightPx = currentHeightPx,
                    initialHeightPx = initialHeightPx,
                    fullHeightPx = fullHeightPx,
                    velocityY = velocityY,
                    wasExpanded = settledExpanded
                )
                animateHeightTo(target)
                return true
            }

            LaunchedEffect(selectedWord) {
                if (selectedWord != null && !settledExpanded) {
                    animateHeightTo(fullHeightPx)
                }
            }

            val handleDraggableState = rememberDraggableState { deltaY ->
                snapJob?.cancel()
                if (deltaY < 0f) {
                    handleDownDragAccumPx = 0f
                    val desired = (currentHeightPx - deltaY).coerceAtMost(fullHeightPx)
                    currentHeightPx = desired
                    if (desired >= fullHeightPx - 1f) {
                        settledExpanded = true
                    }
                } else if (deltaY > 0f) {
                    if (currentHeightPx > initialHeightPx + 1f) {
                        val desired = (currentHeightPx - deltaY).coerceAtLeast(initialHeightPx)
                        currentHeightPx = desired
                        if (desired <= initialHeightPx + 1f) {
                            settledExpanded = false
                        }
                    } else {
                        handleDownDragAccumPx += deltaY
                    }
                }
            }

            val resizeNestedScrollConnection = remember(initialHeightPx, fullHeightPx) {
                object : NestedScrollConnection {
                    private var settledInPreFling = false

                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (available.y < 0f && currentHeightPx < fullHeightPx) {
                            snapJob?.cancel()
                            val desired = (currentHeightPx - available.y).coerceAtMost(fullHeightPx)
                            val consumed = desired - currentHeightPx
                            currentHeightPx = desired
                            if (desired >= fullHeightPx - 1f) {
                                settledExpanded = true
                            }
                            return Offset(0f, -consumed)
                        }
                        return Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        if (available.y > 0f && currentHeightPx > initialHeightPx) {
                            snapJob?.cancel()
                            val desired = (currentHeightPx - available.y).coerceAtLeast(initialHeightPx)
                            val shrunk = currentHeightPx - desired
                            currentHeightPx = desired
                            if (desired <= initialHeightPx + 1f) {
                                settledExpanded = false
                            }
                            return Offset(0f, shrunk)
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        settledInPreFling = settleHeight(available.y)
                        return if (settledInPreFling) available else Velocity.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (!settledInPreFling) {
                            settleHeight(available.y)
                        }
                        settledInPreFling = false
                        return Velocity.Zero
                    }
                }
            }

            val currentHeightDp = with(density) {
                currentHeightPx.coerceIn(initialHeightPx, fullHeightPx).toDp()
            }
            val scrollState = rememberScrollState()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(currentHeightDp)
                    .nestedScroll(resizeNestedScrollConnection)
            ) {
                // Interactive top drag handle: drag up to expand to full height, drag down to collapse/dismiss, or tap toggle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = handleDraggableState,
                            onDragStopped = { velocityY ->
                                val dismissDragPx = with(density) { 72.dp.toPx() }
                                val shouldDismiss = !settledExpanded &&
                                    currentHeightPx <= initialHeightPx + 1f &&
                                    (handleDownDragAccumPx >= dismissDragPx || velocityY > 900f)
                                handleDownDragAccumPx = 0f
                                if (shouldDismiss) {
                                    coroutineScope.launch {
                                        runCatching { sheetState.hide() }
                                        onDismiss()
                                    }
                                } else {
                                    settleHeight(velocityY)
                                }
                            }
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .testTag("pronunciation_report_drag_handle")
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f))
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .clip(RoundedCornerShape(50))
                            .clickable(role = Role.Button) {
                                animateHeightTo(if (settledExpanded) initialHeightPx else fullHeightPx)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("pronunciation_report_expand_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (settledExpanded) "收起" else "展开",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = if (settledExpanded) {
                                Icons.Rounded.KeyboardArrowDown
                            } else {
                                Icons.Rounded.KeyboardArrowUp
                            },
                            contentDescription = if (settledExpanded) "收起评分面板" else "展开评分面板",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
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
                            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp)
                            .testTag("pronunciation_report_scroll_content"),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (report.isCfTranscribeMode) {
                            CfTranscribeReportSummarySection(
                                report = report,
                                intelligibility = intelligibility
                            )

                            ReportWordFeedbackSection(
                                wordFeedbacks = report.wordFeedbacks,
                                selectedWord = selectedWord,
                                onSelectWord = onSelectWord,
                                onPlayWord = onPlayWord,
                                headerText = "逐词差异 · 未识别词标红（点击听发音）",
                                modifier = Modifier.testTag("cf_word_diff_section")
                            )

                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )

                            ReportTranscriptSection(
                                targetText = report.targetText,
                                transcript = report.transcript,
                                showTargetText = true
                            )

                            ReportAudioComparisonRow(
                                isPlayingDemo = isPlayingDemo,
                                isLoadingDemoTts = isLoadingDemoTts,
                                hasUserRecording = hasUserRecording,
                                isReplayingUser = isReplayingUser,
                                onPlayDemo = onPlayDemo,
                                onReplayUserRecording = onReplayUserRecording
                            )

                            ReportUsageFooter(
                                report = report,
                                settings = settings
                            )
                        } else {
                            // First fold: Score Ring + Band/Interpretation + Mastery Status
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Box(
                                    modifier = if (animateScoreReveal && !reducedMotion) {
                                        Modifier
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClickLabel = "跳过分数揭晓动画",
                                                onClick = skipScoreReveal
                                            )
                                            .testTag("score_reveal_skip_overlay")
                                    } else {
                                        Modifier
                                    }
                                ) {
                                    AnimatedScoreRing(
                                        score = report.overallScore,
                                        animateFromZero = animateScoreReveal,
                                        revealReady = sheetSettled,
                                        startDelayMillis = if (animateScoreReveal) scoreRevealDelayMillis else 0L,
                                        useHandwrittenDigits = true,
                                        skipRevealSignal = skipRevealSignal,
                                        onRevealAnimationComplete = onScoreRevealComplete
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ReportBandAndInterpretation(
                                        overallBand = overallBand,
                                        stacked = true
                                    )
                                    ReportMasteryStatusText(
                                        mastery = mastery,
                                        weakestDimension = weakestDimension
                                    )
                                }
                            }

                            // First fold: Focus point
                            ReportFocusPointSection(focusSentence = focusSentence)

                            // First fold: Four dimensions + T32 Intelligibility row
                            ReportDimensionBarsColumn(
                                report = report,
                                weakestDimension = weakestDimension,
                                onStartAccuracyDrill = onStartAccuracyDrill,
                                onStartFluencyDrill = onStartFluencyDrill,
                                modifier = Modifier.fillMaxWidth()
                            )

                            intelligibility?.let { intel ->
                                ReportIntelligibilityRow(intelligibility = intel)
                            }

                            // First fold: Weak words / word-level IPA diagnosis
                            ReportWordFeedbackSection(
                                wordFeedbacks = report.wordFeedbacks,
                                selectedWord = selectedWord,
                                onSelectWord = onSelectWord,
                                onPlayWord = onPlayWord
                            )

                            // Below the fold: Full summary feedback + Original/Transcript + A/B audio comparison
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )

                            ReportSummaryFeedbackSection(
                                summaryFeedback = report.summaryFeedback,
                                showHeader = true
                            )

                            ReportTranscriptSection(
                                targetText = report.targetText,
                                transcript = report.transcript,
                                showTargetText = true
                            )

                            ReportAudioComparisonRow(
                                isPlayingDemo = isPlayingDemo,
                                isLoadingDemoTts = isLoadingDemoTts,
                                hasUserRecording = hasUserRecording,
                                isReplayingUser = isReplayingUser,
                                onPlayDemo = onPlayDemo,
                                onReplayUserRecording = onReplayUserRecording
                            )

                            ReportUsageFooter(
                                report = report,
                                settings = settings
                            )
                        }
                    }
                }

                // Sticky bottom CTA bar (always visible regardless of scroll depth)
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    ReportActionButtons(
                        primaryLabel = primaryAction.label,
                        onPrimaryClick = primaryActionClick,
                        primaryButtonTestTag = "report_sheet_primary_action_button",
                        onChatAboutTopic = onChatAboutTopic,
                        secondaryButtonTestTag = "report_sheet_chat_topic_button",
                        primaryButtonHeight = 48.dp,
                        modifier = Modifier.padding(
                            start = 20.dp,
                            end = 20.dp,
                            top = 12.dp,
                            bottom = if (onChatAboutTopic != null) 8.dp else 12.dp
                        )
                    )
                }
            }
        }
    }
}
