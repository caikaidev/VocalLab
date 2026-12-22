package im.kaiye.vocalab.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.core.DailyPassageStoreSnapshot
import im.kaiye.vocalab.data.audio.DailyPassageLoopMode
import im.kaiye.vocalab.data.audio.DailyPassagePlaybackStatus
import im.kaiye.vocalab.data.audio.DailyPassageSpeed
import im.kaiye.vocalab.data.audio.DailyPassageUiState
import im.kaiye.vocalab.data.audio.IntensiveListeningStep
import im.kaiye.vocalab.data.model.DailyPassage
import im.kaiye.vocalab.data.model.DailyPassageCategory
import im.kaiye.vocalab.ui.DAILY_PASSAGE_RETELL_AUDIO_KEY
import im.kaiye.vocalab.ui.DAILY_PASSAGE_SHADOW_AUDIO_KEY
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.components.KaraokePassageView
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.OpticalFolioCard
import im.kaiye.vocalab.ui.theme.OpticalSlidingSegmentedControl
import im.kaiye.vocalab.ui.theme.opticalSpecularBorder
import im.kaiye.vocalab.ui.theme.tactilePressScale
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun DailyPassageSection(
    viewModel: VocaLabViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.dailyPassageState.collectAsStateWithLifecycle()
    val passages by viewModel.dailyPassages.collectAsStateWithLifecycle()
    val progress by viewModel.dailyPassageProgress.collectAsStateWithLifecycle()
    val playingKey by viewModel.playingAudioKey.collectAsStateWithLifecycle()
    val amplitude by viewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val recordingSec by viewModel.recordingSeconds.collectAsStateWithLifecycle()

    val shadowRecordingActive by viewModel.dailyShadowRecordingActive.collectAsStateWithLifecycle()
    val hasShadowRecording by viewModel.dailyHasShadowRecording.collectAsStateWithLifecycle()
    val shadowDurationSec by viewModel.dailyShadowDurationSec.collectAsStateWithLifecycle()

    val retellRecordingActive by viewModel.dailyRetellRecordingActive.collectAsStateWithLifecycle()
    val hasRetellRecording by viewModel.dailyHasRetellRecording.collectAsStateWithLifecycle()
    val retellDurationSec by viewModel.dailyRetellDurationSec.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var pendingRecordAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingRecordAction?.invoke()
        }
        pendingRecordAction = null
    }

    fun launchWithMicPermission(action: () -> Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            action()
        } else {
            pendingRecordAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DailyPassageContent(
        state = state,
        passages = passages,
        progress = progress,
        playingAudioKey = playingKey,
        recordingAmplitude = amplitude,
        recordingSeconds = recordingSec,
        shadowRecordingActive = shadowRecordingActive,
        hasShadowRecording = hasShadowRecording,
        shadowDurationSec = shadowDurationSec,
        retellRecordingActive = retellRecordingActive,
        hasRetellRecording = hasRetellRecording,
        retellDurationSec = retellDurationSec,
        onSelectPassage = viewModel::selectDailyPassage,
        onSelectStep = viewModel::setDailyPassageStep,
        onAdvanceStep = viewModel::advanceDailyPassageStep,
        onTogglePlayPause = viewModel::toggleDailyPassagePlayPause,
        onSelectSpeed = viewModel::setDailyPassageSpeed,
        onToggleSentenceLoop = viewModel::toggleDailyPassageSentenceLoop,
        onTogglePassageLoop = viewModel::toggleDailyPassagePassageLoop,
        onSeekSentence = { idx -> viewModel.seekDailyPassageSentence(idx, autoPlay = true) },
        onPreviousSentence = viewModel::previousDailyPassageSentence,
        onNextSentence = viewModel::nextDailyPassageSentence,
        onRestartPassage = viewModel::restartDailyPassage,
        onToggleChinese = viewModel::toggleDailyPassageChineseTranslation,
        onToggleBlindPeek = viewModel::toggleDailyPassageBlindPeek,
        onToggleRetellPeek = viewModel::toggleDailyPassageRetellPeek,
        onSetShadowSentenceOnly = viewModel::setDailyPassageShadowSentenceOnly,
        onSelectComprehension = viewModel::setDailyPassageComprehension,
        onPlayKeyPhrase = viewModel::playDailyPassageKeyPhrase,
        onToggleShadowRecord = {
            if (shadowRecordingActive) {
                viewModel.toggleDailyPassageShadowRecording()
            } else {
                launchWithMicPermission { viewModel.toggleDailyPassageShadowRecording() }
            }
        },
        onPlayShadowRecording = viewModel::playDailyPassageShadowRecording,
        onToggleRetellRecord = {
            if (retellRecordingActive) {
                viewModel.toggleDailyPassageRetellRecording()
            } else {
                launchWithMicPermission { viewModel.toggleDailyPassageRetellRecording() }
            }
        },
        onPlayRetellRecording = viewModel::playDailyPassageRetellRecording,
        onCompleteCheckIn = viewModel::completeDailyPassageCheckIn,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DailyPassageContent(
    state: DailyPassageUiState,
    passages: List<DailyPassage>,
    progress: DailyPassageStoreSnapshot,
    playingAudioKey: String?,
    recordingAmplitude: Float,
    recordingSeconds: Float,
    shadowRecordingActive: Boolean,
    hasShadowRecording: Boolean,
    shadowDurationSec: Float,
    retellRecordingActive: Boolean,
    hasRetellRecording: Boolean,
    retellDurationSec: Float,
    onSelectPassage: (String) -> Unit,
    onSelectStep: (IntensiveListeningStep) -> Unit,
    onAdvanceStep: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSelectSpeed: (DailyPassageSpeed) -> Unit,
    onToggleSentenceLoop: () -> Unit,
    onTogglePassageLoop: () -> Unit,
    onSeekSentence: (Int) -> Unit,
    onPreviousSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onRestartPassage: () -> Unit,
    onToggleChinese: () -> Unit,
    onToggleBlindPeek: () -> Unit,
    onToggleRetellPeek: () -> Unit,
    onSetShadowSentenceOnly: (Boolean) -> Unit,
    onSelectComprehension: (Int) -> Unit,
    onPlayKeyPhrase: (String) -> Unit,
    onToggleShadowRecord: () -> Unit,
    onPlayShadowRecording: () -> Unit,
    onToggleRetellRecord: () -> Unit,
    onPlayRetellRecording: () -> Unit,
    onCompleteCheckIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showLibrarySheet by remember { mutableStateOf(false) }
    val passage = state.passage

    if (showLibrarySheet) {
        PassageLibraryBottomSheet(
            passages = passages,
            selectedPassageId = passage?.id,
            recommendedPassageId = state.recommendedPassageId,
            progress = progress,
            onSelect = { id ->
                onSelectPassage(id)
                showLibrarySheet = false
            },
            onDismiss = { showLibrarySheet = false }
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("daily_passage_root"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (passage == null) {
            OpticalFolioCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "暂无内置精听段落",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp)
                )
            }
            return@Column
        }

        val isRecommended = passage.id == state.recommendedPassageId
        val isCheckedInToday = passage.id in progress.checkedInPassageIdsToday

        // 1. Daily Recommended / Selected Passage Hero Header
        OpticalFolioCard(
            shape = MaterialTheme.shapes.large,
            elevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_passage_hero_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (isRecommended) "今日推荐" else "自选精听",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "${passage.category.labelZh} · ${passage.level} · ${passage.wordCount} 词",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    TextButton(
                        onClick = { showLibrarySheet = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.testTag("daily_passage_library_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.LibraryBooks,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("换一篇 (${passages.size})", style = MaterialTheme.typography.labelMedium)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = passage.titleZh,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("daily_passage_title_zh")
                    )
                    Text(
                        text = passage.titleEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "本段已精听 ${state.completedPasses} 遍 · 连续打卡 ${progress.streakDays} 天",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("daily_passage_stats_line")
                    )
                    if (isCheckedInToday) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "今日已打卡",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("daily_passage_checked_in_badge")
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. 4-Step Guided Stepper (盲听 -> 对照 -> 跟读 -> 复述验收)
        IntensiveStepGuideBar(
            currentStep = state.step,
            onSelectStep = onSelectStep
        )

        // 3. Unified Daily Passage Player Card (speed 0.6/0.8/1.0/1.2 + sentence/passage loop + progress)
        DailyPassagePlayerCard(
            state = state,
            onTogglePlayPause = onTogglePlayPause,
            onSelectSpeed = onSelectSpeed,
            onToggleSentenceLoop = onToggleSentenceLoop,
            onTogglePassageLoop = onTogglePassageLoop,
            onPreviousSentence = onPreviousSentence,
            onNextSentence = onNextSentence,
            onRestartPassage = onRestartPassage
        )

        // 4. Step-Specific Guided Stage Content
        when (state.step) {
            IntensiveListeningStep.BLIND_LISTEN -> {
                BlindListenStageCard(
                    state = state,
                    passage = passage,
                    onTogglePeek = onToggleBlindPeek,
                    onSeekSentence = onSeekSentence,
                    onAdvanceStep = onAdvanceStep
                )
            }

            IntensiveListeningStep.TEXT_COMPARE -> {
                TextCompareStageCard(
                    state = state,
                    passage = passage,
                    onToggleChinese = onToggleChinese,
                    onSeekSentence = onSeekSentence,
                    onPlayKeyPhrase = onPlayKeyPhrase,
                    onAdvanceStep = onAdvanceStep
                )
            }

            IntensiveListeningStep.SHADOW_READ -> {
                ShadowReadStageCard(
                    state = state,
                    passage = passage,
                    recordingAmplitude = recordingAmplitude,
                    recordingSeconds = recordingSeconds,
                    isRecording = shadowRecordingActive,
                    hasRecording = hasShadowRecording,
                    recordedDurationSec = shadowDurationSec,
                    isPlayingOwnAudio = playingAudioKey == DAILY_PASSAGE_SHADOW_AUDIO_KEY,
                    onSetSentenceOnly = onSetShadowSentenceOnly,
                    onSeekSentence = onSeekSentence,
                    onToggleRecord = onToggleShadowRecord,
                    onPlayOwnAudio = onPlayShadowRecording,
                    onAdvanceStep = onAdvanceStep
                )
            }

            IntensiveListeningStep.RETELL_CHECKIN -> {
                RetellCheckInStageCard(
                    state = state,
                    passage = passage,
                    isCheckedInToday = isCheckedInToday,
                    recordingAmplitude = recordingAmplitude,
                    recordingSeconds = recordingSeconds,
                    hasShadowRecording = hasShadowRecording,
                    isRetellRecording = retellRecordingActive,
                    hasRetellRecording = hasRetellRecording,
                    retellDurationSec = retellDurationSec,
                    isPlayingRetellAudio = playingAudioKey == DAILY_PASSAGE_RETELL_AUDIO_KEY,
                    onToggleRetellPeek = onToggleRetellPeek,
                    onSeekSentence = onSeekSentence,
                    onPlayKeyPhrase = onPlayKeyPhrase,
                    onToggleRetellRecord = onToggleRetellRecord,
                    onPlayRetellAudio = onPlayRetellRecording,
                    onSelectComprehension = onSelectComprehension,
                    onCompleteCheckIn = onCompleteCheckIn
                )
            }
        }

        // Status / Error banners
        if (!state.errorMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("daily_passage_error_banner")
            ) {
                Text(
                    text = state.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        if (!state.statusMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                border = opticalSpecularBorder(width = 0.75.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("daily_passage_status_banner")
            ) {
                Text(
                    text = state.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun IntensiveStepGuideBar(
    currentStep: IntensiveListeningStep,
    onSelectStep: (IntensiveListeningStep) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_passage_step_bar"),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IntensiveListeningStep.entries.forEach { step ->
                val isSelected = step == currentStep
                val isPassed = step.ordinal < currentStep.ordinal
                val bg by animateColorAsState(
                    targetValue = when {
                        isSelected -> MaterialTheme.colorScheme.primary
                        isPassed -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    animationSpec = tween(180),
                    label = "step_bg_${step.name}"
                )
                val fg by animateColorAsState(
                    targetValue = when {
                        isSelected -> MaterialTheme.colorScheme.onPrimary
                        isPassed -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(180),
                    label = "step_fg_${step.name}"
                )
                Surface(
                    color = bg,
                    shape = RoundedCornerShape(12.dp),
                    border = if (isSelected) null else opticalSpecularBorder(width = 0.65.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectStep(step) }
                        .testTag("daily_step_${step.name.lowercase()}")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${step.stepNumber}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = fg
                        )
                        Text(
                            text = step.labelZh,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Text(
            text = "步骤 ${currentStep.stepNumber}/4 · ${currentStep.subtitleZh}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun DailyPassagePlayerCard(
    state: DailyPassageUiState,
    onTogglePlayPause: () -> Unit,
    onSelectSpeed: (DailyPassageSpeed) -> Unit,
    onToggleSentenceLoop: () -> Unit,
    onTogglePassageLoop: () -> Unit,
    onPreviousSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onRestartPassage: () -> Unit
) {
    val playInteraction = remember { MutableInteractionSource() }
    val sentenceNumber = if (state.totalSentences > 0) state.currentSentenceIndex + 1 else 0

    OpticalFolioCard(
        shape = MaterialTheme.shapes.large,
        elevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("daily_passage_player_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top telemetry: sentence index + loop status + passes count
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
                        text = "第 $sentenceNumber/${state.totalSentences} 句",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("daily_player_sentence_counter")
                    )
                    if (state.status == DailyPassagePlaybackStatus.LOADING) {
                        CircularProgressIndicator(
                            strokeWidth = 1.8.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                Text(
                    text = "语速 ${state.speed.label} · 已听 ${state.completedPasses} 遍",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("daily_player_pass_counter")
                )
            }

            // Smooth progress bar
            LinearProgressIndicator(
                progress = { state.passageProgress },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .testTag("daily_player_progress")
            )

            // Speed segmented selector: 0.6x / 0.8x / 1.0x / 1.2x
            OpticalSlidingSegmentedControl(
                items = DailyPassageSpeed.entries,
                selectedItem = state.speed,
                onSelect = onSelectSpeed,
                labelProvider = { it.label },
                itemTagProvider = { "daily_speed_${it.label.replace('.', '_')}" },
                itemWidth = null,
                height = 36.dp,
                containerTag = "daily_speed_selector",
                modifier = Modifier.fillMaxWidth()
            )

            // Primary transport controls + Loop mode toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onRestartPassage,
                    modifier = Modifier
                        .size(38.dp)
                        .testTag("daily_player_restart")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = "从头播放",
                        modifier = Modifier.size(19.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = onPreviousSentence,
                        enabled = state.hasPreviousSentence,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("daily_player_prev")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "上一句",
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    FilledIconButton(
                        onClick = onTogglePlayPause,
                        interactionSource = playInteraction,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .size(52.dp)
                            .tactilePressScale(playInteraction, pressedScale = 0.93f)
                            .testTag("daily_player_play_pause")
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "暂停" else "播放",
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onNextSentence,
                        enabled = state.hasNextSentence,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("daily_player_next")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "下一句",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Compact loop mode indicator button (cycles or toggles)
                Spacer(modifier = Modifier.width(38.dp))
            }

            // Explicit Loop Mode Chips: 逐句循环 & 整段循环
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = state.loopMode == DailyPassageLoopMode.SENTENCE_LOOP,
                    onClick = onToggleSentenceLoop,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.RepeatOne,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("逐句循环", style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("daily_loop_sentence_chip")
                )
                FilterChip(
                    selected = state.loopMode == DailyPassageLoopMode.PASSAGE_LOOP,
                    onClick = onTogglePassageLoop,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Repeat,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("整段循环", style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("daily_loop_passage_chip")
                )
            }
        }
    }
}

@Composable
private fun BlindListenStageCard(
    state: DailyPassageUiState,
    passage: DailyPassage,
    onTogglePeek: () -> Unit,
    onSeekSentence: (Int) -> Unit,
    onAdvanceStep: () -> Unit
) {
    OpticalFolioCard(
        shape = MaterialTheme.shapes.large,
        elevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("daily_blind_stage_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "盲听模式（文本已隐藏）",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                TextButton(
                    onClick = onTogglePeek,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.testTag("daily_blind_peek_toggle")
                ) {
                    Icon(
                        imageVector = if (state.blindPeekText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (state.blindPeekText) "重新隐藏" else "偷看一眼",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            if (state.blindPeekText) {
                KaraokePassageView(
                    sentences = passage.sentences,
                    activeSentenceIndex = state.currentSentenceIndex,
                    activeWordIndex = state.currentWordIndex,
                    isPlaying = state.isPlaying,
                    isSentenceLoopMode = state.loopMode == DailyPassageLoopMode.SENTENCE_LOOP,
                    showChineseTranslation = false,
                    playbackSpeed = state.speed.rate,
                    onSelectSentence = onSeekSentence
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(18.dp),
                    border = opticalSpecularBorder(width = 0.75.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DailyPassageAcousticWave(isPlaying = state.isPlaying)
                        Text(
                            text = if (state.isPlaying) {
                                "正在播放第 ${state.currentSentenceIndex + 1}/${passage.sentences.size} 句 · ${state.speed.label}"
                            } else {
                                "点击上方播放，先盲听 1–2 遍"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "听不清时可切换到 0.8x 或 0.6x，或开启「逐句循环」反复听同一句",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Button(
                onClick = onAdvanceStep,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("daily_blind_next_step_button")
            ) {
                Text("听清大意了，进入对照精听")
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextCompareStageCard(
    state: DailyPassageUiState,
    passage: DailyPassage,
    onToggleChinese: () -> Unit,
    onSeekSentence: (Int) -> Unit,
    onPlayKeyPhrase: (String) -> Unit,
    onAdvanceStep: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OpticalFolioCard(
            shape = MaterialTheme.shapes.large,
            elevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_compare_stage_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "逐词卡拉OK对照（点击句子跳转）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = onToggleChinese,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.testTag("daily_toggle_chinese_button")
                    ) {
                        Text(
                            text = if (state.showChineseTranslation) "隐藏译文" else "显示译文",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                KaraokePassageView(
                    sentences = passage.sentences,
                    activeSentenceIndex = state.currentSentenceIndex,
                    activeWordIndex = state.currentWordIndex,
                    isPlaying = state.isPlaying,
                    isSentenceLoopMode = state.loopMode == DailyPassageLoopMode.SENTENCE_LOOP,
                    showChineseTranslation = state.showChineseTranslation,
                    playbackSpeed = state.speed.rate,
                    onSelectSentence = onSeekSentence
                )
            }
        }

        // Chinese Summary + Key Phrases Card
        OpticalFolioCard(
            shape = MaterialTheme.shapes.large,
            elevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_summary_keyphrases_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (passage.summaryZh.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "中文大意",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = passage.summaryZh,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (passage.keyPhrases.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "关键词组（点击听发音）",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            passage.keyPhrases.forEach { kp ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onPlayKeyPhrase(kp.phrase) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Text(
                                            text = "${kp.phrase} · ${kp.meaningZh}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = "朗读 ${kp.phrase}",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = onAdvanceStep,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("daily_compare_next_step_button")
                ) {
                    Text("对照精听好了，去跟读录音")
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ShadowReadStageCard(
    state: DailyPassageUiState,
    passage: DailyPassage,
    recordingAmplitude: Float,
    recordingSeconds: Float,
    isRecording: Boolean,
    hasRecording: Boolean,
    recordedDurationSec: Float,
    isPlayingOwnAudio: Boolean,
    onSetSentenceOnly: (Boolean) -> Unit,
    onSeekSentence: (Int) -> Unit,
    onToggleRecord: () -> Unit,
    onPlayOwnAudio: () -> Unit,
    onAdvanceStep: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OpticalFolioCard(
            shape = MaterialTheme.shapes.large,
            elevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_shadow_stage_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "跟读模式",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = !state.shadowSentenceOnly,
                            onClick = { onSetSentenceOnly(false) },
                            label = { Text("整段跟读", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = state.shadowSentenceOnly,
                            onClick = { onSetSentenceOnly(true) },
                            label = { Text("逐句聚焦", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                // Place Recorder Panel right at the top of Step 3 so recording controls + Karaoke stay visible together.
                DailyPassageRecorderPanel(
                    title = "录下你的跟读声音",
                    idleButtonLabel = if (hasRecording) "重新跟读录音" else "开始跟读录音",
                    isRecording = isRecording,
                    hasRecording = hasRecording,
                    recordingAmplitude = recordingAmplitude,
                    recordingSeconds = recordingSeconds,
                    recordedDurationSec = recordedDurationSec,
                    isPlayingOwnAudio = isPlayingOwnAudio,
                    recordButtonTag = "daily_shadow_record_button",
                    replayButtonTag = "daily_shadow_replay_button",
                    onToggleRecord = onToggleRecord,
                    onPlayOwnAudio = onPlayOwnAudio
                )

                KaraokePassageView(
                    sentences = passage.sentences,
                    activeSentenceIndex = state.currentSentenceIndex,
                    activeWordIndex = state.currentWordIndex,
                    isPlaying = state.isPlaying,
                    isSentenceLoopMode = state.loopMode == DailyPassageLoopMode.SENTENCE_LOOP,
                    showChineseTranslation = state.showChineseTranslation,
                    playbackSpeed = state.speed.rate,
                    onSelectSentence = onSeekSentence,
                    onlyShowActiveSentence = state.shadowSentenceOnly
                )

                Button(
                    onClick = onAdvanceStep,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("daily_shadow_next_step_button")
                ) {
                    Text("跟读完成，进入复述验收")
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RetellCheckInStageCard(
    state: DailyPassageUiState,
    passage: DailyPassage,
    isCheckedInToday: Boolean,
    recordingAmplitude: Float,
    recordingSeconds: Float,
    hasShadowRecording: Boolean,
    isRetellRecording: Boolean,
    hasRetellRecording: Boolean,
    retellDurationSec: Float,
    isPlayingRetellAudio: Boolean,
    onToggleRetellPeek: () -> Unit,
    onSeekSentence: (Int) -> Unit,
    onPlayKeyPhrase: (String) -> Unit,
    onToggleRetellRecord: () -> Unit,
    onPlayRetellAudio: () -> Unit,
    onSelectComprehension: (Int) -> Unit,
    onCompleteCheckIn: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OpticalFolioCard(
            shape = MaterialTheme.shapes.large,
            elevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_retell_stage_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "合上原文 · 口头复述",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(
                        onClick = onToggleRetellPeek,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.testTag("daily_retell_peek_toggle")
                    ) {
                        Text(
                            text = if (state.retellPeekText) "收起原文" else "参考原文",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                if (passage.retellPromptZh.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = passage.retellPromptZh,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (passage.summaryZh.isNotBlank()) {
                    Text(
                        text = "大意提示：${passage.summaryZh}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (passage.keyPhrases.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        passage.keyPhrases.forEach { kp ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPlayKeyPhrase(kp.phrase) }
                            ) {
                                Text(
                                    text = kp.phrase,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                if (state.retellPeekText) {
                    KaraokePassageView(
                        sentences = passage.sentences,
                        activeSentenceIndex = state.currentSentenceIndex,
                        activeWordIndex = state.currentWordIndex,
                        isPlaying = state.isPlaying,
                        isSentenceLoopMode = state.loopMode == DailyPassageLoopMode.SENTENCE_LOOP,
                        showChineseTranslation = false,
                        onSelectSentence = onSeekSentence
                    )
                }

                DailyPassageRecorderPanel(
                    title = "录下你的复述",
                    idleButtonLabel = if (hasRetellRecording) "重新录复述" else "开始复述录音",
                    isRecording = isRetellRecording,
                    hasRecording = hasRetellRecording,
                    recordingAmplitude = recordingAmplitude,
                    recordingSeconds = recordingSeconds,
                    recordedDurationSec = retellDurationSec,
                    isPlayingOwnAudio = isPlayingRetellAudio,
                    recordButtonTag = "daily_retell_record_button",
                    replayButtonTag = "daily_retell_replay_button",
                    onToggleRecord = onToggleRetellRecord,
                    onPlayOwnAudio = onPlayRetellAudio
                )
            }
        }

        // Check-in & Acceptance Summary Card
        OpticalFolioCard(
            shape = MaterialTheme.shapes.large,
            elevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_checkin_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "今日精听验收",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )

                val speedsSummary = state.speedsUsed
                    .ifEmpty { setOf(state.speed) }
                    .sortedBy { it.rate }
                    .joinToString(" / ") { it.label }
                Text(
                    text = "已精听 ${state.completedPasses} 遍（$speedsSummary）· 跟读${if (hasShadowRecording) "已录" else "可选"} · 复述${if (hasRetellRecording) "已录" else "可选"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "本次盲听/精听理解度自评",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(60 to "60% 抓大意", 80 to "80% 基本听懂", 95 to "95% 全听清").forEach { (pct, label) ->
                            FilterChip(
                                selected = state.comprehensionPercent == pct,
                                onClick = { onSelectComprehension(pct) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("daily_comprehension_$pct")
                            )
                        }
                    }
                }

                Button(
                    onClick = onCompleteCheckIn,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("daily_complete_checkin_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isCheckedInToday) "更新今日精听打卡" else "完成今日精听打卡",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}

@Composable
private fun DailyPassageRecorderPanel(
    title: String,
    idleButtonLabel: String,
    isRecording: Boolean,
    hasRecording: Boolean,
    recordingAmplitude: Float,
    recordingSeconds: Float,
    recordedDurationSec: Float,
    isPlayingOwnAudio: Boolean,
    recordButtonTag: String,
    replayButtonTag: String,
    onToggleRecord: () -> Unit,
    onPlayOwnAudio: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = opticalSpecularBorder(width = 0.75.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (isRecording) {
                    Text(
                        text = String.format(Locale.US, "录音中 %.1fs", recordingSeconds),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (hasRecording) {
                    Text(
                        text = String.format(Locale.US, "已录 %.1fs", recordedDurationSec),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (isRecording) {
                LinearProgressIndicator(
                    progress = { recordingAmplitude.coerceIn(0.06f, 1f) },
                    color = MaterialTheme.colorScheme.error,
                    trackColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onToggleRecord,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(recordButtonTag)
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isRecording) "停止录音" else idleButtonLabel)
                }

                if (hasRecording && !isRecording) {
                    OutlinedButton(
                        onClick = onPlayOwnAudio,
                        modifier = Modifier.testTag(replayButtonTag)
                    ) {
                        Icon(
                            imageVector = if (isPlayingOwnAudio) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isPlayingOwnAudio) "停止" else "回放")
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyPassageAcousticWave(isPlaying: Boolean) {
    val transition = rememberInfiniteTransition(label = "daily_blind_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "daily_blind_wave_phase"
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0..6) {
            val scaleY = if (isPlaying) {
                val wave = (sin((phase + i * 0.16f) * 2.0 * PI).toFloat() + 1f) * 0.5f
                0.32f + 0.68f * wave
            } else {
                0.28f + (if (i % 2 == 0) 0.14f else 0.04f)
            }
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(30.dp)
                    .graphicsLayer { this.scaleY = scaleY }
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isPlaying) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PassageLibraryBottomSheet(
    passages: List<DailyPassage>,
    selectedPassageId: String?,
    recommendedPassageId: String?,
    progress: DailyPassageStoreSnapshot,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var categoryFilter by remember { mutableStateOf<DailyPassageCategory?>(null) }
    val filtered = remember(passages, categoryFilter) {
        if (categoryFilter == null) passages else passages.filter { it.category == categoryFilter }
    }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 6.dp)
                .testTag("daily_passage_library_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "精听段落库（共 ${passages.size} 篇）",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = categoryFilter == null,
                    onClick = { categoryFilter = null },
                    label = { Text("全部 (${passages.size})") },
                    modifier = Modifier.testTag("daily_lib_filter_all")
                )
                DailyPassageCategory.entries.forEach { cat ->
                    val count = passages.count { it.category == cat }
                    FilterChip(
                        selected = categoryFilter == cat,
                        onClick = { categoryFilter = cat },
                        label = { Text("${cat.labelZh} ($count)") },
                        modifier = Modifier.testTag("daily_lib_filter_${cat.name.lowercase()}")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filtered, key = { it.id }) { item ->
                    val isSelected = item.id == selectedPassageId
                    val isRecommended = item.id == recommendedPassageId
                    val rec = progress.recordFor(item.id)
                    val checkedInToday = item.id in progress.checkedInPassageIdsToday

                    Surface(
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = if (isSelected) 1.25.dp else 0.75.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelect(item.id) }
                            .testTag("daily_lib_item_${item.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isRecommended) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = "今日推荐",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${item.category.labelZh} · ${item.level} · ${item.wordCount} 词",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (checkedInToday) {
                                    Text(
                                        text = "今日已打卡 ✓",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else if (rec.listenPasses > 0) {
                                    Text(
                                        text = "已听 ${rec.listenPasses} 遍",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Text(
                                text = item.titleZh,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = item.summaryZh,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
