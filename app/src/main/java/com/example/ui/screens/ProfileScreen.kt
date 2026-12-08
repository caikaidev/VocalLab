package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.DEFAULT_MONTHLY_COST_CAP_USD
import com.example.core.VocabularyEntry
import com.example.core.exceedsAccountHardCapHint
import com.example.core.formatUsdCap
import com.example.core.formatUsdSpent
import com.example.core.parseMonthlyCostCapInput
import com.example.data.audio.DEFAULT_TTS_CACHE_MAX_BYTES
import com.example.data.audio.formatCacheSize
import com.example.data.model.AccentType
import com.example.data.model.PracticeSession
import com.example.data.model.TtsEngineMode
import com.example.ui.SyncState
import com.example.ui.VocaLabViewModel
import com.example.ui.sessionAudioPlaybackKey
import com.example.ui.vocabularyAudioKey
import com.example.ui.components.AnimatedScoreRing
import com.example.ui.components.ApiChannelStatusCard
import com.example.ui.components.ApiKeyBindingBottomSheet
import com.example.ui.components.ArchiveStatsSection
import com.example.ui.components.DimensionScoreBar
import com.example.ui.components.TYPING_MODE
import com.example.ui.components.TodayReviewSection
import com.example.ui.components.colorFor
import com.example.ui.components.computeWordMastery
import com.example.ui.components.containerColorFor
import com.example.ui.components.scoreBand
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticScoreColors
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    userDisplayName: String,
    userEmail: String,
    viewModel: VocaLabViewModel,
    onOpenQuotaLedger: () -> Unit,
    onOpenVocabularyBook: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val apiConnection by viewModel.apiConnectionState.collectAsStateWithLifecycle()
    val keyTestState by viewModel.apiKeyTestState.collectAsStateWithLifecycle()
    val playingKey by viewModel.playingAudioKey.collectAsStateWithLifecycle()
    val ttsLoadingKey by viewModel.ttsLoadingKey.collectAsStateWithLifecycle()
    val syncSaveError by viewModel.syncSaveError.collectAsStateWithLifecycle()
    val syncRetrying by viewModel.syncRetrying.collectAsStateWithLifecycle()
    val todayReviewItems by viewModel.todayReviewItems.collectAsStateWithLifecycle()
    val archiveStats by viewModel.archiveStats.collectAsStateWithLifecycle()
    val vocabularyEntries by viewModel.vocabularyEntries.collectAsStateWithLifecycle()
    val audioCacheSizeBytes by viewModel.ttsAudioCacheSizeBytes.collectAsStateWithLifecycle()
    val usageSummary by viewModel.usageSummary.collectAsStateWithLifecycle()
    val monthlyCostCapUsd by viewModel.monthlyCostCapUsd.collectAsStateWithLifecycle()
    val openCostCapEditorRequest by viewModel.openCostCapEditorRequest.collectAsStateWithLifecycle()
    val sessions = (sessionsState as? SyncState.Ready)?.data.orEmpty()
    val syncErrorMessage = syncSaveError ?: (sessionsState as? SyncState.Error)?.message

    var showKeyBindingSheet by remember { mutableStateOf(false) }
    var showCostCapDialog by remember { mutableStateOf(false) }
    var selectedSession by remember { mutableStateOf<PracticeSession?>(null) }
    var settingsExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(openCostCapEditorRequest) {
        if (openCostCapEditorRequest > 0) {
            settingsExpanded = true
            showCostCapDialog = true
        }
    }

    if (showCostCapDialog) {
        MonthlyCostCapDialog(
            monthSpentUsd = usageSummary.monthCostUsd,
            currentCapUsd = monthlyCostCapUsd,
            onDismiss = { showCostCapDialog = false },
            onSave = { newCapUsd ->
                viewModel.updateMonthlyCostCapUsd(newCapUsd)
                showCostCapDialog = false
            }
        )
    }

    if (showKeyBindingSheet) {
        ApiKeyBindingBottomSheet(
            connectionState = apiConnection,
            testState = keyTestState,
            onDismiss = {
                showKeyBindingSheet = false
                viewModel.resetApiKeyTestState()
            },
            onSelectRouteMode = { viewModel.selectAiRouteMode(it) },
            onSaveInAppKey = { viewModel.saveInAppApiKey(it) },
            onClearInAppKey = { viewModel.clearInAppApiKey() },
            onVerifyKey = { viewModel.verifyApiKey(it) }
        )
    }

    selectedSession?.let { session ->
        val hasLocalAudio = remember(session.id, session.mode) {
            session.mode == "ACCENT" && viewModel.hasSessionAudio(session.id)
        }
        val playbackKey = sessionAudioPlaybackKey(session.id)
        DisposableEffect(session.id) {
            onDispose {
                viewModel.stopSessionAudioPlayback(session.id)
            }
        }
        PracticeSessionDetailBottomSheet(
            session = session,
            hasLocalAudio = hasLocalAudio,
            isPlayingAudio = playingKey == playbackKey,
            onTogglePlayAudio = { viewModel.playSessionAudio(session.id) },
            onDismiss = {
                viewModel.stopSessionAudioPlayback(session.id)
                selectedSession = null
            }
        )
    }

    val wordMastery = remember(sessions) {
        computeWordMastery(sessions)
    }
    val weakWordBank = remember(wordMastery) {
        wordMastery.activeWeakWords
            .take(12)
            .map { it.word }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Silent on sync success; show a single-line retry hint only when sync fails and affects saving
        if (syncErrorMessage != null) {
            item(key = "profile_sync_retry_bar") {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_sync_retry_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = "云端同步失败",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = syncErrorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { viewModel.retryCloudSync() },
                            enabled = !syncRetrying,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.testTag("profile_sync_retry_button")
                        ) {
                            Text(
                                text = if (syncRetrying) "重试中…" else "重试",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }

        // 2. Today Review Recommendations (T27) — review-first priority; hidden when empty
        if (todayReviewItems.isNotEmpty()) {
            item(key = "review_today_recommendations") {
                TodayReviewSection(
                    items = todayReviewItems,
                    onStartPractice = { viewModel.startReviewPractice(it) },
                    compact = false
                )
            }
        }

        // 2.5 Archive Statistics (T11) — secondary tier, derived from ACCENT sessions only
        item(key = "review_archive_stats") {
            ArchiveStatsSection(
                stats = archiveStats,
                onOpenSessionDetail = { session -> selectedSession = session }
            )
        }

        // 2.8 Vocabulary Book Section (T43) — dedicated section, strictly separated from WordMastery
        item(key = "review_vocabulary_book") {
            VocabularyBookSectionCard(
                entries = vocabularyEntries,
                playingKey = playingKey,
                ttsLoadingKey = ttsLoadingKey,
                onPlayEntry = { entry -> viewModel.playVocabularyWord(entry) },
                onOpenAll = onOpenVocabularyBook
            )
        }

        // 3. Weak Words Pronunciation Bank
        if (wordMastery.hasData) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (weakWordBank.isNotEmpty()) {
                                "高频待精练词汇（点击听发音）"
                            } else {
                                "高频待精练词汇"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "已毕业 ${wordMastery.graduatedCount} 词 · 当前薄弱 ${wordMastery.activeWeakCount} 词",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("profile_word_mastery_summary")
                        )
                        if (weakWordBank.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                weakWordBank.forEach { word ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                viewModel.playSpeech(
                                                    audioKey = "weak_$word",
                                                    text = word,
                                                    label = "薄弱词 · $word"
                                                )
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = word,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                                contentDescription = "听 $word 发音",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(15.dp)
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

        // 3.5 AI Studio Key Quick-Binding
        item {
            ApiChannelStatusCard(
                connectionState = apiConnection,
                onOpenBindingSheet = { showKeyBindingSheet = true }
            )
        }

        // 4. Audio & Accent Preferences Card
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "语音引擎与口音偏好",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "默认基准口音",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            AccentType.entries.forEachIndexed { idx, accent ->
                                SegmentedButton(
                                    selected = settings.accentEnum == accent,
                                    onClick = { viewModel.switchAccent(accent) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = AccentType.entries.size
                                    )
                                ) {
                                    Text(accent.labelZh, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "示范朗读引擎",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tts_engine_toggle_row")
                        ) {
                            TtsEngineMode.entries.forEachIndexed { idx, engine ->
                                SegmentedButton(
                                    selected = settings.ttsEngineEnum == engine,
                                    onClick = { viewModel.switchTtsEngine(engine) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = TtsEngineMode.entries.size
                                    )
                                ) {
                                    Text(
                                        text = if (engine == TtsEngineMode.GEMINI_TTS) "Gemini TTS" else "系统朗读(省流)",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Gemini 3.1 Flash TTS 音色最自然且支持缓存复用；切换系统本地朗读可实现零朗读 Token 消耗。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 4.5 Collapsible Settings Section (Account & Cloud Sync)
        item(key = "profile_settings_section") {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { settingsExpanded = !settingsExpanded }
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                            .testTag("profile_settings_entry"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "设置",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "设置",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "账号、额度、音频缓存与云端同步",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (settingsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (settingsExpanded) "收起设置" else "展开设置",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    AnimatedVisibility(visible = settingsExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_settings_content")
                        ) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                val isCostCapReached = usageSummary.monthCostUsd >= monthlyCostCapUsd
                                Surface(
                                    onClick = { showCostCapDialog = true },
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = MaterialTheme.shapes.medium,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isCostCapReached) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("profile_monthly_cost_cap_entry")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isCostCapReached) {
                                                        MaterialTheme.colorScheme.errorContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.primaryContainer
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AttachMoney,
                                                contentDescription = "月度费用上限",
                                                tint = if (isCostCapReached) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                },
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "月度费用上限",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "当月已用 ${formatUsdSpent(usageSummary.monthCostUsd)} / 上限 ${formatUsdCap(monthlyCostCapUsd)}" +
                                                    if (isCostCapReached) "（已达上限）" else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isCostCapReached) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.testTag("profile_monthly_cost_cap_summary")
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = "调整月度费用上限",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Surface(
                                    onClick = onOpenQuotaLedger,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = MaterialTheme.shapes.medium,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("profile_quota_ledger_entry")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AccountBalanceWallet,
                                                contentDescription = "额度与费用明细",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "额度与费用明细",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "查看 API Token 消耗、月度预算与计费单价",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = "打开额度与费用明细",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = MaterialTheme.shapes.medium,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("profile_audio_cache_section")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.secondaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "音频缓存",
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = "离线音频缓存",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "当前占用 ${formatCacheSize(audioCacheSizeBytes)} / ${formatCacheSize(DEFAULT_TTS_CACHE_MAX_BYTES)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.testTag("profile_audio_cache_usage")
                                            )
                                        }
                                        TextButton(
                                            onClick = { viewModel.clearTtsAudioCache() },
                                            enabled = audioCacheSizeBytes > 0L,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            modifier = Modifier.testTag("profile_clear_audio_cache_button")
                                        ) {
                                            Text("清除音频缓存")
                                        }
                                    }
                                }

                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = "用户头像",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = userDisplayName.ifBlank { "VocaLab 学习者" },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (userEmail.isNotBlank()) {
                                            Text(
                                                text = userEmail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (syncErrorMessage != null) {
                                                Icons.Rounded.CloudOff
                                            } else {
                                                Icons.Rounded.CloudDone
                                            },
                                            contentDescription = if (syncErrorMessage != null) "云端同步异常" else "云端同步正常",
                                            tint = if (syncErrorMessage != null) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = syncErrorMessage ?: "云端同步正常",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (syncErrorMessage != null) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (syncErrorMessage != null) {
                                        TextButton(
                                            onClick = { viewModel.retryCloudSync() },
                                            enabled = !syncRetrying,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                        ) {
                                            Text(if (syncRetrying) "重试中…" else "重试")
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = onSignOut,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("sign_out_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                                        contentDescription = "退出登录",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("退出登录")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Recent Practice History
        item {
            Text(
                text = "云端练习记录",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        if (sessions.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "暂无练习历史，去「口音私教」或「情景对话」录制第一句英文吧。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(sessions, key = { it.id }) { session ->
                PracticeHistoryCard(
                    session = session,
                    onClick = { selectedSession = session },
                    onDelete = { viewModel.deleteSession(session.id) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

private fun formatSessionDate(createdAt: Timestamp?): String {
    val date = createdAt?.toDate()
    return if (date != null) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(date)
    } else {
        "刚刚"
    }
}

@Composable
private fun PracticeHistoryCard(
    session: PracticeSession,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = LocalSemanticScoreColors.current
    val band = scoreBand(session.overallScore)
    val bg = semantic.containerColorFor(band.tier)
    val fg = semantic.colorFor(band.tier)
    val dateLabel = remember(session.createdAt) { formatSessionDate(session.createdAt) }

    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("practice_history_card_${session.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = bg,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "${session.overallScore}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = fg
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = session.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        color = if (session.mode == TYPING_MODE) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        val badgeText = when (session.mode) {
                            TYPING_MODE -> "打字"
                            "DIALOGUE" -> "对话 · ${session.accent}"
                            else -> "跟读 · ${session.accent}"
                        }
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (session.mode == TYPING_MODE) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (session.summaryFeedback.isNotBlank()) {
                    Text(
                        text = session.summaryFeedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("practice_history_delete_${session.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "删除历史记录",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PracticeSessionDetailBottomSheet(
    session: PracticeSession,
    hasLocalAudio: Boolean,
    isPlayingAudio: Boolean,
    onTogglePlayAudio: () -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = LocalSemanticScoreColors.current
    val isTypingSession = session.mode == TYPING_MODE
    val overallBand = scoreBand(session.overallScore)
    val dateLabel = remember(session.createdAt) { formatSessionDate(session.createdAt) }
    val modeLabel = when (session.mode) {
        TYPING_MODE -> "打字练习"
        "DIALOGUE" -> "情景对话"
        else -> "口音跟读"
    }
    val accentLabel = remember(session.accent) {
        AccentType.entries.firstOrNull { it.code == session.accent }?.shortLabel
            ?: session.accent.ifBlank { AccentType.US.code }
    }
    val cleanWeakWords = remember(session.weakWords) {
        session.weakWords.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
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
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp)
                .testTag("practice_session_detail_sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Header: title + mode/accent tags + timestamp
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = session.title.ifBlank { "练习详情" },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = modeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (!isTypingSession) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = accentLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            // 2. Score summary: Typing result card vs Pronunciation score ring + 4 dimensions
            if (isTypingSession) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("typing_session_detail_summary")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "拼句与填空结果",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = session.summaryFeedback.ifBlank { "打字练习已完成" },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Surface(
                            color = semantic.containerColorFor(overallBand.tier),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "${session.overallScore} / 100",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = semantic.colorFor(overallBand.tier),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            AnimatedScoreRing(score = session.overallScore)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DimensionScoreBar(label = "音素准确", score = session.accuracyScore)
                                DimensionScoreBar(label = "语流连贯", score = session.fluencyScore)
                                DimensionScoreBar(label = "语调自然", score = session.intonationScore)
                                DimensionScoreBar(label = "重音节奏", score = session.rhythmScore)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = semantic.containerColorFor(overallBand.tier),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = overallBand.labelZh,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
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
            }

            // 2.5 Local recording playback (ACCENT sessions with saved WAV only)
            if (hasLocalAudio) {
                FilledTonalButton(
                    onClick = onTogglePlayAudio,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("history_replay_audio_button")
                ) {
                    Icon(
                        imageVector = if (isPlayingAudio) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlayingAudio) "停止回放" else "回放当时的录音",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isPlayingAudio) "停止回放" else "回放当时的录音",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            // 3. Complete summary feedback (shown for pronunciation/dialogue; typing already shows it above)
            if (!isTypingSession && session.summaryFeedback.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "综合点评",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = session.summaryFeedback,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            // 4. Target text & transcript
            if (session.targetText.isNotBlank() || session.transcript.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (session.targetText.isNotBlank()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "原句",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                                Text(
                                    text = session.targetText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        if (session.targetText.isNotBlank() && session.transcript.isNotBlank()) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                        if (session.transcript.isNotBlank()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (isTypingSession) "拼句作答" else "识别转写",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                                Text(
                                    text = if (isTypingSession) session.transcript else "“${session.transcript}”",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // 5. Weak words chips (omitted when empty)
            if (cleanWeakWords.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isTypingSession) "答错词汇" else "薄弱词",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        cleanWeakWords.forEach { word ->
                            Surface(
                                color = semantic.needsWorkContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = word,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = semantic.needsWork,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthlyCostCapDialog(
    monthSpentUsd: Double,
    currentCapUsd: Double,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    val initialText = remember(currentCapUsd) {
        val asLong = currentCapUsd.toLong()
        if (currentCapUsd == asLong.toDouble()) asLong.toString() else currentCapUsd.toString()
    }
    var inputText by remember(currentCapUsd) { mutableStateOf(initialText) }
    val parsedCap = parseMonthlyCostCapInput(inputText)
    val isInvalid = parsedCap == null
    val showAccountHardCapWarning = parsedCap != null && exceedsAccountHardCapHint(parsedCap)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("月度费用上限") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "当月已用 ${formatUsdSpent(monthSpentUsd)} / 当前上限 ${formatUsdCap(currentCapUsd)}（按本地自然月汇总，跨月自动清零）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { raw ->
                        if (raw.count { it == '.' } <= 1 && raw.all { it.isDigit() || it == '.' }) {
                            inputText = raw.take(10)
                        }
                    },
                    label = { Text("月度上限 (USD)") },
                    prefix = { Text("$") },
                    singleLine = true,
                    isError = isInvalid,
                    supportingText = {
                        when {
                            isInvalid -> Text(
                                text = "请输入大于 0 的美元数值（默认 ${formatUsdCap(DEFAULT_MONTHLY_COST_CAP_USD)}）",
                                color = MaterialTheme.colorScheme.error
                            )
                            showAccountHardCapWarning -> Text(
                                text = "账号侧硬上限为 $10，超出部分会被账号拦截",
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("monthly_cost_cap_hard_limit_hint")
                            )
                            else -> Text(
                                text = "当月累计费用达到上限后将暂停全部 AI 生成，纯本地与已缓存内容不受影响"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("monthly_cost_cap_input")
                )
                if (parsedCap != DEFAULT_MONTHLY_COST_CAP_USD) {
                    TextButton(
                        onClick = { inputText = DEFAULT_MONTHLY_COST_CAP_USD.toLong().toString() },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.testTag("monthly_cost_cap_reset_default_button")
                    ) {
                        Text("恢复默认 ${formatUsdCap(DEFAULT_MONTHLY_COST_CAP_USD)}")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsedCap != null) {
                        onSave(parsedCap)
                    }
                },
                enabled = !isInvalid,
                modifier = Modifier.testTag("monthly_cost_cap_save_button")
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
        modifier = Modifier.testTag("monthly_cost_cap_dialog")
    )
}

@Composable
private fun VocabularyBookSectionCard(
    entries: List<VocabularyEntry>,
    playingKey: String?,
    ttsLoadingKey: String?,
    onPlayEntry: (VocabularyEntry) -> Unit,
    onOpenAll: () -> Unit
) {
    val previewEntries = remember(entries) { entries.take(3) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("profile_vocabulary_book_section")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenAll)
                    .testTag("profile_vocabulary_book_entry"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MenuBook,
                        contentDescription = "生词本",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "生词本",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "共 ${entries.size} 词",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("profile_vocabulary_book_count")
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "进入生词本",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (previewEntries.isEmpty()) {
                Text(
                    text = "在口音工坊点击句子中的任意单词查词时，可一键加入生词本。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    previewEntries.forEach { entry ->
                        val audioKey = vocabularyAudioKey(entry.word)
                        val isPlaying = playingKey == audioKey
                        val isLoading = ttsLoadingKey == audioKey
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable(enabled = !isLoading) { onPlayEntry(entry) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = entry.word,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (entry.ipa.isNotBlank()) {
                                            Text(
                                                text = entry.ipa,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily
                                                ),
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (entry.meaning.isNotBlank()) {
                                        Text(
                                            text = entry.meaning,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isPlaying) {
                                            Icons.Rounded.Stop
                                        } else {
                                            Icons.AutoMirrored.Rounded.VolumeUp
                                        },
                                        contentDescription = "听 ${entry.word} 发音",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                TextButton(
                    onClick = onOpenAll,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.testTag("profile_vocabulary_book_open_all_button")
                ) {
                    Text(
                        text = if (entries.size > previewEntries.size) {
                            "查看全部 ${entries.size} 个生词"
                        } else {
                            "管理生词本"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
