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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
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
import im.kaiye.vocalab.ui.FLUENCY_DRILL_TEMP_AUDIO_KEY
import im.kaiye.vocalab.ui.FLUENCY_ENTRY_AUDIO_KEY
import im.kaiye.vocalab.ui.USER_ACCENT_AUDIO_KEY
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.components.AnalyzingSketchWaveform
import im.kaiye.vocalab.ui.components.FluencyDrillSession
import im.kaiye.vocalab.ui.components.FluencyDrillStage
import im.kaiye.vocalab.ui.components.FluencyDrillSubStep
import im.kaiye.vocalab.ui.components.LiveWaveformBars
import im.kaiye.vocalab.ui.components.MicPermissionCard
import im.kaiye.vocalab.ui.components.SpeedLadderStep
import im.kaiye.vocalab.ui.components.buildFluencyRetestSummary
import im.kaiye.vocalab.ui.components.colorFor
import im.kaiye.vocalab.ui.components.containerColorFor
import im.kaiye.vocalab.ui.components.scoreBand
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalSemanticScoreColors

private const val WARMUP_DEMO_KEY = "fluency_warmup_demo_10x"
private const val WARMUP_SLOW_DEMO_KEY = "fluency_warmup_demo_08x"
private const val CHUNK_FULL_DEMO_KEY = "fluency_chunk_full_demo"
private const val SPEED_LADDER_08X_KEY = "fluency_ladder_demo_08x"
private const val SPEED_LADDER_10X_KEY = "fluency_ladder_demo_10x"

@Composable
fun FluencyDrillOverlay(
    session: FluencyDrillSession,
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

    val isAccentRecording by viewModel.accentRecordingActive.collectAsStateWithLifecycle()
    val isAccentAnalyzing by viewModel.accentAnalyzing.collectAsStateWithLifecycle()
    val accentScoreFailed by viewModel.accentScoreFailed.collectAsStateWithLifecycle()
    val accentError by viewModel.accentError.collectAsStateWithLifecycle()
    val hasLatestAccentRecording by viewModel.hasLatestAccentRecording.collectAsStateWithLifecycle()
    val latestAccentDurationSec by viewModel.latestAccentDurationSec.collectAsStateWithLifecycle()

    val recentFluencyAvg by viewModel.recentFluencyAverage.collectAsStateWithLifecycle()
    val fluencyDrillCount by viewModel.fluencyDrillCount.collectAsStateWithLifecycle()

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
            .testTag("fluency_drill_overlay")
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Top bar: title + exit + 3-stage progress + single-line history stats
            FluencyDrillHeader(
                stage = session.stage,
                recentFluencyAverage = recentFluencyAvg,
                fluencyDrillCount = fluencyDrillCount,
                onExit = onExit
            )

            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // Main scrollable stage body
            val scrollState = rememberScrollState()
            LaunchedEffect(
                session.stage,
                session.drillSubStep,
                session.isChunkFullSentencePass,
                session.speedLadderStep,
                session.retestReport != null
            ) {
                scrollState.scrollTo(0)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (session.stage) {
                    FluencyDrillStage.WARMUP -> {
                        FluencyWarmupStage(
                            session = session,
                            settings = settings,
                            playingKey = playingKey,
                            ttsLoadingKey = ttsLoadingKey,
                            onPlayMine = { viewModel.playFluencyEntryRecording() },
                            onPlayDemo = {
                                viewModel.playSpeech(
                                    audioKey = WARMUP_DEMO_KEY,
                                    text = session.phrase.englishText,
                                    label = session.phrase.titleZh,
                                    slowOverride = false
                                )
                            },
                            onPlaySlowDemo = {
                                viewModel.playSpeech(
                                    audioKey = WARMUP_SLOW_DEMO_KEY,
                                    text = session.phrase.englishText,
                                    label = "${session.phrase.titleZh}（慢速）",
                                    slowOverride = true
                                )
                            },
                            onStartPractice = { viewModel.advanceFluencyToDrill() }
                        )
                    }

                    FluencyDrillStage.DRILL -> {
                        when (session.drillSubStep) {
                            FluencyDrillSubStep.CHUNK_SHADOWING -> {
                                FluencyChunkDrillStage(
                                    session = session,
                                    playingKey = playingKey,
                                    ttsLoadingKey = ttsLoadingKey,
                                    hasMicPermission = hasMicPermission,
                                    isRecording = isDrillRecording,
                                    amplitude = amplitude,
                                    recordingSec = recordingSec,
                                    hasTempRecording = hasDrillTempRecording,
                                    tempDurationSec = drillTempDurationSec,
                                    errorMsg = drillError,
                                    onRequestPermission = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    onPlayCurrentChunk = {
                                        val chunkText = session.currentChunk
                                        val key = "fluency_chunk_${session.chunkIndex}_${chunkText.hashCode()}"
                                        viewModel.playSpeech(
                                            audioKey = key,
                                            text = chunkText,
                                            label = "意群跟读",
                                            slowOverride = false
                                        )
                                    },
                                    onPlayFullSentence = {
                                        viewModel.playSpeech(
                                            audioKey = CHUNK_FULL_DEMO_KEY,
                                            text = session.phrase.englishText,
                                            label = session.phrase.titleZh,
                                            slowOverride = false
                                        )
                                    },
                                    onToggleRecord = {
                                        runWithMicPermission { viewModel.toggleDrillRecording() }
                                    },
                                    onCancelRecord = { viewModel.cancelDrillRecording() },
                                    onReplayTemp = { viewModel.playDrillTempRecording() },
                                    onAdvanceChunk = { viewModel.advanceFluencyChunk() },
                                    onSkip = { viewModel.skipFluencyChunkDrill() }
                                )
                            }

                            FluencyDrillSubStep.SPEED_LADDER -> {
                                FluencySpeedLadderStage(
                                    session = session,
                                    playingKey = playingKey,
                                    ttsLoadingKey = ttsLoadingKey,
                                    hasMicPermission = hasMicPermission,
                                    isRecording = isDrillRecording,
                                    amplitude = amplitude,
                                    recordingSec = recordingSec,
                                    hasTempRecording = hasDrillTempRecording,
                                    tempDurationSec = drillTempDurationSec,
                                    errorMsg = drillError,
                                    onRequestPermission = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    onPlayStepDemo = {
                                        val step = session.speedLadderStep
                                        val key = if (step == SpeedLadderStep.SLOW_08X) {
                                            SPEED_LADDER_08X_KEY
                                        } else {
                                            SPEED_LADDER_10X_KEY
                                        }
                                        viewModel.playSpeech(
                                            audioKey = key,
                                            text = session.phrase.englishText,
                                            label = "${session.phrase.titleZh}（${step.speedLabel}）",
                                            slowOverride = step.slowMode
                                        )
                                    },
                                    onToggleRecord = {
                                        runWithMicPermission { viewModel.toggleDrillRecording() }
                                    },
                                    onCancelRecord = { viewModel.cancelDrillRecording() },
                                    onReplayTemp = { viewModel.playDrillTempRecording() },
                                    onAdvanceStep = { viewModel.advanceFluencySpeedLadder() },
                                    onSkip = { viewModel.skipFluencySpeedLadder() }
                                )
                            }
                        }
                    }

                    FluencyDrillStage.RETEST -> {
                        FluencyRetestStage(
                            session = session,
                            settings = settings,
                            hasMicPermission = hasMicPermission,
                            isRecording = isAccentRecording,
                            isAnalyzing = isAccentAnalyzing,
                            scoreFailed = accentScoreFailed,
                            errorMsg = accentError,
                            amplitude = amplitude,
                            recordingSec = recordingSec,
                            hasUserRecording = hasLatestAccentRecording,
                            userRecordingSec = latestAccentDurationSec,
                            isReplayingUser = playingKey == USER_ACCENT_AUDIO_KEY,
                            onRequestPermission = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onToggleRecord = {
                                runWithMicPermission { viewModel.toggleAccentRecording() }
                            },
                            onCancelRecord = { viewModel.cancelRecording() },
                            onRetryScoring = { viewModel.retryAccentScoring() },
                            onReplayUser = { viewModel.playUserAccentRecording() },
                            onFinish = onExit
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FluencyDrillHeader(
    stage: FluencyDrillStage,
    recentFluencyAverage: Int?,
    fluencyDrillCount: Int,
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
                    text = "流利度专练",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                val avgText = recentFluencyAverage?.let { "$it 分" } ?: "—"
                Text(
                    text = "近 10 次流利度均分 $avgText · 已专练 $fluencyDrillCount 次",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("fluency_drill_stats_line")
                )
            }
            IconButton(
                onClick = onExit,
                modifier = Modifier.testTag("fluency_drill_exit_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "退出专练",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 3-stage progress indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FluencyDrillStage.entries.forEach { item ->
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

@Composable
private fun FluencyWarmupStage(
    session: FluencyDrillSession,
    settings: UserSettings,
    playingKey: String?,
    ttsLoadingKey: String?,
    onPlayMine: () -> Unit,
    onPlayDemo: () -> Unit,
    onPlaySlowDemo: () -> Unit,
    onStartPractice: () -> Unit
) {
    val semantic = LocalSemanticScoreColors.current
    val entryBand = scoreBand(session.entryFluencyScore)
    val isPlayingMine = playingKey == FLUENCY_ENTRY_AUDIO_KEY
    val isPlayingDemo = playingKey == WARMUP_DEMO_KEY
    val isLoadingDemo = ttsLoadingKey == WARMUP_DEMO_KEY
    val isPlayingSlow = playingKey == WARMUP_SLOW_DEMO_KEY
    val isLoadingSlow = ttsLoadingKey == WARMUP_SLOW_DEMO_KEY
    val ipaText = if (settings.accentEnum == AccentType.UK) session.phrase.ipaUk else session.phrase.ipaUs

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
                Text(
                    text = "热身 · 听清停顿与语流",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Surface(
                    color = semantic.containerColorFor(entryBand.tier),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "语流连贯 · ${entryBand.labelZh}",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.colorFor(entryBand.tier),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = session.phrase.englishText,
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
                text = "先对比听原句节奏，再慢速听清意群衔接，准备好了就开始拆解跟读。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    // A/B comparison section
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
                text = "A/B 对听",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (session.hasEntryRecording) {
                    AudioActionPill(
                        label = if (isPlayingMine) "停止回放" else "听我的",
                        isActive = isPlayingMine,
                        isLoading = false,
                        icon = if (isPlayingMine) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        onClick = onPlayMine,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("fluency_warmup_play_mine_button")
                    )
                }
                AudioActionPill(
                    label = when {
                        isLoadingDemo -> "合成中…"
                        isPlayingDemo -> "停止示范"
                        else -> "听示范"
                    },
                    isActive = isPlayingDemo,
                    isLoading = isLoadingDemo,
                    icon = if (isPlayingDemo) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                    onClick = onPlayDemo,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("fluency_warmup_play_demo_button")
                )
            }

            AudioActionPill(
                label = when {
                    isLoadingSlow -> "合成中…"
                    isPlayingSlow -> "停止慢速示范"
                    else -> "慢速示范 · 0.8x"
                },
                isActive = isPlayingSlow,
                isLoading = isLoadingSlow,
                icon = if (isPlayingSlow) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                onClick = onPlaySlowDemo,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fluency_warmup_play_slow_button")
            )
        }
    }

    Spacer(modifier = Modifier.height(4.dp))

    Button(
        onClick = onStartPractice,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("fluency_warmup_start_button")
    ) {
        Text(
            text = "开始练习",
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun FluencyChunkDrillStage(
    session: FluencyDrillSession,
    playingKey: String?,
    ttsLoadingKey: String?,
    hasMicPermission: Boolean,
    isRecording: Boolean,
    amplitude: Float,
    recordingSec: Float,
    hasTempRecording: Boolean,
    tempDurationSec: Float,
    errorMsg: String?,
    onRequestPermission: () -> Unit,
    onPlayCurrentChunk: () -> Unit,
    onPlayFullSentence: () -> Unit,
    onToggleRecord: () -> Unit,
    onCancelRecord: () -> Unit,
    onReplayTemp: () -> Unit,
    onAdvanceChunk: () -> Unit,
    onSkip: () -> Unit
) {
    val chunks = session.chunks
    val currentChunk = session.currentChunk
    val chunkAudioKey = "fluency_chunk_${session.chunkIndex}_${currentChunk.hashCode()}"
    val isPlayingChunk = playingKey == chunkAudioKey
    val isLoadingChunk = ttsLoadingKey == chunkAudioKey
    val isPlayingFull = playingKey == CHUNK_FULL_DEMO_KEY
    val isLoadingFull = ttsLoadingKey == CHUNK_FULL_DEMO_KEY
    val isReplayingTemp = playingKey == FLUENCY_DRILL_TEMP_AUDIO_KEY

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (session.isChunkFullSentencePass) {
                "拆解 A · 整句连读（不评分）"
            } else {
                "拆解 A · 意群断句（${session.chunkIndex + 1}/${chunks.size}）"
            },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        TextButton(
            onClick = onSkip,
            modifier = Modifier.testTag("fluency_drill_skip_2a_button")
        ) {
            Text("跳过")
        }
    }

    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
    val doneFg = MaterialTheme.colorScheme.onSurfaceVariant
    val upcomingFg = MaterialTheme.colorScheme.outline
    val dividerFg = MaterialTheme.colorScheme.outlineVariant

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
            val annotatedSentence = remember(
                chunks,
                session.chunkIndex,
                session.isChunkFullSentencePass,
                highlightBg,
                highlightFg,
                doneFg,
                upcomingFg,
                dividerFg
            ) {
                buildAnnotatedString {
                    chunks.forEachIndexed { idx, chunk ->
                        if (idx > 0) {
                            withStyle(SpanStyle(color = dividerFg)) {
                                append(" / ")
                            }
                        }
                        when {
                            session.isChunkFullSentencePass -> {
                                withStyle(SpanStyle(color = highlightFg, fontWeight = FontWeight.Medium)) {
                                    append(chunk)
                                }
                            }
                            idx == session.chunkIndex -> {
                                withStyle(
                                    SpanStyle(
                                        background = highlightBg,
                                        color = highlightFg,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                ) {
                                    append(chunk)
                                }
                            }
                            idx < session.chunkIndex -> {
                                withStyle(SpanStyle(color = doneFg)) {
                                    append(chunk)
                                }
                            }
                            else -> {
                                withStyle(SpanStyle(color = upcomingFg)) {
                                    append(chunk)
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = annotatedSentence,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )

            if (!session.isChunkFullSentencePass) {
                Text(
                    text = "当前意群",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
                Text(
                    text = currentChunk,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("fluency_current_chunk_text")
                )
                AudioActionPill(
                    label = when {
                        isLoadingChunk -> "合成中…"
                        isPlayingChunk -> "停止播放"
                        else -> "听这块"
                    },
                    isActive = isPlayingChunk,
                    isLoading = isLoadingChunk,
                    icon = if (isPlayingChunk) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                    onClick = onPlayCurrentChunk,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("fluency_chunk_play_tts_button")
                )
            } else {
                Text(
                    text = "全部意群已完成，现在一口气连读整句，感受自然停顿与衔接（本次录音不评分）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AudioActionPill(
                    label = when {
                        isLoadingFull -> "合成中…"
                        isPlayingFull -> "停止示范"
                        else -> "听整句示范"
                    },
                    isActive = isPlayingFull,
                    isLoading = isLoadingFull,
                    icon = if (isPlayingFull) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                    onClick = onPlayFullSentence,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (!hasMicPermission) {
        MicPermissionCard(onRequestPermission = onRequestPermission)
    }

    UnscoredDrillRecorderCard(
        idleButtonLabel = if (session.isChunkFullSentencePass) "整句连读录音" else "录这一块",
        isRecording = isRecording,
        amplitude = amplitude,
        recordingSec = recordingSec,
        hasTempRecording = hasTempRecording,
        tempDurationSec = tempDurationSec,
        isReplayingTemp = isReplayingTemp,
        errorMsg = errorMsg,
        onToggleRecord = onToggleRecord,
        onCancelRecord = onCancelRecord,
        onReplayTemp = onReplayTemp
    )

    val nextLabel = when {
        session.isChunkFullSentencePass -> "进入速度阶梯"
        session.chunkIndex < chunks.lastIndex -> "下一块"
        else -> "下一块 · 整句连读"
    }
    Button(
        onClick = onAdvanceChunk,
        enabled = !isRecording,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag(
                if (session.isChunkFullSentencePass) {
                    "fluency_chunk_finish_button"
                } else {
                    "fluency_chunk_next_button"
                }
            )
    ) {
        Text(
            text = nextLabel,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun FluencySpeedLadderStage(
    session: FluencyDrillSession,
    playingKey: String?,
    ttsLoadingKey: String?,
    hasMicPermission: Boolean,
    isRecording: Boolean,
    amplitude: Float,
    recordingSec: Float,
    hasTempRecording: Boolean,
    tempDurationSec: Float,
    errorMsg: String?,
    onRequestPermission: () -> Unit,
    onPlayStepDemo: () -> Unit,
    onToggleRecord: () -> Unit,
    onCancelRecord: () -> Unit,
    onReplayTemp: () -> Unit,
    onAdvanceStep: () -> Unit,
    onSkip: () -> Unit
) {
    val step = session.speedLadderStep
    val demoKey = if (step == SpeedLadderStep.SLOW_08X) SPEED_LADDER_08X_KEY else SPEED_LADDER_10X_KEY
    val isPlayingDemo = playingKey == demoKey
    val isLoadingDemo = ttsLoadingKey == demoKey
    val isReplayingTemp = playingKey == FLUENCY_DRILL_TEMP_AUDIO_KEY

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "拆解 B · 速度阶梯",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        TextButton(
            onClick = onSkip,
            modifier = Modifier.testTag("fluency_drill_skip_2b_button")
        ) {
            Text("跳过")
        }
    }

    // Two-rung speed ladder pills
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SpeedLadderStep.entries.forEach { rung ->
            val active = rung == step
            val completed = rung == SpeedLadderStep.SLOW_08X && step == SpeedLadderStep.NORMAL_10X
            Surface(
                color = when {
                    active -> MaterialTheme.colorScheme.primaryContainer
                    completed -> MaterialTheme.colorScheme.surfaceContainerLow
                    else -> MaterialTheme.colorScheme.surfaceContainerLowest
                },
                shape = RoundedCornerShape(12.dp),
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
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                ) {
                    if (completed) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = rung.titleZh,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1
                    )
                }
            }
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
            Text(
                text = if (step == SpeedLadderStep.SLOW_08X) {
                    "先按 0.8x 慢速稳住连读与气口，再录一遍自听。"
                } else {
                    "切回 1.0x 原速，保持刚才的流畅节奏跟读一遍。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = session.phrase.englishText,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            AudioActionPill(
                label = when {
                    isLoadingDemo -> "合成中…"
                    isPlayingDemo -> "停止 ${step.speedLabel} 示范"
                    else -> "播放 ${step.speedLabel} 示范"
                },
                isActive = isPlayingDemo,
                isLoading = isLoadingDemo,
                icon = if (isPlayingDemo) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                onClick = onPlayStepDemo,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fluency_speed_play_demo_button")
            )
        }
    }

    if (!hasMicPermission) {
        MicPermissionCard(onRequestPermission = onRequestPermission)
    }

    UnscoredDrillRecorderCard(
        idleButtonLabel = "按 ${step.speedLabel} 录音跟读",
        isRecording = isRecording,
        amplitude = amplitude,
        recordingSec = recordingSec,
        hasTempRecording = hasTempRecording,
        tempDurationSec = tempDurationSec,
        isReplayingTemp = isReplayingTemp,
        errorMsg = errorMsg,
        onToggleRecord = onToggleRecord,
        onCancelRecord = onCancelRecord,
        onReplayTemp = onReplayTemp
    )

    val advanceLabel = if (step == SpeedLadderStep.SLOW_08X) {
        "下一步：1.0x 原速"
    } else {
        "进入复测"
    }
    val advanceTag = if (step == SpeedLadderStep.SLOW_08X) {
        "fluency_speed_next_rung_button"
    } else {
        "fluency_speed_to_retest_button"
    }

    Button(
        onClick = onAdvanceStep,
        enabled = !isRecording,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag(advanceTag)
    ) {
        Text(
            text = advanceLabel,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun UnscoredDrillRecorderCard(
    idleButtonLabel: String,
    isRecording: Boolean,
    amplitude: Float,
    recordingSec: Float,
    hasTempRecording: Boolean,
    tempDurationSec: Float,
    isReplayingTemp: Boolean,
    errorMsg: String?,
    onToggleRecord: () -> Unit,
    onCancelRecord: () -> Unit,
    onReplayTemp: () -> Unit
) {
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
            if (isRecording) {
                LiveWaveformBars(
                    amplitude = amplitude,
                    isRecording = true,
                    barHeight = 28.dp
                )
                Text(
                    text = "录音中 ${"%.1f".format(recordingSec)}s · 练习录音不评分",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            } else {
                Text(
                    text = "练习录音仅本地自听，不评分、不落库",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }

            if (errorMsg != null) {
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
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
                        .testTag("fluency_drill_record_button")
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (isRecording) "停止录音" else idleButtonLabel,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isRecording) "停止录音" else idleButtonLabel,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            if (hasTempRecording && !isRecording) {
                AudioActionPill(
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
                        .testTag("fluency_drill_replay_button")
                )
            }
        }
    }
}

@Composable
private fun FluencyRetestStage(
    session: FluencyDrillSession,
    settings: UserSettings,
    hasMicPermission: Boolean,
    isRecording: Boolean,
    isAnalyzing: Boolean,
    scoreFailed: Boolean,
    errorMsg: String?,
    amplitude: Float,
    recordingSec: Float,
    hasUserRecording: Boolean,
    userRecordingSec: Float,
    isReplayingUser: Boolean,
    onRequestPermission: () -> Unit,
    onToggleRecord: () -> Unit,
    onCancelRecord: () -> Unit,
    onRetryScoring: () -> Unit,
    onReplayUser: () -> Unit,
    onFinish: () -> Unit
) {
    val retestReport = session.retestReport
    val ipaText = if (settings.accentEnum == AccentType.UK) session.phrase.ipaUk else session.phrase.ipaUs

    if (retestReport != null) {
        val semantic = LocalSemanticScoreColors.current
        val summary = remember(session.entryFluencyScore, retestReport.fluencyScore) {
            buildFluencyRetestSummary(
                entryFluencyScore = session.entryFluencyScore,
                retestFluencyScore = retestReport.fluencyScore
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("fluency_retest_result_card")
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
                    text = "流利度复测完成",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // Band transition pills (Fluency only, no raw score delta)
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
                    modifier = Modifier.testTag("fluency_retest_band_text")
                )

                Text(
                    text = summary.statusMessageZh,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("fluency_retest_status_text")
                )

                if (hasUserRecording) {
                    AudioActionPill(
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

        Button(
            onClick = onFinish,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("fluency_retest_done_button")
        ) {
            Text(
                text = "完成",
                style = MaterialTheme.typography.labelLarge
            )
        }
        return
    }

    // Recording / scoring phase of Stage 3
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
                text = session.phrase.englishText,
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
                text = "本次复测将走完整口音评分，并按普通练习记录保存。",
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
                        text = "正在评估发音与语流连贯…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (scoreFailed && !isAnalyzing && !isRecording) {
                OutlinedButton(
                    onClick = onRetryScoring,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("fluency_retest_retry_button")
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
                if (isRecording) {
                    OutlinedButton(
                        onClick = onCancelRecord,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("取消")
                    }
                }

                Button(
                    onClick = onToggleRecord,
                    enabled = !isAnalyzing,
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
                        .height(48.dp)
                        .testTag("fluency_retest_record_button")
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = when {
                            isAnalyzing -> "评分中"
                            isRecording -> "结束并评分"
                            else -> "开始复测录音"
                        },
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            isAnalyzing -> "评分中…"
                            isRecording -> "结束并评分"
                            scoreFailed -> "重新录制复测"
                            else -> "开始复测录音"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioActionPill(
    label: String,
    isActive: Boolean,
    isLoading: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
