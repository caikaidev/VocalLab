package im.kaiye.vocalab.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.core.VocabularyMasteryState
import im.kaiye.vocalab.core.masteryStateOf
import im.kaiye.vocalab.core.normalizeVocabularyWordKey
import im.kaiye.vocalab.ui.FLUENCY_DRILL_TEMP_AUDIO_KEY
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.components.LiveWaveformBars
import im.kaiye.vocalab.ui.components.MicPermissionCard
import im.kaiye.vocalab.ui.components.VocabularyStudyItem
import im.kaiye.vocalab.ui.components.VocabularyStudySession
import im.kaiye.vocalab.ui.components.VocabularyStudyStage
import im.kaiye.vocalab.ui.components.hasLearnableVocabulary
import im.kaiye.vocalab.ui.components.normalizeTypingToken
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalSemanticScoreColors
import java.util.Locale

private val QUIZ_OPTION_LABELS = listOf("A", "B", "C", "D")

@Composable
fun VocabularyStudyOverlay(
    session: VocabularyStudySession,
    viewModel: VocaLabViewModel,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val entries by viewModel.vocabularyEntries.collectAsStateWithLifecycle()
    val studyCount by viewModel.vocabularyStudyCount.collectAsStateWithLifecycle()
    val playingKey by viewModel.playingAudioKey.collectAsStateWithLifecycle()
    val ttsLoadingKey by viewModel.ttsLoadingKey.collectAsStateWithLifecycle()
    val ttsNotice by viewModel.vocabularyStudyTtsNotice.collectAsStateWithLifecycle()

    val amplitude by viewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val recordingSec by viewModel.recordingSeconds.collectAsStateWithLifecycle()
    val isDrillRecording by viewModel.drillRecordingActive.collectAsStateWithLifecycle()
    val hasDrillTempRecording by viewModel.hasDrillTempRecording.collectAsStateWithLifecycle()
    val drillTempDurationSec by viewModel.drillTempDurationSec.collectAsStateWithLifecycle()
    val drillError by viewModel.drillError.collectAsStateWithLifecycle()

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
            .testTag("vocabulary_study_overlay")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            VocabularyStudyHeader(
                session = session,
                onExit = onExit
            )

            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )

            val scrollState = rememberScrollState()
            LaunchedEffect(session.stage, session.currentIndex) {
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
                    VocabularyStudyStage.RECOGNIZE -> {
                        val item = session.currentItem ?: return@Column
                        RecognizeStageContent(
                            item = item,
                            playingKey = playingKey,
                            ttsLoadingKey = ttsLoadingKey,
                            ttsNotice = ttsNotice,
                            onPlayWord = {
                                viewModel.playVocabularyStudySpeech(
                                    audioKey = vocabStudyWordAudioKey(item.entry.word),
                                    text = item.entry.word,
                                    label = "生词学习 · ${item.entry.word}"
                                )
                            },
                            onPlaySentence = {
                                if (item.entry.sourceSentence.isNotBlank()) {
                                    viewModel.playVocabularyStudySpeech(
                                        audioKey = vocabStudySentenceAudioKey(item.entry.word),
                                        text = item.entry.sourceSentence,
                                        label = "生词原句 · ${item.entry.word}"
                                    )
                                }
                            },
                            onNext = { viewModel.advanceVocabularyFromRecognize() }
                        )
                    }

                    VocabularyStudyStage.MEANING_QUIZ -> {
                        val item = session.currentItem ?: return@Column
                        MeaningQuizStageContent(
                            item = item,
                            onSelectOption = { viewModel.submitVocabularyMeaningChoice(it) },
                            onNext = { viewModel.advanceVocabularyFromMeaning() }
                        )
                    }

                    VocabularyStudyStage.SENTENCE_BLANK -> {
                        val item = session.currentItem ?: return@Column
                        SentenceBlankStageContent(
                            item = item,
                            onSelectOption = { viewModel.submitVocabularyBlankChoice(it) },
                            onNext = { viewModel.advanceVocabularyFromBlank() }
                        )
                    }

                    VocabularyStudyStage.SHADOW_READ -> {
                        val item = session.currentItem ?: return@Column
                        val isLastWord = session.currentIndex >= session.totalWords - 1
                        ShadowReadStageContent(
                            item = item,
                            isLastWord = isLastWord,
                            hasMicPermission = hasMicPermission,
                            playingKey = playingKey,
                            ttsLoadingKey = ttsLoadingKey,
                            ttsNotice = ttsNotice,
                            amplitude = amplitude,
                            recordingSec = recordingSec,
                            isRecording = isDrillRecording,
                            hasTempRecording = hasDrillTempRecording,
                            tempDurationSec = drillTempDurationSec,
                            drillError = drillError,
                            onRequestMicPermission = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onPlayModelSentence = {
                                val target = item.entry.sourceSentence.ifBlank { item.entry.word }
                                viewModel.playVocabularyStudySpeech(
                                    audioKey = vocabStudySentenceAudioKey(item.entry.word),
                                    text = target,
                                    label = "生词跟读 · ${item.entry.word}"
                                )
                            },
                            onToggleRecord = {
                                if (isDrillRecording) {
                                    viewModel.stopDrillRecording()
                                } else {
                                    runWithMicPermission {
                                        viewModel.startDrillRecording()
                                    }
                                }
                            },
                            onPlayTempRecording = { viewModel.playDrillTempRecording() },
                            onComplete = { viewModel.completeVocabularyShadowStep(skipped = false) },
                            onSkip = { viewModel.completeVocabularyShadowStep(skipped = true) }
                        )
                    }

                    VocabularyStudyStage.SUMMARY -> {
                        VocabularyStudySummaryContent(
                            session = session,
                            totalStudySessions = studyCount,
                            canContinueNextBatch = hasLearnableVocabulary(entries),
                            onStartNextBatch = { viewModel.startVocabularyStudy() },
                            onFinish = onExit
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VocabularyStudyHeader(
    session: VocabularyStudySession,
    onExit: () -> Unit
) {
    val isSummary = session.stage == VocabularyStudyStage.SUMMARY
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isSummary) "学习总结" else "生词渐进学习",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (!isSummary) {
                    Text(
                        text = "第 ${session.currentIndex + 1} / ${session.totalWords} 词 · 阶段 ${session.stage.stepNumber}/4 ${session.stage.labelZh}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("vocabulary_study_progress")
                    )
                }
            }
            IconButton(
                onClick = onExit,
                modifier = Modifier.testTag("vocabulary_study_close_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "退出学习",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!isSummary) {
            val activeStages = listOf(
                VocabularyStudyStage.RECOGNIZE,
                VocabularyStudyStage.MEANING_QUIZ,
                VocabularyStudyStage.SENTENCE_BLANK,
                VocabularyStudyStage.SHADOW_READ
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                activeStages.forEach { st ->
                    val isCurrent = st == session.stage
                    val isDone = st.stepNumber < session.stage.stepNumber
                    Surface(
                        color = when {
                            isCurrent -> MaterialTheme.colorScheme.primary
                            isDone -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${st.stepNumber}.${st.labelZh}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = when {
                                    isCurrent -> MaterialTheme.colorScheme.onPrimary
                                    isDone -> MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecognizeStageContent(
    item: VocabularyStudyItem,
    playingKey: String?,
    ttsLoadingKey: String?,
    ttsNotice: String?,
    onPlayWord: () -> Unit,
    onPlaySentence: () -> Unit,
    onNext: () -> Unit
) {
    val entry = item.entry
    val wordAudioKey = vocabStudyWordAudioKey(entry.word)
    val sentenceAudioKey = vocabStudySentenceAudioKey(entry.word)
    val masteryState = masteryStateOf(entry.mastery)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vocabulary_stage_recognize")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "① 认识生词",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                MasteryStateBadge(state = masteryState)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = entry.word,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (entry.ipa.isNotBlank()) {
                        Text(
                            text = entry.ipa,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                TtsPlayCircleButton(
                    isPlaying = playingKey == wordAudioKey,
                    isLoading = ttsLoadingKey == wordAudioKey,
                    contentDescription = "听 ${entry.word} 发音",
                    onClick = onPlayWord,
                    modifier = Modifier.testTag("vocabulary_study_play_word")
                )
            }

            if (ttsNotice != null) {
                TtsDegradedNoticeBanner(message = ttsNotice)
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "释义",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = entry.meaning.ifBlank { "暂无释义" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (entry.sourceSentence.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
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
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "来源原句",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = entry.sourceSentence,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        TtsPlayCircleButton(
                            isPlaying = playingKey == sentenceAudioKey,
                            isLoading = ttsLoadingKey == sentenceAudioKey,
                            contentDescription = "听来源原句发音",
                            onClick = onPlaySentence,
                            modifier = Modifier.testTag("vocabulary_study_play_sentence")
                        )
                    }
                }
            }
        }
    }

    Button(
        onClick = onNext,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vocabulary_recognize_next_button")
    ) {
        Text("下一步：辨义四选一")
    }
}

@Composable
private fun MeaningQuizStageContent(
    item: VocabularyStudyItem,
    onSelectOption: (String) -> Unit,
    onNext: () -> Unit
) {
    val quiz = item.meaningQuiz
    val grade = item.meaningGrade
    val semantic = LocalSemanticScoreColors.current

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vocabulary_stage_meaning_quiz")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "② 辨义四选一",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = quiz.word,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (quiz.ipa.isNotBlank()) {
                    Text(
                        text = quiz.ipa,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = "请选择该词对应的中文释义：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                quiz.options.forEachIndexed { idx, option ->
                    val label = QUIZ_OPTION_LABELS.getOrElse(idx) { "${idx + 1}" }
                    val isSelected = grade?.selectedOption == option
                    val isCorrectOption = option == quiz.correctMeaning
                    QuizOptionCard(
                        label = label,
                        text = option,
                        answered = grade != null,
                        isSelected = isSelected,
                        isCorrectOption = isCorrectOption,
                        onClick = { onSelectOption(option) },
                        modifier = Modifier.testTag("vocabulary_meaning_option_$idx")
                    )
                }
            }

            if (grade != null) {
                Surface(
                    color = if (grade.isCorrect) semantic.goodContainer else semantic.needsWorkContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vocabulary_meaning_feedback")
                ) {
                    Text(
                        text = if (grade.isCorrect) {
                            "回答正确！"
                        } else {
                            "回答有误，正确答案：${grade.correctMeaning}"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = if (grade.isCorrect) semantic.good else semantic.needsWork,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }

    Button(
        onClick = onNext,
        enabled = grade != null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vocabulary_meaning_next_button")
    ) {
        Text("下一步：原句挖空")
    }
}

@Composable
private fun SentenceBlankStageContent(
    item: VocabularyStudyItem,
    onSelectOption: (String) -> Unit,
    onNext: () -> Unit
) {
    val quiz = item.blankQuiz
    val grade = item.blankGrade
    val semantic = LocalSemanticScoreColors.current

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vocabulary_stage_sentence_blank")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "③ 原句挖空四选一",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = quiz.maskedSentence,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (quiz.hintMeaning.isNotBlank()) {
                        Text(
                            text = "释义提示：${quiz.hintMeaning}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                quiz.options.forEachIndexed { idx, option ->
                    val label = QUIZ_OPTION_LABELS.getOrElse(idx) { "${idx + 1}" }
                    val isSelected = grade?.selectedOption == option
                    val isCorrectOption = normalizeTypingToken(option) == normalizeTypingToken(quiz.correctWord)
                    QuizOptionCard(
                        label = label,
                        text = option,
                        answered = grade != null,
                        isSelected = isSelected,
                        isCorrectOption = isCorrectOption,
                        onClick = { onSelectOption(option) },
                        modifier = Modifier.testTag("vocabulary_blank_option_$idx")
                    )
                }
            }

            if (grade != null) {
                Surface(
                    color = if (grade.isCorrect) semantic.goodContainer else semantic.needsWorkContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vocabulary_blank_feedback")
                ) {
                    Text(
                        text = if (grade.isCorrect) {
                            "填空正确！"
                        } else {
                            "回答有误，正确答案：${grade.correctWord}"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = if (grade.isCorrect) semantic.good else semantic.needsWork,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }

    Button(
        onClick = onNext,
        enabled = grade != null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vocabulary_blank_next_button")
    ) {
        Text("下一步：跟读原句")
    }
}

@Composable
private fun ShadowReadStageContent(
    item: VocabularyStudyItem,
    isLastWord: Boolean,
    hasMicPermission: Boolean,
    playingKey: String?,
    ttsLoadingKey: String?,
    ttsNotice: String?,
    amplitude: Float,
    recordingSec: Float,
    isRecording: Boolean,
    hasTempRecording: Boolean,
    tempDurationSec: Float,
    drillError: String?,
    onRequestMicPermission: () -> Unit,
    onPlayModelSentence: () -> Unit,
    onToggleRecord: () -> Unit,
    onPlayTempRecording: () -> Unit,
    onComplete: () -> Unit,
    onSkip: () -> Unit
) {
    val entry = item.entry
    val targetSentence = entry.sourceSentence.ifBlank { entry.word }
    val sentenceAudioKey = vocabStudySentenceAudioKey(entry.word)
    val isPlayingTemp = playingKey == FLUENCY_DRILL_TEMP_AUDIO_KEY

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vocabulary_stage_shadow_read")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "④ 跟读原句",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "不评分 · 可跳过",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = targetSentence,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (entry.meaning.isNotBlank()) {
                            Text(
                                text = "${entry.word} · ${entry.meaning}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TtsPlayCircleButton(
                        isPlaying = playingKey == sentenceAudioKey,
                        isLoading = ttsLoadingKey == sentenceAudioKey,
                        contentDescription = "听示范发音",
                        onClick = onPlayModelSentence
                    )
                }
            }

            if (ttsNotice != null) {
                TtsDegradedNoticeBanner(message = ttsNotice)
            }

            if (!hasMicPermission) {
                MicPermissionCard(onRequestPermission = onRequestMicPermission)
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    LiveWaveformBars(
                        amplitude = amplitude,
                        isRecording = isRecording,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = when {
                            isRecording -> String.format(Locale.US, "正在跟读录音 %.1fs…", recordingSec)
                            hasTempRecording -> String.format(Locale.US, "已录制临时跟读（%.1fs），可回放自听", tempDurationSec)
                            else -> "点击下方按钮开口跟读，录音仅用于本步自听、不落库"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onToggleRecord,
                            colors = if (isRecording) {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                )
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                            modifier = Modifier.testTag("vocabulary_shadow_record_button")
                        ) {
                            Icon(
                                imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isRecording) "停止录音" else if (hasTempRecording) "重录" else "开始跟读")
                        }

                        if (hasTempRecording && !isRecording) {
                            OutlinedButton(
                                onClick = onPlayTempRecording,
                                modifier = Modifier.testTag("vocabulary_shadow_playback_button")
                            ) {
                                Icon(
                                    imageVector = if (isPlayingTemp) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isPlayingTemp) "停止" else "回放自听")
                            }
                        }
                    }

                    if (!drillError.isNullOrBlank()) {
                        Text(
                            text = drillError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onSkip,
            modifier = Modifier
                .weight(1f)
                .testTag("vocabulary_shadow_skip_button")
        ) {
            Text("跳过跟读")
        }
        Button(
            onClick = onComplete,
            modifier = Modifier
                .weight(1.4f)
                .testTag("vocabulary_shadow_complete_button")
        ) {
            Text(if (isLastWord) "完成本轮学习" else "完成并学下一词")
        }
    }
}

@Composable
private fun VocabularyStudySummaryContent(
    session: VocabularyStudySession,
    totalStudySessions: Int,
    canContinueNextBatch: Boolean,
    onStartNextBatch: () -> Unit,
    onFinish: () -> Unit
) {
    val semantic = LocalSemanticScoreColors.current

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vocabulary_study_summary")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "本轮学习完成",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryStatTile(
                    label = "本次词数",
                    value = "${session.totalWords}",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("vocabulary_summary_total")
                )
                SummaryStatTile(
                    label = "通过数",
                    value = "${session.passedCount}",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("vocabulary_summary_passed")
                )
                SummaryStatTile(
                    label = "新掌握",
                    value = "${session.newlyMasteredCount}",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("vocabulary_summary_mastered")
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "本地累计完成生词学习 $totalStudySessions 次（不计入发音练习记录与统计）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                session.results.forEach { res ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = res.entry.word,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (res.passed) {
                                        if (res.newlyMastered) "本次通过 · 跨天达成已掌握" else "本次通过"
                                    } else {
                                        "本次有答错题 · 下次继续巩固"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (res.passed) semantic.good else semantic.fair
                                )
                            }
                            MasteryStateBadge(state = res.resultingState)
                        }
                    }
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (canContinueNextBatch) {
            OutlinedButton(
                onClick = onStartNextBatch,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vocabulary_summary_continue_button")
            ) {
                Text("继续学习下一组")
            }
        }
        Button(
            onClick = onFinish,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("vocabulary_summary_done_button")
        ) {
            Text("返回生词本")
        }
    }
}

@Composable
private fun SummaryStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QuizOptionCard(
    label: String,
    text: String,
    answered: Boolean,
    isSelected: Boolean,
    isCorrectOption: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticScoreColors.current
    val containerColor = when {
        !answered -> MaterialTheme.colorScheme.surfaceContainerLow
        isCorrectOption -> semantic.goodContainer
        isSelected -> semantic.needsWorkContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)
    }
    val borderColor = when {
        !answered -> MaterialTheme.colorScheme.outlineVariant
        isCorrectOption -> semantic.good
        isSelected -> semantic.needsWork
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }
    val textColor = when {
        !answered -> MaterialTheme.colorScheme.onSurface
        isCorrectOption -> semantic.good
        isSelected -> semantic.needsWork
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = containerColor,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = !answered, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = borderColor.copy(alpha = 0.16f),
                shape = CircleShape,
                modifier = Modifier.size(26.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = textColor
                    )
                }
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
                modifier = Modifier.weight(1f)
            )
            if (answered && isCorrectOption) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "正确选项",
                    tint = semantic.good,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun TtsPlayCircleButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isPlaying) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = CircleShape,
        border = BorderStroke(
            width = 1.dp,
            color = if (isPlaying) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(enabled = !isLoading, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun TtsDegradedNoticeBanner(message: String) {
    val semantic = LocalSemanticScoreColors.current
    Surface(
        color = semantic.fairContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vocabulary_study_tts_degraded_notice")
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = semantic.fair,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        )
    }
}

@Composable
internal fun MasteryStateBadge(
    state: VocabularyMasteryState,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticScoreColors.current
    val (bg, fg) = when (state) {
        VocabularyMasteryState.NEW -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        VocabularyMasteryState.LEARNING -> semantic.fairContainer to semantic.fair
        VocabularyMasteryState.MASTERED -> semantic.goodContainer to semantic.good
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = state.labelZh,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = fg,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

private fun vocabStudyWordAudioKey(word: String): String =
    "vocab_study_word_${normalizeVocabularyWordKey(word)}"

private fun vocabStudySentenceAudioKey(word: String): String =
    "vocab_study_sentence_${normalizeVocabularyWordKey(word)}"
