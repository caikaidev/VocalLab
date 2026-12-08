package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.audio.EarTrainingCategory
import com.example.data.audio.EarTrainingPhase
import com.example.data.audio.EarTrainingPlaybackStatus
import com.example.data.audio.EarTrainingPreloadState
import com.example.data.audio.EarTrainingPreloadStatus
import com.example.data.audio.EarTrainingState
import com.example.data.model.TtsEngineMode
import com.example.ui.VocaLabViewModel
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun EarTrainingScreen(
    viewModel: VocaLabViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by viewModel.earTrainingState.collectAsStateWithLifecycle()
    val totalMinutes by viewModel.earTrainingTotalMinutes.collectAsStateWithLifecycle()
    val preloadState by viewModel.earTrainingPreloadState.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()

    var requestedNotifOnce by remember { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Proceed regardless of grant result; playback works either way.
        viewModel.toggleEarTrainingPlayPause()
    }

    val handlePlayPauseClick: () -> Unit = {
        if (!state.isPlaying &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !requestedNotifOnce &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestedNotifOnce = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.toggleEarTrainingPlayPause()
        }
    }

    EarTrainingScreenContent(
        state = state,
        totalMinutes = totalMinutes,
        accentShortLabel = settings.accentEnum.shortLabel,
        preloadState = preloadState,
        isDeviceTts = settings.ttsEngineEnum == TtsEngineMode.DEVICE_TTS,
        onSelectCategory = viewModel::selectEarTrainingCategory,
        onSetShuffle = viewModel::setEarTrainingShuffle,
        onPlayPause = handlePlayPauseClick,
        onPrevious = viewModel::previousEarTrainingPhrase,
        onNext = viewModel::nextEarTrainingPhrase,
        onPreloadPlaylist = viewModel::preloadCurrentEarTrainingPlaylist,
        onCancelPreload = viewModel::cancelEarTrainingPreload,
        onRetryFailedPreload = viewModel::retryFailedEarTrainingPreload,
        onOpenCostCapSettings = viewModel::openMonthlyCostCapSettings,
        modifier = modifier
    )
}

internal fun earTrainingPlaylistProgress(state: EarTrainingState): Float =
    if (state.totalCount > 0) {
        (state.displayIndex.toFloat() / state.totalCount.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

internal fun earTrainingPlayerBarTitle(state: EarTrainingState): String {
    val phrase = state.currentPhrase ?: return "暂无可播放句子"
    return if (phrase.titleZh.isNotBlank()) {
        "${phrase.level.labelZh} · ${phrase.titleZh}"
    } else {
        phrase.level.labelZh
    }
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
    preloadState: EarTrainingPreloadState = EarTrainingPreloadState(),
    isDeviceTts: Boolean = false,
    onSelectCategory: (EarTrainingCategory) -> Unit,
    onSetShuffle: (Boolean) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPreloadPlaylist: () -> Unit = {},
    onCancelPreload: () -> Unit = {},
    onRetryFailedPreload: () -> Unit = {},
    onOpenCostCapSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val phrase = state.currentPhrase

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            EarTrainingPlayerBar(
                state = state,
                onPlayPause = onPlayPause,
                onPrevious = onPrevious,
                onNext = onNext
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    start = 16.dp,
                    top = 12.dp,
                    end = 16.dp,
                    bottom = innerPadding.calculateBottomPadding() + 20.dp
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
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

                // Order toggle (Sequential / Shuffle) + Accent badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.testTag("ear_order_toggle_row")
                    ) {
                        SegmentedButton(
                            selected = !state.shuffleEnabled,
                            onClick = { onSetShuffle(false) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Repeat,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("ear_order_sequential")
                        ) {
                            Text("顺序", style = MaterialTheme.typography.labelMedium)
                        }
                        SegmentedButton(
                            selected = state.shuffleEnabled,
                            onClick = { onSetShuffle(true) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("ear_order_shuffle")
                        ) {
                            Text("随机", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Text(
                        text = "$accentShortLabel · 共 ${state.totalCount} 句",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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

            val resumePromptText = earTrainingResumePromptText(state)
            if (resumePromptText != null) {
                Surface(
                    onClick = onPlayPause,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ear_training_resume_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = resumePromptText,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("ear_training_resume_text")
                            )
                        }
                        Text(
                            text = "点此续播",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            // 2. Main Now-Playing Card (Bilingual Sentence Display + Rhythm Guide)
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ear_training_now_playing_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (phrase != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Text(
                                    text = phrase.level.labelZh,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            if (phrase.titleZh.isNotBlank()) {
                                Text(
                                    text = phrase.titleZh,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            text = phrase.englishText,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ear_training_english_text")
                        )

                        Text(
                            text = phrase.chineseMeaning,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                lineHeight = 25.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ear_training_chinese_text")
                        )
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
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
    }
}

@Composable
internal fun EarTrainingPlayerBar(
    state: EarTrainingState,
    onPlayPause: () -> Unit,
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
    val statusColor = when {
        state.isPlaying && state.phase == EarTrainingPhase.FOLLOW_PAUSE ->
            MaterialTheme.colorScheme.secondary
        state.isPlaying ->
            MaterialTheme.colorScheme.primary
        else ->
            MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("ear_training_player_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top thin playlist progress line (整单进度: displayIndex / totalCount)
            LinearProgressIndicator(
                progress = { progressFraction },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Butt,
                gapSize = 0.dp,
                drawStopIndicator = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .testTag("ear_training_player_bar_progress")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.testTag("ear_training_progress_text")
                        )
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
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

                // Right: transport control group (Prev >=48dp, Play/Pause >=56dp, Next >=48dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = onPrevious,
                        enabled = state.hasPrevious,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("ear_training_prev_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "上一句",
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    FilledIconButton(
                        onClick = onPlayPause,
                        enabled = state.playlist.isNotEmpty(),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("ear_training_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "暂停" else "播放",
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onNext,
                        enabled = state.hasNext,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("ear_training_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "下一句",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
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
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
