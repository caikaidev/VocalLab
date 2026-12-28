package im.kaiye.vocalab.ui.screens

import im.kaiye.vocalab.ui.components.LocalGlassBottomInset
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.core.VocabularyEntry
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.PracticeSession
import im.kaiye.vocalab.ui.SyncState
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.sessionAudioPlaybackKey
import im.kaiye.vocalab.ui.vocabularyAudioKey
import im.kaiye.vocalab.ui.components.AnimatedScoreRing
import im.kaiye.vocalab.ui.components.ArchiveStatsSection
import im.kaiye.vocalab.ui.components.BandTier
import im.kaiye.vocalab.ui.components.DimensionScoreBar
import im.kaiye.vocalab.ui.components.TYPING_MODE
import im.kaiye.vocalab.ui.components.TodayReviewSection
import im.kaiye.vocalab.ui.components.VOCABULARY_STUDY_BATCH_SIZE
import im.kaiye.vocalab.ui.components.hasLearnableVocabulary
import im.kaiye.vocalab.ui.components.colorFor
import im.kaiye.vocalab.ui.components.computeIntelligibility
import im.kaiye.vocalab.ui.components.containerColorFor
import im.kaiye.vocalab.ui.components.isCfTranscribeSession
import im.kaiye.vocalab.ui.components.isDailyPassageSession
import im.kaiye.vocalab.ui.components.isLocalShadowing
import im.kaiye.vocalab.ui.components.scoreBand
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalSemanticScoreColors
import im.kaiye.vocalab.ui.theme.OpticalFolioCard
import im.kaiye.vocalab.ui.theme.opticalSpecularBorder
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    viewModel: VocaLabViewModel,
    onOpenVocabularyBook: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val playingKey by viewModel.playingAudioKey.collectAsStateWithLifecycle()
    val ttsLoadingKey by viewModel.ttsLoadingKey.collectAsStateWithLifecycle()
    val syncSaveError by viewModel.syncSaveError.collectAsStateWithLifecycle()
    val syncRetrying by viewModel.syncRetrying.collectAsStateWithLifecycle()
    val todayReviewItems by viewModel.todayReviewItems.collectAsStateWithLifecycle()
    val archiveStats by viewModel.archiveStats.collectAsStateWithLifecycle()
    val vocabularyEntries by viewModel.vocabularyEntries.collectAsStateWithLifecycle()
    val wordMastery by viewModel.wordMasterySummary.collectAsStateWithLifecycle()
    val sessions = (sessionsState as? SyncState.Ready)?.data.orEmpty()
    val syncErrorMessage = syncSaveError ?: (sessionsState as? SyncState.Error)?.message

    var selectedSession by remember { mutableStateOf<PracticeSession?>(null) }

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

    val weakWordBank = remember(wordMastery) {
        wordMastery.activeWeakWords
            .take(12)
            .map { it.word }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 12.dp + LocalGlassBottomInset.current
        ),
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

        if (hasLearnableVocabulary(vocabularyEntries)) {
            item(key = "review_start_vocabulary_study") {
                FilledTonalButton(
                    onClick = viewModel::startVocabularyStudy,
                    modifier = Modifier.fillMaxWidth().testTag("review_start_vocabulary_study")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("学本组生词（最多 ${VOCABULARY_STUDY_BATCH_SIZE} 个）")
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
                OpticalFolioCard(
                    shape = MaterialTheme.shapes.large,
                    elevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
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
    val isCfSession = session.isCfTranscribeSession()
    val isDailyPassage = session.isDailyPassageSession()
    val localOnly = session.isLocalShadowing()
    val band = scoreBand(session.overallScore)
    val bg = when {
        localOnly -> MaterialTheme.colorScheme.surfaceVariant
        isDailyPassage -> MaterialTheme.colorScheme.primaryContainer
        else -> semantic.containerColorFor(band.tier)
    }
    val fg = when {
        localOnly -> MaterialTheme.colorScheme.onSurfaceVariant
        isDailyPassage -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> semantic.colorFor(band.tier)
    }
    val dateLabel = remember(session.createdAt) { formatSessionDate(session.createdAt) }

    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = opticalSpecularBorder(width = 0.85.dp),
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
                        text = if (localOnly) "—" else if (isCfSession || isDailyPassage) "${session.overallScore}%" else "${session.overallScore}",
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
                        color = when {
                            isDailyPassage -> MaterialTheme.colorScheme.primaryContainer
                            isCfSession -> MaterialTheme.colorScheme.tertiaryContainer
                            session.mode == TYPING_MODE -> MaterialTheme.colorScheme.secondaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainer
                        },
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        val badgeText = when {
                            isDailyPassage -> "每日精听"
                            localOnly -> "未评分"
                            isCfSession -> "CF 识别"
                            session.mode == TYPING_MODE -> "打字"
                            session.mode == "DIALOGUE" -> "对话 · ${session.accent}"
                            else -> "跟读 · ${session.accent}"
                        }
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                isDailyPassage -> MaterialTheme.colorScheme.onPrimaryContainer
                                isCfSession -> MaterialTheme.colorScheme.onTertiaryContainer
                                session.mode == TYPING_MODE -> MaterialTheme.colorScheme.onSecondaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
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
    val isCfSession = session.isCfTranscribeSession()
    val isDailyPassage = session.isDailyPassageSession()
    val localOnly = session.isLocalShadowing()
    val overallBand = scoreBand(session.overallScore)
    val dateLabel = remember(session.createdAt) { formatSessionDate(session.createdAt) }
    val modeLabel = when {
        isDailyPassage -> "每日精听 · 打卡"
        localOnly -> "本地跟读 · 未评分"
        isCfSession -> "临时模式 · CF 识别"
        session.mode == TYPING_MODE -> "打字练习"
        session.mode == "DIALOGUE" -> "情景对话"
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

            // 2. Score summary: Typing / CF transcribe / Pronunciation score ring + 4 dimensions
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
            } else if (isDailyPassage) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("daily_passage_session_detail_summary")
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
                                text = "每日精听验收打卡",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = session.summaryFeedback.ifBlank { "已完成每日精听打卡" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "${session.overallScore}%",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            } else if (localOnly) {
                Text("已完成本地跟读，不计入评分。录音保留在原设备。")
            } else if (isCfSession) {
                val intel = remember(session.targetText, session.transcript) {
                    computeIntelligibility(session.targetText, session.transcript)
                }
                val percent = intel?.percent ?: session.overallScore.coerceIn(0, 100)
                val isUnderstood = intel?.isUnderstood ?: (percent >= 90)
                val tier = if (isUnderstood) BandTier.GOOD else BandTier.NEEDS_WORK
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cf_session_detail_summary")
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
                                text = "可懂度转写评估（不含四维分）",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (isUnderstood) "被听懂" else "未听懂",
                                style = MaterialTheme.typography.titleMedium,
                                color = semantic.colorFor(tier)
                            )
                        }
                        Surface(
                            color = semantic.containerColorFor(tier),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "${percent}%",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = semantic.colorFor(tier),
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
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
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
                    text = WORD_LOOKUP_GUIDE,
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
