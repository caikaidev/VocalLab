package im.kaiye.vocalab.ui.screens

import im.kaiye.vocalab.ui.components.LocalGlassBottomInset
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.data.ai.LiveReviewItem
import im.kaiye.vocalab.data.ai.LiveSpeaker
import im.kaiye.vocalab.data.ai.LiveTranscriptEntry
import im.kaiye.vocalab.data.ai.formatLiveDuration
import im.kaiye.vocalab.data.ai.liveVoiceNameForAccent
import im.kaiye.vocalab.data.model.CurriculumCatalog
import im.kaiye.vocalab.data.model.DialogueScenario
import im.kaiye.vocalab.ui.LiveReviewState
import im.kaiye.vocalab.ui.LiveSessionStatus
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.components.MicPermissionCard
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalOpticalSurfaceTokens
import im.kaiye.vocalab.ui.theme.OpticalFolioCard
import im.kaiye.vocalab.ui.theme.OpticalGlassSurface
import im.kaiye.vocalab.ui.theme.opticalSpecularBorder

@Composable
fun LiveDialogueScreen(
    viewModel: VocaLabViewModel,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.liveDialogueState.collectAsStateWithLifecycle()
    LiveScreenAwake(uiState.isBusy)
    val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()
    val scenarios = remember(CurriculumCatalog.scenarios) { CurriculumCatalog.scenarios }
    val accent = userSettings.accentEnum
    val config by viewModel.gptLiveConfigState.collectAsStateWithLifecycle()
    val isGpt = config.engine == im.kaiye.vocalab.core.LiveEngine.GPT
    val voiceName = if (isGpt) im.kaiye.vocalab.data.ai.gptLiveVoiceNameForAccent(accent) else liveVoiceNameForAccent(accent)

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            viewModel.startLiveDialogue()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopLiveDialogueIfActive()
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(uiState.transcript.lastOrNull()?.id) {
        if (uiState.transcript.isNotEmpty() && uiState.status == LiveSessionStatus.ACTIVE) {
            val targetIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            listState.scrollToItem(targetIndex)
        }
    }

    val remainingSeconds = (uiState.maxDurationSeconds - uiState.elapsedSeconds).coerceAtLeast(0)
    val nearDurationCap = uiState.status == LiveSessionStatus.ACTIVE && remainingSeconds <= 60

    // Session controls are pinned to the bottom, so the whole page sits above the glass bar.
    Column(modifier = modifier.fillMaxSize().padding(bottom = LocalGlassBottomInset.current)) {
        // Translucent optical top header
        Surface(
            color = LocalOpticalSurfaceTokens.current.glassFill,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onExit,
                        modifier = Modifier.testTag("live_dialogue_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回情景列表"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "实时对话",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${uiState.selectedScenario.titleZh} · ${accent.shortLabel} ($voiceName)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        color = if (nearDurationCap || uiState.endedByDurationCap) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        shape = RoundedCornerShape(50),
                        border = opticalSpecularBorder(width = 0.8.dp),
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .testTag("live_dialogue_timer_badge")
                    ) {
                        Text(
                            text = "${formatLiveDuration(uiState.elapsedSeconds)} / ${formatLiveDuration(uiState.maxDurationSeconds)}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (nearDurationCap || uiState.endedByDurationCap) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }
        }

        // Scrollable session status, scenario picker, transcript bubbles, and post-session review
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Session status card
            item(key = "live_status_card") {
                LiveStatusCard(
                    status = uiState.status,
                    statusDetailZh = uiState.statusDetailZh,
                    connectedModelName = uiState.connectedModelName,
                    endedByDurationCap = uiState.endedByDurationCap,
                    usageSummaryZh = uiState.lastUsageSummaryZh
                )
            }

            // Scenario selector (interactive when idle/ended/error)
            if (scenarios.isNotEmpty()) {
                item(key = "live_scenario_selector") {
                    LiveScenarioSelectorCard(
                        scenarios = scenarios,
                        selectedScenario = uiState.selectedScenario,
                        enabled = !uiState.isBusy,
                        onSelectScenario = { viewModel.selectLiveScenario(it) }
                    )
                }
            }

            // Error notice
            if (!uiState.errorMessage.isNullOrBlank()) {
                item(key = "live_error_banner") {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("live_dialogue_error_banner")
                    ) {
                        Text(
                            text = uiState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            // Transcript bubbles or helpful empty-state hints
            if (uiState.transcript.isNotEmpty()) {
                item(key = "live_transcript_header") {
                    Text(
                        text = "对话转写",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(uiState.transcript, key = { it.id }) { entry ->
                    LiveTranscriptBubble(entry = entry)
                }
            } else if (uiState.status == LiveSessionStatus.ACTIVE) {
                item(key = "live_active_empty_hint") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "已接通，直接开口说话即可",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "支持中英混说，随时可打断。如果对方返回实时转写，文字会自动显示在这里。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else if (uiState.status == LiveSessionStatus.IDLE) {
                item(key = "live_idle_hints") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "开始前提示",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "• 免提双向实时语音，模型会用简单英语交流、每轮只问一个问题。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (isGpt) "• GPT Live 最长 10 分钟。结束后可查看本次转写，不自动调用 Gemini 复盘。"
                                else "• Gemini Live 最长 10 分钟。结束后自动用 Gemini 复盘转写，复盘另计用量。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (uiState.selectedScenario.starterHints.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "开口参考",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                                uiState.selectedScenario.starterHints.forEach { hint ->
                                    Text(
                                        text = "• $hint",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Post-session review section
            if (uiState.status == LiveSessionStatus.ENDED && uiState.reviewState !is LiveReviewState.Idle) {
                item(key = "live_review_section") {
                    LiveReviewSection(
                        reviewState = uiState.reviewState,
                        onRetryReview = { viewModel.retryLiveDialogueReview() }
                    )
                }
            }

            item(key = "live_bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        // Bottom floating optical control dock (high-frequency start / end controls)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            OpticalGlassSurface(
                shape = RoundedCornerShape(24.dp),
                containerColor = LocalOpticalSurfaceTokens.current.dockFill,
                elevation = 8.dp,
                borderWidth = 0.9.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!hasMicPermission) {
                        MicPermissionCard(
                            onRequestPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                        )
                    } else {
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
                                    text = when (uiState.status) {
                                        LiveSessionStatus.IDLE -> "点击右侧按钮开始实时对话"
                                        LiveSessionStatus.CONNECTING -> "正在连接实时语音服务…"
                                        LiveSessionStatus.ACTIVE -> if (nearDurationCap) {
                                            "剩余约 ${remainingSeconds}s · 将在 10:00 自动结束"
                                        } else {
                                            if (isGpt) "实时对话中 · 点击结束" else "实时对话中 · 点击结束并生成复盘"
                                        }
                                        LiveSessionStatus.ENDED -> when (uiState.reviewState) {
                                            is LiveReviewState.Loading -> "正在生成复盘，开始新会话将取消等待"
                                            is LiveReviewState.Error -> "复盘未完成，可在转写下方重试"
                                            else -> "会话已结束 · 可随时再次开始"
                                        }
                                        LiveSessionStatus.ERROR -> uiState.statusDetailZh ?: "连接失败，可重试"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when {
                                        nearDurationCap -> MaterialTheme.colorScheme.error
                                        uiState.status == LiveSessionStatus.ACTIVE -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.testTag("live_dialogue_dock_status_text")
                                )
                                Text(
                                    text = "已用 ${formatLiveDuration(uiState.elapsedSeconds)} / ${formatLiveDuration(uiState.maxDurationSeconds)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            when (uiState.status) {
                                LiveSessionStatus.ACTIVE -> {
                                    Button(
                                        onClick = { viewModel.stopLiveDialogue() },
                                        shape = RoundedCornerShape(50),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError
                                        ),
                                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                                        modifier = Modifier.testTag("live_dialogue_end_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CallEnd,
                                            contentDescription = "结束实时对话",
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("结束")
                                    }
                                }

                                LiveSessionStatus.CONNECTING -> {
                                    Button(
                                        onClick = { viewModel.stopLiveDialogue() },
                                        shape = RoundedCornerShape(50),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                                        modifier = Modifier.testTag("live_dialogue_cancel_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "取消连接",
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("取消")
                                    }
                                }

                                LiveSessionStatus.IDLE,
                                LiveSessionStatus.ENDED,
                                LiveSessionStatus.ERROR -> {
                                    Button(
                                        onClick = { viewModel.startLiveDialogue() },
                                        shape = RoundedCornerShape(50),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                                        modifier = Modifier.testTag("live_dialogue_start_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Mic,
                                            contentDescription = "开始实时对话",
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            when (uiState.status) {
                                                LiveSessionStatus.ENDED -> "再次开始"
                                                LiveSessionStatus.ERROR -> "重试"
                                                else -> "开始对话"
                                            }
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

@Composable
private fun LiveStatusCard(
    status: LiveSessionStatus,
    statusDetailZh: String?,
    connectedModelName: String?,
    endedByDurationCap: Boolean,
    usageSummaryZh: String?
) {
    val statusLabel = when (status) {
        LiveSessionStatus.IDLE -> "未开始"
        LiveSessionStatus.CONNECTING -> "连接中"
        LiveSessionStatus.ACTIVE -> "对话中"
        LiveSessionStatus.ENDED -> "已结束"
        LiveSessionStatus.ERROR -> "出错"
    }
    val dotColor = when (status) {
        LiveSessionStatus.IDLE -> MaterialTheme.colorScheme.outline
        LiveSessionStatus.CONNECTING -> MaterialTheme.colorScheme.secondary
        LiveSessionStatus.ACTIVE -> MaterialTheme.colorScheme.primary
        LiveSessionStatus.ENDED -> MaterialTheme.colorScheme.tertiary
        LiveSessionStatus.ERROR -> MaterialTheme.colorScheme.error
    }

    OpticalFolioCard(
        shape = MaterialTheme.shapes.large,
        elevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_dialogue_status_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (status == LiveSessionStatus.CONNECTING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = dotColor
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("live_dialogue_status_label")
                    )
                }

                if (!connectedModelName.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = connectedModelName,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                                .testTag("live_dialogue_model_badge")
                        )
                    }
                }
            }

            if (!statusDetailZh.isNullOrBlank()) {
                Text(
                    text = statusDetailZh,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (endedByDurationCap) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            if (!usageSummaryZh.isNullOrBlank()) {
                Text(
                    text = usageSummaryZh,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

@Composable
private fun LiveScenarioSelectorCard(
    scenarios: List<DialogueScenario>,
    selectedScenario: DialogueScenario,
    enabled: Boolean,
    onSelectScenario: (DialogueScenario) -> Unit
) {
    OpticalFolioCard(
        shape = MaterialTheme.shapes.medium,
        elevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (enabled) "选择对话情景" else "当前情景",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(horizontal = 14.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(scenarios, key = { it.id }) { scenario ->
                    val selected = scenario.id == selectedScenario.id
                    Surface(
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = 0.85.dp,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(enabled = enabled) { onSelectScenario(scenario) }
                            .testTag("live_scenario_chip_${scenario.id}")
                    ) {
                        Text(
                            text = scenario.titleZh,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
            if (selectedScenario.subtitleZh.isNotBlank()) {
                Text(
                    text = selectedScenario.subtitleZh,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp)
                )
            }
        }
    }
}

@Composable
private fun LiveTranscriptBubble(entry: LiveTranscriptEntry) {
    if (entry.speaker == LiveSpeaker.MODEL) {
        OpticalFolioCard(
            shape = RoundedCornerShape(
                topStart = 6.dp,
                topEnd = 20.dp,
                bottomStart = 20.dp,
                bottomEnd = 20.dp
            ),
            elevation = 2.dp,
            modifier = Modifier.fillMaxWidth(0.90f)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "搭档",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
                Text(
                    text = entry.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                shape = RoundedCornerShape(
                    topStart = 20.dp,
                    topEnd = 6.dp,
                    bottomStart = 20.dp,
                    bottomEnd = 20.dp
                ),
                border = opticalSpecularBorder(
                    width = 0.85.dp,
                    accentHighlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                ),
                modifier = Modifier.fillMaxWidth(0.88f)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "我",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                    )
                    Text(
                        text = entry.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveReviewSection(
    reviewState: LiveReviewState,
    onRetryReview: () -> Unit
) {
    when (reviewState) {
        is LiveReviewState.Idle -> Unit

        is LiveReviewState.Loading -> {
            OpticalFolioCard(
                shape = MaterialTheme.shapes.large,
                elevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_review_loading")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "正在基于本次转写生成逐句复盘…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        is LiveReviewState.Skipped -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_review_skipped")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "未生成逐句复盘",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = reviewState.reasonZh,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        is LiveReviewState.Error -> {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_review_error")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = reviewState.messageZh,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    TextButton(onClick = onRetryReview) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "重试复盘",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("重试复盘")
                    }
                }
            }
        }

        is LiveReviewState.Ready -> {
            OpticalFolioCard(
                shape = MaterialTheme.shapes.large,
                elevation = 3.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_review_ready")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "逐句复盘",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "本次对话复盘",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (reviewState.summaryZh.isNotBlank()) {
                        Text(
                            text = reviewState.summaryZh,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (reviewState.items.isEmpty()) {
                        Text(
                            text = "这次表达整体很自然，暂无需要重点纠正的句子。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        reviewState.items.forEachIndexed { index, item ->
                            LiveReviewItemCard(index = index + 1, item = item)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveReviewItemCard(
    index: Int,
    item: LiveReviewItem
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "#$index 原句",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
            Text(
                text = item.originalSentence,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (item.issueZh.isNotBlank()) {
                Text(
                    text = "问题：${item.issueZh}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (item.naturalExpression.isNotBlank()) {
                Text(
                    text = "更自然的说法",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = item.naturalExpression,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
internal fun LiveScreenAwake(busy: Boolean) {
    if (!busy) return
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.lifecycle.compose.LifecycleResumeEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onPauseOrDispose { view.keepScreenOn = previous }
    }
}
