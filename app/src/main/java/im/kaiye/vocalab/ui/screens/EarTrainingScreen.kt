package im.kaiye.vocalab.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.data.audio.EarTrainingCategory
import im.kaiye.vocalab.data.audio.EarTrainingCheckpoint
import im.kaiye.vocalab.data.audio.EarTrainingPhase
import im.kaiye.vocalab.data.audio.EarTrainingPlaybackStatus
import im.kaiye.vocalab.data.audio.EarTrainingPreloadState
import im.kaiye.vocalab.data.audio.EarTrainingPreloadStatus
import im.kaiye.vocalab.data.audio.EarTrainingState
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.TtsEngineMode
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.components.EarTrainingPlaybackCommand
import im.kaiye.vocalab.ui.components.EarTrainingPrimaryResumeButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.onGloballyPositioned
import im.kaiye.vocalab.ui.components.LocalPassageViewport
import im.kaiye.vocalab.ui.components.PassageViewport
import im.kaiye.vocalab.ui.components.LocalGlassBottomInset
import im.kaiye.vocalab.ui.components.resolveEarTrainingCommandForPrimaryAction
import im.kaiye.vocalab.ui.components.resolveEarTrainingPrimaryControlState
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.OpticalFolioCard
import im.kaiye.vocalab.ui.theme.OpticalSlidingSegmentedControl
import im.kaiye.vocalab.ui.theme.rememberGlassChromeStyle
import im.kaiye.vocalab.ui.theme.opticalSpecularBorder
import im.kaiye.vocalab.ui.theme.tactilePressScale
import kotlin.math.PI
import kotlin.math.sin

enum class EarTrainingSubMode(val labelZh: String) {
    PHRASE_LIST("句集磨耳"),
    DAILY_PASSAGE("每日精听")
}

@Composable
fun EarTrainingScreen(
    viewModel: VocaLabViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.earTrainingState.collectAsStateWithLifecycle()
    val checkpoint by viewModel.earTrainingCheckpoint.collectAsStateWithLifecycle()
    val allPhrases by viewModel.allPhrases.collectAsStateWithLifecycle()
    val totalMinutes by viewModel.earTrainingTotalMinutes.collectAsStateWithLifecycle()
    val preloadState by viewModel.earTrainingPreloadState.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val dispatchPlaybackCommand = rememberEarTrainingCommandDispatcher(viewModel)
    var subMode by rememberSaveable { mutableStateOf(EarTrainingSubMode.PHRASE_LIST) }

    Column(modifier = modifier.fillMaxSize()) {
        OpticalSlidingSegmentedControl(
            items = EarTrainingSubMode.entries,
            selectedItem = subMode,
            onSelect = { next ->
                if (next != subMode) {
                    if (next == EarTrainingSubMode.DAILY_PASSAGE && state.isPlaying) {
                        viewModel.pauseEarTraining()
                    } else if (next == EarTrainingSubMode.PHRASE_LIST) {
                        viewModel.pauseDailyPassagePlayback()
                    }
                    subMode = next
                }
            },
            labelProvider = { it.labelZh },
            itemTagProvider = { "ear_submode_${it.name.lowercase()}" },
            itemWidth = null,
            height = 38.dp,
            containerTag = "ear_submode_switcher",
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = EarTrainingPageHorizontalPadding, vertical = 8.dp)
        )

        when (subMode) {
            EarTrainingSubMode.PHRASE_LIST -> {
                EarTrainingScreenContent(
                    state = state,
                    totalMinutes = totalMinutes,
                    accentShortLabel = settings.accentEnum.shortLabel,
                    checkpoint = checkpoint,
                    allPhrases = allPhrases,
                    preloadState = preloadState,
                    isDeviceTts = settings.ttsEngineEnum == TtsEngineMode.DEVICE_TTS,
                    onSelectCategory = viewModel::selectEarTrainingCategory,
                    onSetShuffle = viewModel::setEarTrainingShuffle,
                    onPlaybackCommand = dispatchPlaybackCommand,
                    onPreloadPlaylist = viewModel::preloadCurrentEarTrainingPlaylist,
                    onCancelPreload = viewModel::cancelEarTrainingPreload,
                    onRetryFailedPreload = viewModel::retryFailedEarTrainingPreload,
                    onOpenCostCapSettings = viewModel::openMonthlyCostCapSettings,
                    modifier = Modifier.weight(1f)
                )
            }

            EarTrainingSubMode.DAILY_PASSAGE -> {
                DailyPassageViewport(Modifier.weight(1f)) {
                    DailyPassageSection(viewModel = viewModel)
                }
            }
        }
    }
}

/**
 * Dispatches explicit Play / Pause / Resume commands for ear training, asking once per screen
 * visit for notification permission (API 33+) before a start command so lock-screen controls
 * can appear. Because the async permission callback always executes the captured explicit start
 * command (never a toggle), playback started concurrently from another entry is never paused.
 */
@Composable
internal fun rememberEarTrainingCommandDispatcher(
    viewModel: VocaLabViewModel
): (EarTrainingPlaybackCommand) -> Unit {
    val context = LocalContext.current
    var requestedNotifOnce by remember { mutableStateOf(false) }
    var pendingStartCommand by remember { mutableStateOf(EarTrainingPlaybackCommand.RESUME) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Proceed regardless of grant result with an explicit Play/Resume command (never toggle).
        viewModel.dispatchEarTrainingPlaybackCommand(pendingStartCommand)
    }
    return { command ->
        val isStartCommand = command == EarTrainingPlaybackCommand.PLAY ||
            command == EarTrainingPlaybackCommand.RESUME
        if (isStartCommand &&
            !viewModel.earTrainingState.value.isPlaying &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !requestedNotifOnce &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestedNotifOnce = true
            pendingStartCommand = command
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.dispatchEarTrainingPlaybackCommand(command)
        }
    }
}

/** The mini player joins the bottom bar only while a listening session is running or paused. */
internal fun earTrainingShowsMiniPlayer(state: EarTrainingState): Boolean =
    state.status == EarTrainingPlaybackStatus.PLAYING ||
        state.status == EarTrainingPlaybackStatus.PAUSED

/** Player layer of the glass bottom bar, wired to the live ear-training session. */
@Composable
fun EarTrainingMiniPlayer(viewModel: VocaLabViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.earTrainingState.collectAsStateWithLifecycle()
    val dispatchPlaybackCommand = rememberEarTrainingCommandDispatcher(viewModel)
    EarTrainingPlayerBar(
        state = state,
        onPlaybackCommand = dispatchPlaybackCommand,
        onPrevious = viewModel::previousEarTrainingPhrase,
        onNext = viewModel::nextEarTrainingPhrase,
        modifier = modifier
    )
}

internal fun earTrainingPlaylistProgress(state: EarTrainingState): Float =
    if (state.totalCount > 0) {
        (state.displayIndex.toFloat() / state.totalCount.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

/**
 * The level chip already sits on the now-playing card, so the mini player spends its
 * narrow title slot on the phrase title alone.
 */
internal fun earTrainingPlayerBarTitle(state: EarTrainingState): String {
    val phrase = state.currentPhrase ?: return "暂无可播放句子"
    return phrase.titleZh.ifBlank { phrase.level.labelZh }
}

internal fun earTrainingResumePromptText(state: EarTrainingState): String? =
    if (state.hasResumableCheckpoint &&
        state.status == EarTrainingPlaybackStatus.IDLE &&
        state.totalCount > 0
    ) {
        "继续上次：第 ${state.displayIndex}/${state.totalCount} 句"
    } else {
        null
    }

internal fun earTrainingPlayerBarStatusText(state: EarTrainingState): String = when (state.status) {
    EarTrainingPlaybackStatus.PAUSED -> "已暂停"
    EarTrainingPlaybackStatus.COMPLETED -> "已完成"
    EarTrainingPlaybackStatus.IDLE -> if (state.hasResumableCheckpoint && state.totalCount > 0) {
        "待续播"
    } else {
        "准备就绪"
    }
    EarTrainingPlaybackStatus.PLAYING -> when (state.phase) {
        EarTrainingPhase.LOADING_TTS -> "加载中"
        EarTrainingPhase.FOLLOW_PAUSE -> "跟读停顿"
        EarTrainingPhase.SLOW_PASS,
        EarTrainingPhase.NORMAL_PASS_1,
        EarTrainingPhase.NORMAL_PASS_2,
        EarTrainingPhase.IDLE -> "播放中"
    }
}

internal fun earTrainingPreloadActionLabel(preloadState: EarTrainingPreloadState): String = when {
    preloadState.isAllCached -> "已下载"
    preloadState.isPausedByCostCap -> "去设置调整"
    preloadState.hasFailures -> "重试失败"
    else -> "预下载本单"
}

internal fun earTrainingPreloadProgressText(preloadState: EarTrainingPreloadState): String =
    if (preloadState.hasFailures) {
        "已完成 ${preloadState.cachedCount}/${preloadState.totalCount} · 失败 ${preloadState.failedPhraseIds.size} 句"
    } else {
        "已完成 ${preloadState.cachedCount}/${preloadState.totalCount}"
    }

@Composable
internal fun EarTrainingScreenContent(
    state: EarTrainingState,
    totalMinutes: Int,
    accentShortLabel: String,
    checkpoint: EarTrainingCheckpoint? = null,
    allPhrases: List<PracticePhrase> = state.playlist,
    preloadState: EarTrainingPreloadState = EarTrainingPreloadState(),
    isDeviceTts: Boolean = false,
    onSelectCategory: (EarTrainingCategory) -> Unit,
    onSetShuffle: (Boolean) -> Unit,
    onPlaybackCommand: (EarTrainingPlaybackCommand) -> Unit,
    onPreloadPlaylist: () -> Unit = {},
    onCancelPreload: () -> Unit = {},
    onRetryFailedPreload: () -> Unit = {},
    onOpenCostCapSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val phrase = state.currentPhrase
    val primaryControlState = remember(state, checkpoint, allPhrases) {
        resolveEarTrainingPrimaryControlState(
            state = state,
            checkpoint = checkpoint,
            allPhrases = allPhrases
        )
    }

    val bottomInset = LocalGlassBottomInset.current
    val edgeFadeColor = MaterialTheme.colorScheme.background
    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    start = EarTrainingPageHorizontalPadding,
                    top = 12.dp,
                    end = EarTrainingPageHorizontalPadding,
                    bottom = bottomInset + 24.dp
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 0. Top One-Tap Resume / Play-Pause Primary Control
            EarTrainingPrimaryResumeButton(
                controlState = primaryControlState,
                onClick = {
                    onPlaybackCommand(
                        resolveEarTrainingCommandForPrimaryAction(primaryControlState.action)
                    )
                }
            )

            // 1. Category Filter Row
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "听单范围",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "累计磨耳朵 $totalMinutes 分钟",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("ear_training_total_minutes")
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EarTrainingCategory.entries.forEach { category ->
                        FilterChip(
                            selected = state.category == category,
                            onClick = { onSelectCategory(category) },
                            label = {
                                Text(
                                    text = category.labelZh,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            modifier = Modifier.testTag("ear_category_${category.name.lowercase()}")
                        )
                    }
                }

                // Order toggle (Sequential / Shuffle) + Accent & sentence count aligned with category header row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ear_order_control_row"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EarOrderSegmentedControl(
                        shuffleEnabled = state.shuffleEnabled,
                        onSetShuffle = onSetShuffle,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .widthIn(min = 160.dp, max = 188.dp)
                            .testTag("ear_order_toggle_row")
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.testTag("ear_order_count_badge")
                    ) {
                        Text(
                            text = "$accentShortLabel · 共 ${state.totalCount} 句",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                EarTrainingPreloadCard(
                    preloadState = preloadState,
                    isDeviceTts = isDeviceTts,
                    onPreloadPlaylist = onPreloadPlaylist,
                    onCancelPreload = onCancelPreload,
                    onRetryFailedPreload = onRetryFailedPreload,
                    onOpenCostCapSettings = onOpenCostCapSettings
                )
            }

            // 2. Main Now-Playing Listening Folio Card (Bilingual Display + Acoustic Phase Pulse)
            OpticalFolioCard(
                shape = MaterialTheme.shapes.large,
                elevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ear_training_now_playing_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (phrase != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = phrase.level.labelZh,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                if (phrase.titleZh.isNotBlank()) {
                                    Text(
                                        text = phrase.titleZh,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            EarTrainingAcousticPulse(
                                isPlaying = state.isPlaying,
                                phase = state.phase
                            )
                        }

                        Text(
                            text = phrase.englishText,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ear_training_english_text")
                        )

                        Text(
                            text = phrase.chineseMeaning,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ear_training_chinese_text")
                        )

                        if (phrase.effectiveKeyPhrases.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .testTag("ear_training_key_phrases"),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                phrase.effectiveKeyPhrases.forEach { keyPhrase ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = keyPhrase,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "当前分类暂无可播放句子",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp)
                        )
                    }

                    // Rhythm guide note
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "每句节奏：0.8x 慢速 1 遍 → 跟读停顿 3 秒 → 1.0x 常速 2 遍 → 下一句（支持锁屏后台播放与通知栏控制）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            // 3. Skip Warning / Completion Banner
            if (state.skippedCount > 0 && !state.lastSkipMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ear_training_skip_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = state.lastSkipMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            if (!state.statusMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ear_training_status_banner")
                ) {
                    Text(
                        text = state.statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }
        }

        EarTrainingScrollEdgeFadeOverlay(
            scrollState = scrollState,
            fadeColor = edgeFadeColor,
            fadeBottom = bottomInset == 0.dp,
            modifier = Modifier.fillMaxSize()
        )
    }
}

internal val EarTrainingPageHorizontalPadding = 16.dp
private val EarTrainingScrollFadeHeight = 20.dp

internal fun earTrainingEdgeFadeAlpha(distancePx: Int, fadePx: Float): Float {
    if (fadePx <= 0f || distancePx <= 0) return 0f
    return (distancePx.toFloat() / fadePx).coerceIn(0f, 1f)
}

/**
 * Independent draw-phase edge-fade overlay that softly dissolves scrolled content into the
 * viewport edges without allocating a full-viewport [CompositingStrategy.Offscreen] buffer.
 * Scroll offsets are read only during draw so scrolling adds no extra recompositions, and
 * edges flush with the viewport skip drawing entirely. The bottom fade is skipped while the
 * glass bar floats over the page so content stays visible (blurred at 1/8 scale) through it.
 */
@Composable
private fun EarTrainingScrollEdgeFadeOverlay(
    scrollState: ScrollState,
    fadeColor: Color,
    fadeBottom: Boolean,
    modifier: Modifier = Modifier
) {
    Spacer(
        modifier = modifier.drawBehind {
            val fadePx = EarTrainingScrollFadeHeight.toPx().coerceAtMost(size.height / 2f)
            if (fadePx <= 0f) return@drawBehind

            val topAlpha = if (scrollState.canScrollBackward) {
                earTrainingEdgeFadeAlpha(scrollState.value, fadePx)
            } else {
                0f
            }
            if (topAlpha > 0f) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to fadeColor.copy(alpha = topAlpha),
                        0.6f to fadeColor.copy(alpha = topAlpha * 0.45f),
                        1f to Color.Transparent,
                        startY = 0f,
                        endY = fadePx
                    ),
                    size = Size(size.width, fadePx)
                )
            }

            if (fadeBottom && scrollState.canScrollForward) {
                val remaining = (scrollState.maxValue - scrollState.value).coerceAtLeast(0)
                val bottomAlpha = earTrainingEdgeFadeAlpha(remaining, fadePx)
                if (bottomAlpha > 0f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.4f to fadeColor.copy(alpha = bottomAlpha * 0.45f),
                            1f to fadeColor.copy(alpha = bottomAlpha),
                            startY = size.height - fadePx,
                            endY = size.height
                        ),
                        topLeft = Offset(0f, size.height - fadePx),
                        size = Size(size.width, fadePx)
                    )
                }
            }
        }
    )
}

@Composable
internal fun EarTrainingPlayerBar(
    state: EarTrainingState,
    onPlaybackCommand: (EarTrainingPlaybackCommand) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progressFraction = earTrainingPlaylistProgress(state)
    val titleText = earTrainingPlayerBarTitle(state)
    val statusText = earTrainingPlayerBarStatusText(state)
    val indexText = if (state.totalCount > 0) {
        "第 ${state.displayIndex}/${state.totalCount} 句"
    } else {
        "第 0/0 句"
    }
    val glass = rememberGlassChromeStyle()
    val statusColor = when {
        state.isPlaying && state.phase == EarTrainingPhase.FOLLOW_PAUSE ->
            MaterialTheme.colorScheme.secondary
        state.isPlaying ->
            MaterialTheme.colorScheme.primary
        else ->
            glass.contentMuted
    }
    val playInteraction = remember { MutableInteractionSource() }

    // Rendered inside the glass bottom bar's player layer; the container supplies the surface.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ear_training_player_bar")
            .padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left: current phrase info (single-line ellipsized) + index & playback status
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("ear_training_player_bar_title")
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = indexText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = glass.contentMuted,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("ear_training_progress_text")
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.contentMuted
                    )
                    if (state.isPlaying && state.phase == EarTrainingPhase.LOADING_TTS) {
                        CircularProgressIndicator(
                            strokeWidth = 1.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Medium
                        ),
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("ear_training_player_bar_status")
                    )
                }
            }

            // Visual sizes stay compact; IconButton still reserves a 48dp touch target.
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(
                    onClick = onPrevious,
                    enabled = state.hasPrevious,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("ear_training_prev_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "上一句",
                        modifier = Modifier.size(22.dp)
                    )
                }

                FilledIconButton(
                    onClick = {
                        onPlaybackCommand(
                            if (state.isPlaying) {
                                EarTrainingPlaybackCommand.PAUSE
                            } else {
                                EarTrainingPlaybackCommand.RESUME
                            }
                        )
                    },
                    enabled = state.playlist.isNotEmpty(),
                    interactionSource = playInteraction,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .tactilePressScale(playInteraction, pressedScale = 0.93f)
                        .testTag("ear_training_play_pause_button")
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) "暂停" else "播放",
                        modifier = Modifier.size(26.dp)
                    )
                }

                FilledTonalIconButton(
                    onClick = onNext,
                    enabled = state.hasNext,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("ear_training_next_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "下一句",
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // Playlist progress (整单进度: displayIndex / totalCount)
        LinearProgressIndicator(
            progress = { progressFraction },
            color = MaterialTheme.colorScheme.primary,
            trackColor = glass.divider,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp)
                .height(3.dp)
                .testTag("ear_training_player_bar_progress")
        )
    }
}
@Composable
private fun EarTrainingAcousticPulse(
    isPlaying: Boolean,
    phase: EarTrainingPhase
) {
    val activeColor = when {
        isPlaying && phase == EarTrainingPhase.FOLLOW_PAUSE -> MaterialTheme.colorScheme.secondary
        isPlaying -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val transition = rememberInfiniteTransition(label = "ear_acoustic_pulse")
    val phaseAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ear_acoustic_phase"
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0..2) {
            val scaleY = if (isPlaying) {
                val wave = (sin((phaseAnim + i * 0.28f) * 2.0 * PI).toFloat() + 1f) * 0.5f
                0.45f + 0.55f * wave
            } else {
                0.35f
            }
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(14.dp)
                    .graphicsLayer { this.scaleY = scaleY }
                    .clip(RoundedCornerShape(50))
                    .background(activeColor)
            )
        }
    }
}

@Composable
internal fun EarTrainingPreloadCard(
    preloadState: EarTrainingPreloadState,
    isDeviceTts: Boolean,
    onPreloadPlaylist: () -> Unit,
    onCancelPreload: () -> Unit,
    onRetryFailedPreload: () -> Unit,
    onOpenCostCapSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.82f),
        shape = MaterialTheme.shapes.medium,
        border = opticalSpecularBorder(width = 0.85.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("ear_training_preload_card")
    ) {
        if (isDeviceTts) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudDone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "系统朗读已支持离线播放（切换 Gemini TTS 后可预下载本单）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Surface
        }

        if (preloadState.isDownloading) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "预下载中 · ${earTrainingPreloadProgressText(preloadState)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("ear_training_preload_progress_text")
                        )
                    }
                    TextButton(
                        onClick = onCancelPreload,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.testTag("ear_training_preload_cancel_button")
                    ) {
                        Text("取消", style = MaterialTheme.typography.labelMedium)
                    }
                }
                LinearProgressIndicator(
                    progress = { preloadState.progressFraction },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .testTag("ear_training_preload_progress_bar")
                )
            }
            return@Surface
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = when {
                    preloadState.isAllCached -> Icons.Rounded.CloudDone
                    preloadState.isPausedByCostCap || preloadState.hasFailures -> Icons.Rounded.WarningAmber
                    else -> Icons.Rounded.CloudDownload
                },
                contentDescription = null,
                tint = when {
                    preloadState.isAllCached -> MaterialTheme.colorScheme.primary
                    preloadState.isPausedByCostCap || preloadState.hasFailures -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = when {
                        preloadState.isAllCached -> "本单已离线缓存"
                        preloadState.isPausedByCostCap -> "费用达上限，预下载已暂停"
                        preloadState.hasFailures -> "预下载部分失败"
                        else -> "离线预下载"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        preloadState.isAllCached -> "已完成 ${preloadState.cachedCount}/${preloadState.totalCount} 句，无网可播"
                        preloadState.isPausedByCostCap ->
                            "已缓存 ${preloadState.cachedCount}/${preloadState.totalCount} 句 · 调整上限后可继续"
                        preloadState.hasFailures -> earTrainingPreloadProgressText(preloadState)
                        preloadState.status == EarTrainingPreloadStatus.CANCELLED && preloadState.cachedCount > 0 ->
                            "已取消 · 已缓存 ${preloadState.cachedCount}/${preloadState.totalCount} 句"
                        preloadState.cachedCount > 0 ->
                            "已缓存 ${preloadState.cachedCount}/${preloadState.totalCount} 句"
                        else ->
                            "将本单 ${preloadState.totalCount} 句合成落盘，无网可播"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (preloadState.isPausedByCostCap || preloadState.hasFailures) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("ear_training_preload_subtitle")
                )
            }

            if (preloadState.isAllCached) {
                FilledTonalButton(
                    onClick = {},
                    enabled = false,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("ear_training_preload_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = earTrainingPreloadActionLabel(preloadState),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            } else if (preloadState.isPausedByCostCap) {
                FilledTonalButton(
                    onClick = onOpenCostCapSettings,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("ear_training_preload_open_settings_button")
                ) {
                    Text(
                        text = earTrainingPreloadActionLabel(preloadState),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            } else if (preloadState.hasFailures) {
                FilledTonalButton(
                    onClick = onRetryFailedPreload,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("ear_training_preload_retry_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = earTrainingPreloadActionLabel(preloadState),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            } else {
                FilledTonalButton(
                    onClick = onPreloadPlaylist,
                    enabled = preloadState.totalCount > 0,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("ear_training_preload_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = earTrainingPreloadActionLabel(preloadState),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun EarOrderSegmentedControl(
    shuffleEnabled: Boolean,
    onSetShuffle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.height(36.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EarOrderSegmentItem(
                label = "顺序",
                icon = Icons.Rounded.Repeat,
                selected = !shuffleEnabled,
                onClick = { onSetShuffle(false) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("ear_order_sequential")
            )
            EarOrderSegmentItem(
                label = "随机",
                icon = Icons.Rounded.Shuffle,
                selected = shuffleEnabled,
                onClick = { onSetShuffle(true) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("ear_order_shuffle")
            )
        }
    }
}

@Composable
private fun EarOrderSegmentItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(50))
            .background(containerColor)
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = contentColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
internal fun DailyPassageViewport(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val dailyScroll = rememberScrollState()
    val bottomInset = LocalGlassBottomInset.current
    val edgeFadeColor = MaterialTheme.colorScheme.background
    val viewport = remember(dailyScroll) { PassageViewport(dailyScroll) }
    Box(modifier = modifier.fillMaxWidth()
        .testTag("daily_viewport")
        .onGloballyPositioned { viewport.coordinates = it }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(dailyScroll)
                .padding(
                    start = EarTrainingPageHorizontalPadding,
                    top = 6.dp,
                    end = EarTrainingPageHorizontalPadding,
                    bottom = bottomInset + 24.dp
                )
        ) {
            CompositionLocalProvider(LocalPassageViewport provides viewport) {
                content()
            }
        }
        EarTrainingScrollEdgeFadeOverlay(
            scrollState = dailyScroll,
            fadeColor = edgeFadeColor,
            fadeBottom = bottomInset == 0.dp,
            modifier = Modifier.fillMaxSize()
        )
        val returnToSentence = viewport.returnToSentence
        if (returnToSentence != null && !dailyScroll.isScrollInProgress) {
            FilledTonalButton(
                onClick = returnToSentence,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = bottomInset + 12.dp)
                    .testTag("daily_return_to_sentence")
            ) {
                Text("回到当前句")
            }
        }
    }
}
