package im.kaiye.vocalab.ui.screens

import im.kaiye.vocalab.ui.components.LocalGlassBottomInset
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.data.ai.isLiveRouteSupported
import im.kaiye.vocalab.data.model.CurriculumCatalog
import im.kaiye.vocalab.data.model.DialogueScenario
import im.kaiye.vocalab.data.model.DialogueTurn
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.components.LiveWaveformBars
import im.kaiye.vocalab.ui.components.MicPermissionCard
import im.kaiye.vocalab.ui.components.recordingCountdownLabel
import im.kaiye.vocalab.ui.components.recordingCountdownSecondsRemaining
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalOpticalSurfaceTokens
import im.kaiye.vocalab.ui.theme.LocalSemanticScoreColors
import im.kaiye.vocalab.ui.theme.OpticalFolioCard
import im.kaiye.vocalab.ui.theme.OpticalGlassSurface
import im.kaiye.vocalab.ui.theme.opticalSpecularBorder
import im.kaiye.vocalab.ui.theme.tactilePressScale

@Composable
fun DialogueCoachScreen(
    viewModel: VocaLabViewModel,
    modifier: Modifier = Modifier
) {
    val activeScenario by viewModel.activeScenario.collectAsStateWithLifecycle()
    val showLiveDialogue by viewModel.showLiveDialogue.collectAsStateWithLifecycle()
    val apiConnectionState by viewModel.apiConnectionState.collectAsStateWithLifecycle()

    if (showLiveDialogue) {
        BackHandler {
            viewModel.closeLiveDialogue()
        }
        LiveDialogueScreen(
            viewModel = viewModel,
            onExit = { viewModel.closeLiveDialogue() },
            modifier = modifier
        )
    } else if (activeScenario == null) {
        ScenarioPickerView(
            isFirebaseRoute = isLiveRouteSupported(apiConnectionState.routeMode),
            onOpenLiveDialogue = { viewModel.openLiveDialogue() },
            onSelectScenario = { viewModel.startScenario(it) },
            modifier = modifier
        )
    } else {
        BackHandler {
            viewModel.exitScenario()
        }
        ActiveDialogueView(
            scenario = activeScenario!!,
            viewModel = viewModel,
            onExit = { viewModel.exitScenario() },
            modifier = modifier
        )
    }
}

@Composable
private fun ScenarioPickerView(
    isFirebaseRoute: Boolean,
    onOpenLiveDialogue: () -> Unit,
    onSelectScenario: (DialogueScenario) -> Unit,
    modifier: Modifier = Modifier
) {
    val groupedScenarios = remember(CurriculumCatalog.scenarios) {
        CurriculumCatalog.scenarios
            .groupBy { it.difficultyLabel.trim() }
            .entries
            .toList()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 12.dp + LocalGlassBottomInset.current
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "live_dialogue_entry_card") {
            val liveInteractionSource = remember { MutableInteractionSource() }
            OpticalFolioCard(
                shape = MaterialTheme.shapes.large,
                elevation = 4.dp,
                accentRim = if (isFirebaseRoute) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
                } else {
                    null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .tactilePressScale(liveInteractionSource, pressedScale = 0.98f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .clickable(
                            interactionSource = liveInteractionSource,
                            indication = androidx.compose.material3.ripple()
                        ) { onOpenLiveDialogue() }
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                        .testTag("live_dialogue_entry_card"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = if (isFirebaseRoute) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        shape = CircleShape,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "实时对话",
                                tint = if (isFirebaseRoute) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "实时对话",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                color = if (isFirebaseRoute) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = if (isFirebaseRoute) "Live" else "仅 Firebase 路线",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isFirebaseRoute) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = if (isFirebaseRoute) {
                                "低延迟实时双向语音对话，支持中英混说与结束后逐句复盘"
                            } else {
                                "实时对话暂只支持 Firebase 路线（点击查看切换提示）"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "进入实时对话",
                        tint = if (isFirebaseRoute) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        groupedScenarios.forEachIndexed { groupIndex, (category, scenarios) ->
            if (category.isNotEmpty()) {
                item(key = "scenario_group_header_$category") {
                    Text(
                        text = category,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                top = if (groupIndex == 0) 2.dp else 10.dp,
                                bottom = 2.dp
                            )
                            .testTag("scenario_group_header_$category")
                    )
                }
            }

            items(scenarios, key = { it.id }) { scenario ->
                val interactionSource = remember { MutableInteractionSource() }
                OpticalFolioCard(
                    shape = MaterialTheme.shapes.large,
                    elevation = 3.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactilePressScale(interactionSource, pressedScale = 0.98f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = androidx.compose.material3.ripple()
                            ) { onSelectScenario(scenario) }
                            .padding(horizontal = 20.dp, vertical = 18.dp)
                            .testTag("scenario_card_${scenario.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = scenario.titleZh,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (scenario.subtitleZh.isNotBlank()) {
                                Text(
                                    text = scenario.subtitleZh,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "进入 ${scenario.titleZh}",
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun ActiveDialogueView(
    scenario: DialogueScenario,
    viewModel: VocaLabViewModel,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reviewTurn by viewModel.reviewTurn.collectAsStateWithLifecycle()
    val reviewIds by viewModel.reviewIds.collectAsStateWithLifecycle()
    val turns by viewModel.dialogueTurns.collectAsStateWithLifecycle()
    val isRecording by viewModel.dialogueRecordingActive.collectAsStateWithLifecycle()
    val isProcessing by viewModel.dialogueProcessing.collectAsStateWithLifecycle()
    val errorMsg by viewModel.dialogueError.collectAsStateWithLifecycle()
    val amplitude by viewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val recordingSec by viewModel.recordingSeconds.collectAsStateWithLifecycle()
    val recordingMaxSec by viewModel.recordingMaxSeconds.collectAsStateWithLifecycle()
    val turnRetryAvailable by viewModel.dialogueTurnRetryAvailable.collectAsStateWithLifecycle()
    val playingKey by viewModel.playingAudioKey.collectAsStateWithLifecycle()
    val ttsLoadingKey by viewModel.ttsLoadingKey.collectAsStateWithLifecycle()
    val recordedTurnIds by viewModel.recordedTurnIds.collectAsStateWithLifecycle()
    val seedPhraseText by viewModel.dialogueSeedPhraseText.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var showTranslations by remember { mutableStateOf(true) }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            viewModel.toggleDialogueRecording()
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(turns.size) {
        if (turns.isNotEmpty()) {
            listState.animateScrollToItem(turns.lastIndex)
        }
    }

    // The composer is pinned to the bottom, so the whole page sits above the glass bar.
    Column(modifier = modifier.fillMaxSize().padding(bottom = LocalGlassBottomInset.current)) {
        // Translucent optical scenario header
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
                        modifier = Modifier.testTag("dialogue_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回情景列表"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = scenario.titleZh,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = scenario.subtitleZh,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { showTranslations = !showTranslations },
                        modifier = Modifier.testTag("toggle_translation_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Translate,
                            contentDescription = if (showTranslations) "隐藏中文翻译" else "显示中文翻译",
                            tint = if (showTranslations) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            }
                        )
                    }
                }
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }
        }

        // Chat Feed
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!seedPhraseText.isNullOrBlank()) {
                item(key = "dialogue_seed_phrase_card") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialogue_seed_phrase_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "本场主题原句",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = seedPhraseText.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (isProcessing && turns.isEmpty()) {
                item(key = "dialogue_opening_loading") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth(0.90f)
                            .testTag("dialogue_opening_loading")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "搭档正在围绕刚练的句子准备开场提问…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            items(turns, key = { it.id }) { turn ->
                if (turn.speaker == "coach") {
                    CoachBubble(
                        turn = turn,
                        showTranslation = showTranslations,
                        isPlaying = playingKey == turn.id,
                        isLoadingTts = ttsLoadingKey == turn.id,
                        onPlay = {
                            if (!isRecording) viewModel.playSpeech(
                                audioKey = turn.id,
                                text = turn.englishText,
                                label = scenario.titleZh
                            )
                        }
                    )
                } else {
                    UserTurnBubble(
                        turn = turn,
                        hasRecording = turn.id in recordedTurnIds,
                        isPlayingRecording = playingKey == "user_turn_${turn.id}",
                        canReview = hasMicPermission && !isProcessing && (!isRecording || reviewTurn == turn.id),
                        recordingReview = isRecording && reviewTurn == turn.id,
                        hasReview = turn.id in reviewIds,
                        playingReview = playingKey == "review_turn_${turn.id}",
                        onRetake = { viewModel.toggleDialogueRecording(turn.id) },
                        onPlayReview = { viewModel.playUserDialogueRecording(turn.id, review = true) },
                        onReplaySelf = { viewModel.playUserDialogueRecording(turn.id) },
                        onPlayAlternative = { alt ->
                            viewModel.playSpeech(
                                audioKey = "alt_${turn.id}",
                                text = alt,
                                label = "地道表达"
                            )
                        }
                    )
                }
            }

            if (turns.size == 1 && scenario.starterHints.isNotEmpty()) {
                item {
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
                                text = "开口参考",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                            scenario.starterHints.forEach { hint ->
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

            if (errorMsg != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialogue_error_bar")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = errorMsg.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            if (turnRetryAvailable) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "本轮录音已保留，可直接重新提交，无需重说",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = { viewModel.retryDialogueTurn() },
                                        enabled = !isProcessing && !isRecording,
                                        modifier = Modifier.testTag("dialogue_retry_submit_button")
                                    ) {
                                        Text("重新提交")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Floating Optical Voice Dock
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
                        if (isRecording) {
                            LiveWaveformBars(
                                amplitude = amplitude,
                                isRecording = isRecording,
                                barHeight = 26.dp
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = when {
                                    isProcessing && turns.isEmpty() -> "正在围绕刚练的句子生成开场提问…"
                                    isProcessing -> "搭档正在回复…"
                                    isRecording && recordingSec >= recordingMaxSec -> if (reviewTurn == null) "已到时长上限 · 点击发送" else "已到时长上限 · 点击保存重说"
                                    isRecording && reviewTurn != null -> "就地重说中 · 点击保存到本轮"
                                    isRecording -> recordingCountdownLabel(
                                        elapsedSec = recordingSec,
                                        maxSec = recordingMaxSec,
                                        actionZh = "停止采集"
                                    )?.let { countdown ->
                                        "录音中 ${"%.1f".format(recordingSec)}s · $countdown"
                                    } ?: "录音中 ${"%.1f".format(recordingSec)}s · 点击发送"
                                    else -> "点击录音，中英都可以；再次点击发送"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    isRecording && recordingCountdownSecondsRemaining(
                                        recordingSec,
                                        recordingMaxSec
                                    ) != null -> MaterialTheme.colorScheme.error
                                    isRecording -> MaterialTheme.colorScheme.tertiary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("dialogue_recording_status_text")
                            )

                            Button(
                                onClick = { viewModel.toggleDialogueRecording(reviewTurn) },
                                enabled = !isProcessing,
                                shape = CircleShape,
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
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier
                                    .size(52.dp)
                                    .testTag("dialogue_record_button")
                            ) {
                                if (isProcessing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                        contentDescription = if (isRecording && reviewTurn != null) "保存本地重说" else if (isRecording) "停止录音并发送" else "开始语音回复",
                                        modifier = Modifier.size(24.dp)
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

@Composable
private fun CoachBubble(
    turn: DialogueTurn,
    showTranslation: Boolean,
    isPlaying: Boolean,
    isLoadingTts: Boolean,
    onPlay: () -> Unit
) {
    OpticalFolioCard(
        shape = RoundedCornerShape(
            topStart = 6.dp,
            topEnd = 20.dp,
            bottomStart = 20.dp,
            bottomEnd = 20.dp
        ),
        elevation = 3.dp,
        modifier = Modifier.fillMaxWidth(0.90f)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "搭档",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
                IconButton(
                    onClick = onPlay,
                    enabled = !isLoadingTts,
                    modifier = Modifier.size(32.dp)
                ) {
                    if (isLoadingTts) {
                        CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = if (isPlaying) {
                                Icons.Rounded.Stop
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = "朗读对话内容",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = turn.englishText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (showTranslation && turn.chineseHint.isNotBlank()) {
                Text(
                    text = turn.chineseHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun UserTurnBubble(
    turn: DialogueTurn,
    hasRecording: Boolean,
    isPlayingRecording: Boolean,
    canReview: Boolean,
    recordingReview: Boolean,
    hasReview: Boolean,
    playingReview: Boolean,
    onRetake: () -> Unit,
    onPlayReview: () -> Unit,
    onReplaySelf: () -> Unit,
    onPlayAlternative: (String) -> Unit
) {
    var expanded by rememberSaveable(turn.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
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
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(turn.englishText, style = MaterialTheme.typography.bodyLarge)
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "收起复盘" else "复盘这一句")
                }
                if (expanded) {
                    if (hasRecording) TextButton(onClick = onReplaySelf, enabled = canReview && !recordingReview) {
                        Text(if (isPlayingRecording) "停止原声" else "听我的原声")
                    }
                    if (turn.naturalAlternative.isNotBlank()) {
                        Text(turn.naturalAlternative)
                        TextButton(onClick = { onPlayAlternative(turn.naturalAlternative) }, enabled = canReview && !recordingReview) { Text("听自然表达") }
                    }
                    if (turn.pronunciationTip.isNotBlank()) Text(turn.pronunciationTip)
                    turn.accentScore?.let { Text("口音 $it", style = MaterialTheme.typography.labelSmall) }
                    if (turn.usageLabel.isNotBlank()) Text(turn.usageLabel, style = MaterialTheme.typography.labelSmall)
                    TextButton(onClick = onRetake, enabled = canReview) {
                        Text(if (recordingReview) "结束并保存重说" else "就地重说（仅本地）")
                    }
                    if (hasReview) TextButton(onClick = onPlayReview, enabled = canReview && !recordingReview) {
                        Text(if (playingReview) "停止重说回放" else "听这次重说")
                    }
                }
            }
        }
    }
}
