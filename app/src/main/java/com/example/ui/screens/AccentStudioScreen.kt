package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AccentType
import com.example.data.model.CurriculumCatalog
import com.example.data.model.PhraseLevel
import com.example.data.model.PronunciationReport
import com.example.data.model.UserSettings
import com.example.data.model.WordFeedback
import com.example.data.model.WordRating
import com.example.ui.VocaLabViewModel
import com.example.ui.components.AnimatedScoreRing
import com.example.ui.components.LiveWaveformBars
import com.example.ui.components.MicPermissionCard
import com.example.ui.components.formatCompactTokens
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticScoreColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccentStudioScreen(
    viewModel: VocaLabViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val selectedLevel by viewModel.selectedLevel.collectAsStateWithLifecycle()
    val selectedPhrase by viewModel.selectedPhrase.collectAsStateWithLifecycle()
    val customSentence by viewModel.customSentence.collectAsStateWithLifecycle()
    val isRecording by viewModel.accentRecordingActive.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.accentAnalyzing.collectAsStateWithLifecycle()
    val report by viewModel.latestReport.collectAsStateWithLifecycle()
    val errorMsg by viewModel.accentError.collectAsStateWithLifecycle()
    val amplitude by viewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val recordingSec by viewModel.recordingSeconds.collectAsStateWithLifecycle()
    val playingKey by viewModel.playingAudioKey.collectAsStateWithLifecycle()
    val ttsLoadingKey by viewModel.ttsLoadingKey.collectAsStateWithLifecycle()
    val slowMode by viewModel.slowSpeechMode.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var showCustomDialog by remember { mutableStateOf(false) }
    var customInputDraft by remember { mutableStateOf(customSentence) }
    var selectedWordTip by remember(report) { mutableStateOf<WordFeedback?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            viewModel.toggleAccentRecording()
        }
    }

    val phrasesForLevel = remember(selectedLevel) {
        CurriculumCatalog.phrases.filter { it.level == selectedLevel }
    }
    val targetSentence = customSentence.ifBlank { selectedPhrase.englishText }
    val targetTitle = if (customSentence.isNotBlank()) "自定义句跟读" else selectedPhrase.titleZh
    val demoAudioKey = "accent_demo_${targetSentence.hashCode()}"

    if (showCustomDialog) {
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text("自定义跟读英文句子") },
            text = {
                OutlinedTextField(
                    value = customInputDraft,
                    onValueChange = { customInputDraft = it.take(320) },
                    label = { Text("输入你想练习的英文句子") },
                    placeholder = { Text("例如：I'd love to schedule a quick sync tomorrow.") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_sentence_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.applyCustomSentence(customInputDraft)
                        showCustomDialog = false
                    },
                    enabled = customInputDraft.isNotBlank(),
                    modifier = Modifier.testTag("confirm_custom_sentence_button")
                ) {
                    Text("开始练习")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Target Accent & Custom Sentence Controls
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.testTag("accent_toggle_row")
                ) {
                    AccentType.entries.forEachIndexed { idx, accent ->
                        SegmentedButton(
                            selected = settings.accentEnum == accent,
                            onClick = { viewModel.switchAccent(accent) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = AccentType.entries.size
                            ),
                            modifier = Modifier.testTag("accent_option_${accent.code.lowercase()}")
                        ) {
                            Text(accent.shortLabel, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                FilledTonalButton(
                    onClick = {
                        customInputDraft = customSentence
                        showCustomDialog = true
                    },
                    modifier = Modifier.testTag("open_custom_sentence_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = "自定义练习句",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("自定义句")
                }
            }
        }

        // 2. Level Filter Chips + Curated Phrase Carousel
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PhraseLevel.entries.forEach { level ->
                        FilterChip(
                            selected = selectedLevel == level && customSentence.isBlank(),
                            onClick = { viewModel.selectLevel(level) },
                            label = { Text(level.labelZh) },
                            modifier = Modifier.testTag("level_chip_${level.name.lowercase()}")
                        )
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(phrasesForLevel, key = { it.id }) { phrase ->
                        val isSelected = customSentence.isBlank() && selectedPhrase.id == phrase.id
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { viewModel.selectPhrase(phrase) }
                                .testTag("phrase_card_${phrase.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = phrase.titleZh,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Text(
                                    text = phrase.englishText.take(28) + "…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Hero Practice Card (Phrase + IPA + Gemini TTS Playback)
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = MaterialTheme.shapes.large,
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
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = "$targetTitle · ${settings.accentEnum.shortLabel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                        if (customSentence.isNotBlank()) {
                            TextButton(onClick = { viewModel.clearCustomSentence() }) {
                                Text("返回精选句")
                            }
                        }
                    }

                    Text(
                        text = targetSentence,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (customSentence.isBlank()) {
                        Text(
                            text = if (settings.accentEnum == AccentType.UK) selectedPhrase.ipaUk else selectedPhrase.ipaUs,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = selectedPhrase.chineseMeaning,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "发音要点：${selectedPhrase.focusHintZh}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isPlaying = playingKey == demoAudioKey
                        val isLoadingTts = ttsLoadingKey == demoAudioKey

                        FilledTonalButton(
                            onClick = {
                                viewModel.playSpeech(
                                    audioKey = demoAudioKey,
                                    text = targetSentence,
                                    label = targetTitle
                                )
                            },
                            enabled = !isLoadingTts,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("play_demo_tts_button")
                        ) {
                            if (isLoadingTts) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("合成示范中…")
                            } else {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                                    contentDescription = if (isPlaying) "停止朗读" else "播放示范朗读",
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isPlaying) "停止示范" else "听标准示范")
                            }
                        }

                        FilterChip(
                            selected = slowMode,
                            onClick = { viewModel.toggleSlowSpeech() },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.SlowMotionVideo,
                                    contentDescription = "慢速切换",
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            label = { Text(if (slowMode) "0.8x 慢速" else "1.0x 原速") },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("slow_speed_chip")
                        )
                    }
                }
            }
        }

        // 4. Permission Card (if needed) or Recording Studio Deck
        if (!hasMicPermission) {
            item {
                MicPermissionCard(
                    onRequestPermission = {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                )
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiveWaveformBars(
                        amplitude = amplitude,
                        isRecording = isRecording
                    )

                    Text(
                        text = when {
                            isAnalyzing -> "Gemini 正在逐词分析你的发音与语调…"
                            isRecording -> "正在录音 · ${"%.1f".format(recordingSec)}s / 30.0s（点击停止并打分）"
                            else -> "点击下方麦克风朗读上方句子，获取多模态口音打分"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isRecording) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )

                    if (isAnalyzing) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(50))
                        )
                    }

                    Button(
                        onClick = {
                            if (!hasMicPermission) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                viewModel.toggleAccentRecording()
                            }
                        },
                        enabled = !isAnalyzing,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecording) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        ),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier
                            .size(68.dp)
                            .testTag("accent_record_button")
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = if (isRecording) "停止录音并评分" else "开始录音跟读",
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }
            }
        }

        // 5. Transparent Error State
        if (errorMsg != null) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        // 6. Detailed Pronunciation Score Report
        if (report != null) {
            item {
                PronunciationReportCard(
                    report = report!!,
                    settings = settings,
                    selectedWord = selectedWordTip,
                    onSelectWord = { selectedWordTip = it },
                    onPlayWord = { word ->
                        viewModel.playSpeech(
                            audioKey = "word_${word.lowercase()}",
                            text = word,
                            label = "单词 · $word"
                        )
                    }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PronunciationReportCard(
    report: PronunciationReport,
    settings: UserSettings,
    selectedWord: WordFeedback?,
    onSelectWord: (WordFeedback) -> Unit,
    onPlayWord: (String) -> Unit
) {
    val semantic = LocalSemanticScoreColors.current

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pronunciation_report_card")
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                AnimatedScoreRing(score = report.overallScore)

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DimensionScoreBar("音素准确度", report.accuracyScore)
                    DimensionScoreBar("语流连贯度", report.fluencyScore)
                    DimensionScoreBar("语调自然度", report.intonationScore)
                    DimensionScoreBar("重音与节奏", report.rhythmScore)
                }
            }

            if (report.transcript.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "识别到你的发音",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "“${report.transcript}”",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (report.summaryFeedback.isNotBlank()) {
                Text(
                    text = report.summaryFeedback,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (report.wordFeedbacks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "逐词音标诊断（点击任意单词查看纠音提示）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        report.wordFeedbacks.forEach { wf ->
                            val (bg, fg) = when (wf.rating) {
                                WordRating.GOOD -> semantic.goodContainer to semantic.good
                                WordRating.FAIR -> semantic.fairContainer to semantic.fair
                                WordRating.NEEDS_WORK -> semantic.needsWorkContainer to semantic.needsWork
                            }
                            Surface(
                                color = bg,
                                shape = RoundedCornerShape(10.dp),
                                border = if (selectedWord == wf) BorderStroke(1.5.dp, fg) else null,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectWord(wf) }
                            ) {
                                Text(
                                    text = wf.word,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = fg,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = selectedWord != null) {
                        selectedWord?.let { wf ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = wf.word,
                                                style = MaterialTheme.typography.titleMedium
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
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = wf.tip.ifBlank { "该词发音清晰标准，继续保持！" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { onPlayWord(wf.word) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.VolumeUp,
                                            contentDescription = "朗读单词 ${wf.word}",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("听读")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Per-request exact token & cost footer
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${report.usage.modelName} · ${formatCompactTokens(report.usage.totalTokens)} tok",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "本次费用 ${settings.formatCost(report.usage.costUsd)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}

@Composable
private fun DimensionScoreBar(label: String, score: Int) {
    val semantic = LocalSemanticScoreColors.current
    val clamped = score.coerceIn(0, 100)
    val barColor = when {
        clamped >= 85 -> semantic.good
        clamped >= 68 -> semantic.fair
        else -> semantic.needsWork
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "$clamped",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = barColor
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped / 100f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(barColor)
            )
        }
    }
}
