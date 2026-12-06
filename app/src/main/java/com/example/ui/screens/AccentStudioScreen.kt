package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AccentType
import com.example.data.model.CurriculumCatalog
import com.example.data.model.PhraseLevel
import com.example.data.model.PracticePhrase
import com.example.data.model.PronunciationReport
import com.example.data.model.UserSettings
import com.example.data.model.WordFeedback
import com.example.data.model.WordRating
import com.example.ui.USER_ACCENT_AUDIO_KEY
import com.example.ui.VocaLabViewModel
import com.example.ui.WordLookupState
import com.example.ui.components.AnalyzingSketchWaveform
import com.example.ui.components.AnimatedScoreRing
import com.example.ui.components.BandTier
import com.example.ui.components.DimensionScoreBar
import com.example.ui.components.FLOOR_LINE
import com.example.ui.components.LiveWaveformBars
import com.example.ui.components.MasteryStatus
import com.example.ui.components.MicPermissionCard
import com.example.ui.components.PhraseLearningState
import com.example.ui.components.PhraseMastery
import com.example.ui.components.PhraseProgress
import com.example.ui.components.ScoreBand
import com.example.ui.components.ScoreDimension
import com.example.ui.components.WordHit
import com.example.ui.components.buildReportFocusSentence
import com.example.ui.components.colorFor
import com.example.ui.components.containerColorFor
import com.example.ui.components.formatCompactTokens
import com.example.ui.components.groupPhrasesByLearningState
import com.example.ui.components.hitTestWordAtPosition
import com.example.ui.components.isSystemReducedMotionEnabled
import com.example.ui.components.scoreBand
import com.example.ui.components.weakestScoreDimension
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticScoreColors
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

private const val REPORT_ENTRANCE_DELAY_MS = 120L
private const val SCORE_RING_REVEAL_DELAY_MS = 280L

@OptIn(
    ExperimentalLayoutApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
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
    val accentScoreFailed by viewModel.accentScoreFailed.collectAsStateWithLifecycle()
    val report by viewModel.latestReport.collectAsStateWithLifecycle()
    val errorMsg by viewModel.accentError.collectAsStateWithLifecycle()
    val amplitude by viewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val recordingSec by viewModel.recordingSeconds.collectAsStateWithLifecycle()
    val playingKey by viewModel.playingAudioKey.collectAsStateWithLifecycle()
    val ttsLoadingKey by viewModel.ttsLoadingKey.collectAsStateWithLifecycle()
    val slowMode by viewModel.slowSpeechMode.collectAsStateWithLifecycle()
    val hasUserRecording by viewModel.hasLatestAccentRecording.collectAsStateWithLifecycle()
    val userRecordingSec by viewModel.latestAccentDurationSec.collectAsStateWithLifecycle()
    val phraseMastery by viewModel.phraseMastery.collectAsStateWithLifecycle()
    val masteredTexts by viewModel.masteredTargetTexts.collectAsStateWithLifecycle()
    val bestBands by viewModel.bestBandByText.collectAsStateWithLifecycle()
    val phraseProgressByText by viewModel.phraseProgressByText.collectAsStateWithLifecycle()
    val wordLookupState by viewModel.wordLookupState.collectAsStateWithLifecycle()
    val fluencyDrillSession by viewModel.fluencyDrillSession.collectAsStateWithLifecycle()

    val haptic = LocalHapticFeedback.current
    var studioBottomInWindowPx by remember { mutableStateOf<Int?>(null) }
    var phraseCardWidthPx by remember { mutableStateOf(0) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var showPhraseSheet by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }
    var customInputDraft by remember { mutableStateOf(customSentence) }
    var selectedWordTip by remember(report) { mutableStateOf<WordFeedback?>(null) }
    var showPhraseDetails by remember(selectedPhrase.id) { mutableStateOf(false) }

    val motionScheme = MaterialTheme.motionScheme
    val reportSlideOffsetPx = with(LocalDensity.current) { 24.dp.roundToPx() }
    val activeReport = report?.takeIf { !isAnalyzing && !isRecording && !accentScoreFailed }
    var sawAnalyzing by remember { mutableStateOf(false) }
    var displayedReport by remember { mutableStateOf(activeReport) }
    var reportCardVisible by remember { mutableStateOf(activeReport != null) }
    var lastSettledReport by remember { mutableStateOf(activeReport) }
    var scoreRingAnimateReveal by remember { mutableStateOf(false) }

    LaunchedEffect(isAnalyzing, accentScoreFailed) {
        if (isAnalyzing) {
            sawAnalyzing = true
        } else if (accentScoreFailed) {
            sawAnalyzing = false
        }
    }

    LaunchedEffect(activeReport) {
        if (activeReport == null) {
            reportCardVisible = false
        } else if (activeReport === lastSettledReport && reportCardVisible) {
            sawAnalyzing = false
        } else {
            val isFreshScore = sawAnalyzing || activeReport !== lastSettledReport
            sawAnalyzing = false
            if (isFreshScore) {
                delay(REPORT_ENTRANCE_DELAY_MS)
                displayedReport = activeReport
                lastSettledReport = activeReport
                scoreRingAnimateReveal = true
                reportCardVisible = true
            } else {
                displayedReport = activeReport
                scoreRingAnimateReveal = false
                reportCardVisible = true
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            viewModel.toggleAccentRecording()
        }
    }

    val allPhrases = CurriculumCatalog.phrases
    val currentIndex = remember(selectedPhrase) {
        allPhrases.indexOfFirst { it.id == selectedPhrase.id }.coerceAtLeast(0)
    }
    val targetSentence = customSentence.ifBlank { selectedPhrase.englishText }
    val targetTitle = if (customSentence.isNotBlank()) "自定义句" else selectedPhrase.titleZh
    val demoAudioKey = "accent_demo_${targetSentence.hashCode()}"
    var highlightedWordHit by remember(targetSentence) { mutableStateOf<WordHit?>(null) }
    var sentenceTextLayout by remember(targetSentence) { mutableStateOf<TextLayoutResult?>(null) }
    val activeLookupWord = when (val state = wordLookupState) {
        WordLookupState.Idle -> null
        is WordLookupState.Loading -> state.word
        is WordLookupState.Success -> state.result.word
        is WordLookupState.Error -> state.word
    }

    LaunchedEffect(wordLookupState) {
        if (wordLookupState is WordLookupState.Idle) {
            highlightedWordHit = null
        }
    }

    if (showPhraseSheet) {
        PhraseLibraryBottomSheet(
            selectedLevel = selectedLevel,
            selectedPhrase = selectedPhrase,
            isCustomActive = customSentence.isNotBlank(),
            masteredTexts = masteredTexts,
            bestBands = bestBands,
            phraseProgressByText = phraseProgressByText,
            onSelectLevel = { viewModel.selectLevel(it) },
            onSelectPhrase = { phrase ->
                viewModel.selectPhrase(phrase)
                showPhraseSheet = false
            },
            onOpenCustom = {
                showPhraseSheet = false
                customInputDraft = customSentence
                showCustomDialog = true
            },
            onDismiss = { showPhraseSheet = false }
        )
    }

    if (showCustomDialog) {
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text("自定义跟读句子") },
            text = {
                OutlinedTextField(
                    value = customInputDraft,
                    onValueChange = { customInputDraft = it.take(320) },
                    label = { Text("英文句子") },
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                studioBottomInWindowPx = coords.boundsInWindow().bottom.roundToInt()
            }
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Single compact top toolbar: US/UK switcher + Phrase Library selector + Custom entry
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MinimalAccentSwitcher(
                        selected = settings.accentEnum,
                        onSelect = { viewModel.switchAccent(it) }
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { showPhraseSheet = true }
                            .testTag("open_phrase_picker_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = targetTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "选择练习句库",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Surface(
                        color = if (customSentence.isNotBlank()) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        },
                        shape = CircleShape,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (customSentence.isNotBlank()) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable {
                                customInputDraft = customSentence
                                showCustomDialog = true
                            }
                            .testTag("open_custom_sentence_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.EditNote,
                                contentDescription = "自定义练习句",
                                tint = if (customSentence.isNotBlank()) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // 2. Hero Minimalist Practice Card (with 1-tap prev/next cycling & inline TTS)
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            phraseCardWidthPx = coords.size.width
                        }
                ) {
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
                        // Quiet metadata header + 1-tap phrase cycling
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (customSentence.isNotBlank()) {
                                    "自定义句 · ${settings.accentEnum.code}"
                                } else {
                                    "${selectedPhrase.level.labelZh} · ${currentIndex + 1}/${allPhrases.size}"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (customSentence.isNotBlank()) {
                                TextButton(
                                    onClick = { viewModel.clearCustomSentence() },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("返回句库", style = MaterialTheme.typography.labelMedium)
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            val prev = (currentIndex - 1 + allPhrases.size) % allPhrases.size
                                            viewModel.selectPhrase(allPhrases[prev])
                                        },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("prev_phrase_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                            contentDescription = "上一句",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val next = (currentIndex + 1) % allPhrases.size
                                            viewModel.selectPhrase(allPhrases[next])
                                        },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("next_phrase_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = "下一句",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        val highlightBg = MaterialTheme.colorScheme.primaryContainer
                        val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
                        val hitTolerancePx = with(LocalDensity.current) { 8.dp.toPx() }
                        val annotatedSentence = remember(
                            targetSentence,
                            highlightedWordHit,
                            highlightBg,
                            highlightFg
                        ) {
                            buildAnnotatedString {
                                append(targetSentence)
                                val hit = highlightedWordHit
                                if (
                                    hit != null &&
                                    hit.start >= 0 &&
                                    hit.endExclusive <= targetSentence.length &&
                                    hit.start < hit.endExclusive
                                ) {
                                    addStyle(
                                        style = SpanStyle(
                                            background = highlightBg,
                                            color = highlightFg,
                                            textDecoration = TextDecoration.Underline
                                        ),
                                        start = hit.start,
                                        end = hit.endExclusive
                                    )
                                }
                            }
                        }

                        Text(
                            text = annotatedSentence,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            onTextLayout = { sentenceTextLayout = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(targetSentence) {
                                    detectTapGestures(
                                        onLongPress = { offset ->
                                            val layout = sentenceTextLayout ?: return@detectTapGestures
                                            val hit = hitTestWordAtPosition(
                                                text = targetSentence,
                                                layoutResult = layout,
                                                position = offset,
                                                horizontalTolerancePx = hitTolerancePx
                                            ) ?: return@detectTapGestures
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            highlightedWordHit = hit
                                            viewModel.lookupWord(
                                                word = hit.word,
                                                sentenceText = targetSentence
                                            )
                                        }
                                    )
                                }
                                .testTag("practice_sentence_text")
                        )

                        if (customSentence.isBlank()) {
                            Text(
                                text = if (settings.accentEnum == AccentType.UK) selectedPhrase.ipaUk else selectedPhrase.ipaUs,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )

                            val hasExpandableDetails = selectedPhrase.chineseMeaning.isNotBlank() ||
                                selectedPhrase.focusHintZh.isNotBlank()
                            if (hasExpandableDetails) {
                                Surface(
                                    color = if (showPhraseDetails) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (showPhraseDetails) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        }
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { showPhraseDetails = !showPhraseDetails }
                                        .testTag("toggle_phrase_details_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (showPhraseDetails) "收起释义" else "释义",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (showPhraseDetails) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                        Icon(
                                            imageVector = if (showPhraseDetails) {
                                                Icons.Rounded.ExpandLess
                                            } else {
                                                Icons.Rounded.ExpandMore
                                            },
                                            contentDescription = if (showPhraseDetails) "收起释义与讲解" else "展开释义与讲解",
                                            tint = if (showPhraseDetails) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = showPhraseDetails) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("phrase_details_content"),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (selectedPhrase.chineseMeaning.isNotBlank()) {
                                            Text(
                                                text = selectedPhrase.chineseMeaning,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        if (selectedPhrase.focusHintZh.isNotBlank()) {
                                            // Minimalist inline accent hint with a thin accent bar
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.Top,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .padding(top = 4.dp)
                                                        .width(2.dp)
                                                        .height(14.dp)
                                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
                                                )
                                                Text(
                                                    text = selectedPhrase.focusHintZh,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.outline
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        // Slim inline playback controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val isPlaying = playingKey == demoAudioKey
                            val isLoadingTts = ttsLoadingKey == demoAudioKey

                            Surface(
                                color = if (isPlaying) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isPlaying) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    }
                                ),
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable(enabled = !isLoadingTts) {
                                        viewModel.playSpeech(
                                            audioKey = demoAudioKey,
                                            text = targetSentence,
                                            label = targetTitle
                                        )
                                    }
                                    .testTag("play_demo_tts_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (isLoadingTts) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "合成中…",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (isPlaying) {
                                                Icons.Rounded.Stop
                                            } else {
                                                Icons.AutoMirrored.Rounded.VolumeUp
                                            },
                                            contentDescription = if (isPlaying) "停止朗读" else "听标准示范",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = if (isPlaying) "停止示范" else "听标准示范",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = if (slowMode) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                },
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (slowMode) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    }
                                ),
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable { viewModel.toggleSlowSpeech() }
                                    .testTag("slow_speed_chip")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                ) {
                                    Text(
                                        text = if (slowMode) "0.8x 慢速" else "1.0x 原速",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = if (slowMode) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                    }

                    if (activeLookupWord != null) {
                        val density = LocalDensity.current
                        val popupGapPx = with(density) { 8.dp.roundToPx() }
                        val horizontalMarginPx = with(density) { 16.dp.roundToPx() }
                        val topMarginPx = with(density) { 12.dp.roundToPx() }
                        val dockSafeReservePx = with(density) { 112.dp.roundToPx() }
                        val cardWidthDp = with(density) { phraseCardWidthPx.toDp() }
                        val popupPositionProvider = remember(
                            popupGapPx,
                            horizontalMarginPx,
                            topMarginPx,
                            dockSafeReservePx,
                            studioBottomInWindowPx
                        ) {
                            BelowCardPopupPositionProvider(
                                verticalGapPx = popupGapPx,
                                horizontalMarginPx = horizontalMarginPx,
                                topSafeMarginPx = topMarginPx,
                                dockSafeReservePx = dockSafeReservePx,
                                studioBottomInWindowPx = studioBottomInWindowPx
                            )
                        }
                        val wordAudioKey = "word_${activeLookupWord.lowercase()}"

                        Popup(
                            popupPositionProvider = popupPositionProvider,
                            onDismissRequest = {
                                highlightedWordHit = null
                                viewModel.dismissWordLookup()
                            },
                            properties = PopupProperties(
                                focusable = true,
                                dismissOnBackPress = true,
                                dismissOnClickOutside = true
                            )
                        ) {
                            WordLookupPopupCard(
                                word = activeLookupWord,
                                state = wordLookupState,
                                isPlayingAudio = playingKey == wordAudioKey,
                                isLoadingAudio = ttsLoadingKey == wordAudioKey,
                                onPlayAudio = {
                                    viewModel.playSpeech(
                                        audioKey = wordAudioKey,
                                        text = activeLookupWord,
                                        label = "单词 · $activeLookupWord"
                                    )
                                },
                                onRetry = {
                                    viewModel.lookupWord(
                                        word = activeLookupWord,
                                        sentenceText = targetSentence
                                    )
                                },
                                onDismiss = {
                                    highlightedWordHit = null
                                    viewModel.dismissWordLookup()
                                },
                                modifier = if (phraseCardWidthPx > 0) {
                                    Modifier.width(cardWidthDp)
                                } else {
                                    Modifier.widthIn(min = 260.dp, max = 360.dp)
                                }
                            )
                        }
                    }
                }
            }

            // 3. Mic Permission Notice (only if denied)
            if (!hasMicPermission) {
                item {
                    MicPermissionCard(
                        onRequestPermission = {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    )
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
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            // 6. Detailed Minimalist Pronunciation Report
            item(key = "pronunciation_report_item") {
                AnimatedVisibility(
                    visible = reportCardVisible && displayedReport != null,
                    enter = slideInVertically(
                        animationSpec = motionScheme.defaultSpatialSpec()
                    ) { reportSlideOffsetPx } + fadeIn(
                        animationSpec = motionScheme.defaultEffectsSpec()
                    ),
                    exit = fadeOut(
                        animationSpec = motionScheme.fastEffectsSpec()
                    ),
                    label = "pronunciation_report_visibility"
                ) {
                    val currentReport = displayedReport ?: return@AnimatedVisibility
                    val playDemoAction: () -> Unit = {
                        viewModel.playSpeech(
                            audioKey = demoAudioKey,
                            text = targetSentence,
                            label = targetTitle
                        )
                    }
                    val startFluencyDrillAction: () -> Unit = {
                        val drillPhrase = if (customSentence.isNotBlank()) {
                            PracticePhrase(
                                id = "custom_${customSentence.hashCode()}",
                                level = selectedPhrase.level,
                                titleZh = "自定义句",
                                englishText = customSentence,
                                chineseMeaning = "",
                                ipaUs = "",
                                ipaUk = "",
                                focusHintZh = "",
                                chunks = listOf(customSentence)
                            )
                        } else {
                            selectedPhrase
                        }
                        viewModel.startFluencyDrill(
                            phrase = drillPhrase,
                            entryFluencyScore = currentReport.fluencyScore
                        )
                    }
                    PronunciationReportCard(
                        report = currentReport,
                        settings = settings,
                        mastery = phraseMastery,
                        hasUserRecording = hasUserRecording,
                        userRecordingSec = userRecordingSec,
                        isPlayingDemo = playingKey == demoAudioKey,
                        isLoadingDemoTts = ttsLoadingKey == demoAudioKey,
                        isReplayingUser = playingKey == USER_ACCENT_AUDIO_KEY,
                        onReplayUserRecording = { viewModel.playUserAccentRecording() },
                        selectedWord = selectedWordTip,
                        onSelectWord = { selectedWordTip = it },
                        onPlayWord = { word ->
                            viewModel.playSpeech(
                                audioKey = "word_${word.lowercase()}",
                                text = word,
                                label = "单词 · $word"
                            )
                        },
                        onNextPhrase = {
                            val next = (currentIndex + 1) % allPhrases.size
                            viewModel.selectPhrase(allPhrases[next])
                        },
                        onPlayDemo = playDemoAction,
                        onStartFluencyDrill = startFluencyDrillAction,
                        onFocusWeakestWord = {
                            val weakestWord = currentReport.wordFeedbacks.maxByOrNull { wf ->
                                when (wf.rating) {
                                    WordRating.NEEDS_WORK -> 2
                                    WordRating.FAIR -> 1
                                    WordRating.GOOD -> 0
                                }
                            }
                            if (weakestWord != null) {
                                selectedWordTip = weakestWord
                            } else {
                                playDemoAction()
                            }
                        },
                        animateScoreReveal = scoreRingAnimateReveal,
                        scoreRevealDelayMillis = if (scoreRingAnimateReveal) SCORE_RING_REVEAL_DELAY_MS else 0L,
                        onScoreRevealComplete = { scoreRingAnimateReveal = false }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }

        val onRecordButtonClick: () -> Unit = {
            if (!hasMicPermission) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                viewModel.toggleAccentRecording()
            }
        }
        val dockState = when {
            isRecording -> RecordingDockState.RECORDING
            isAnalyzing -> RecordingDockState.ANALYZING
            hasUserRecording && report == null -> RecordingDockState.REPLAY_READY
            else -> RecordingDockState.IDLE
        }

        // 4. Clean Floating Bottom Recording Action Dock
        FloatingRecordingDock(
            dockState = dockState,
            amplitude = amplitude,
            recordingSec = recordingSec,
            userRecordingSec = userRecordingSec,
            isReplayingUser = playingKey == USER_ACCENT_AUDIO_KEY,
            accentScoreFailed = accentScoreFailed,
            isAnalyzing = isAnalyzing,
            onRecordButtonClick = onRecordButtonClick,
            onCancelRecording = { viewModel.cancelRecording() },
            onReplayUserRecording = { viewModel.playUserAccentRecording() },
            onRetryScoring = { viewModel.retryAccentScoring() },
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        fluencyDrillSession?.let { drillSession ->
            FluencyDrillOverlay(
                session = drillSession,
                viewModel = viewModel,
                onExit = { viewModel.exitFluencyDrill() },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private enum class RecordingDockState {
    IDLE,
    RECORDING,
    ANALYZING,
    REPLAY_READY
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun FloatingRecordingDock(
    dockState: RecordingDockState,
    amplitude: Float,
    recordingSec: Float,
    userRecordingSec: Float,
    isReplayingUser: Boolean,
    accentScoreFailed: Boolean,
    isAnalyzing: Boolean,
    onRecordButtonClick: () -> Unit,
    onCancelRecording: () -> Unit,
    onReplayUserRecording: () -> Unit,
    onRetryScoring: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motionScheme = MaterialTheme.motionScheme
    val isIdle = dockState == RecordingDockState.IDLE
    val slideOffsetPx = with(LocalDensity.current) { 8.dp.roundToPx() }

    // Keep button center invariant at 44.dp from screen bottom across IDLE (16 + 0 + 28)
    // and expanded states (12 + 8 + 24) by driving all three on the same spatial spring.
    val outerBottomPadding by animateDpAsState(
        targetValue = if (isIdle) 16.dp else 12.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_outer_bottom_padding"
    )
    val innerBottomPadding by animateDpAsState(
        targetValue = if (isIdle) 0.dp else 8.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_inner_bottom_padding"
    )
    val innerTopPadding by animateDpAsState(
        targetValue = if (isIdle) 0.dp else 8.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_inner_top_padding"
    )
    val innerHorizontalPadding by animateDpAsState(
        targetValue = if (isIdle) 0.dp else 16.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_inner_horizontal_padding"
    )
    val cornerRadius by animateDpAsState(
        targetValue = 28.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_corner_radius"
    )
    val buttonHeight by animateDpAsState(
        targetValue = if (isIdle) 56.dp else 48.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_button_height"
    )
    val iconSize by animateDpAsState(
        targetValue = if (isIdle) 22.dp else 20.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_icon_size"
    )
    val surfaceColor by animateColorAsState(
        targetValue = if (isIdle) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "dock_surface_color"
    )

    Surface(
        modifier = modifier.padding(
            start = 24.dp,
            end = 24.dp,
            bottom = outerBottomPadding.coerceAtLeast(0.dp)
        ),
        shape = RoundedCornerShape(cornerRadius.coerceAtLeast(0.dp)),
        color = surfaceColor,
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .animateContentSize(
                    animationSpec = motionScheme.defaultSpatialSpec(),
                    alignment = Alignment.BottomCenter
                )
                .padding(
                    start = innerHorizontalPadding.coerceAtLeast(0.dp),
                    end = innerHorizontalPadding.coerceAtLeast(0.dp),
                    top = innerTopPadding.coerceAtLeast(0.dp),
                    bottom = innerBottomPadding.coerceAtLeast(0.dp)
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedContent(
                targetState = dockState,
                contentAlignment = Alignment.BottomCenter,
                transitionSpec = {
                    val isExitingAnalyzing = initialState == RecordingDockState.ANALYZING
                    (fadeIn(animationSpec = motionScheme.defaultEffectsSpec()) +
                        slideInVertically(animationSpec = motionScheme.defaultSpatialSpec()) {
                            slideOffsetPx
                        })
                        .togetherWith(
                            fadeOut(
                                animationSpec = if (isExitingAnalyzing) {
                                    motionScheme.slowEffectsSpec()
                                } else {
                                    motionScheme.fastEffectsSpec()
                                }
                            ) +
                                slideOutVertically(
                                    animationSpec = if (isExitingAnalyzing) {
                                        motionScheme.defaultSpatialSpec()
                                    } else {
                                        motionScheme.fastSpatialSpec()
                                    }
                                ) {
                                    -slideOffsetPx / 2
                                }
                        )
                        .using(
                            SizeTransform(clip = false) { _, _ ->
                                motionScheme.defaultSpatialSpec()
                            }
                        )
                },
                label = "recording_dock_content"
            ) { state ->
                when (state) {
                    RecordingDockState.IDLE -> {
                        Spacer(modifier = Modifier.size(0.dp))
                    }

                    RecordingDockState.RECORDING -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            LiveWaveformBars(
                                amplitude = amplitude,
                                isRecording = true,
                                barHeight = 26.dp
                            )
                            Text(
                                text = "录音中 ${"%.1f".format(recordingSec)}s",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    RecordingDockState.ANALYZING -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AnalyzingSketchWaveform(
                                waveHeight = 26.dp,
                                isActive = dockState == RecordingDockState.ANALYZING,
                                fadeOutWhenInactive = false
                            )
                            AnalyzingStatusText()
                        }
                    }

                    RecordingDockState.REPLAY_READY -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (accentScoreFailed) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    ReplayRecordingPill(
                                        isPlaying = isReplayingUser,
                                        durationSec = userRecordingSec,
                                        onClick = onReplayUserRecording,
                                        pillHeight = 32.dp,
                                        modifier = Modifier.testTag("replay_user_recording_button")
                                    )
                                    RetryScoringPill(
                                        enabled = !isAnalyzing,
                                        onClick = onRetryScoring,
                                        pillHeight = 32.dp,
                                        modifier = Modifier.testTag("accent_retry_scoring_button")
                                    )
                                }
                            } else {
                                ReplayRecordingPill(
                                    isPlaying = isReplayingUser,
                                    durationSec = userRecordingSec,
                                    onClick = onReplayUserRecording,
                                    pillHeight = 32.dp,
                                    modifier = Modifier.testTag("replay_user_recording_button")
                                )
                            }
                            if (accentScoreFailed) {
                                Text(
                                    text = "评分失败，可重新评分或重新跟读",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                AnimatedVisibility(
                    visible = dockState == RecordingDockState.RECORDING,
                    enter = fadeIn(animationSpec = motionScheme.fastEffectsSpec()) +
                        scaleIn(initialScale = 0.9f, animationSpec = motionScheme.fastSpatialSpec()),
                    exit = fadeOut(animationSpec = motionScheme.fastEffectsSpec()) +
                        scaleOut(targetScale = 0.9f, animationSpec = motionScheme.fastSpatialSpec())
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = onCancelRecording,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(buttonHeight.coerceAtLeast(48.dp))
                                .testTag("accent_cancel_recording_button")
                        ) {
                            Text(
                                text = "取消",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                }

                // Single persistent AccentRecordButton instance across all 4 states
                AccentRecordButton(
                    dockState = dockState,
                    buttonHeight = buttonHeight.coerceAtLeast(48.dp),
                    iconSize = iconSize.coerceAtLeast(18.dp),
                    onClick = onRecordButtonClick
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AnalyzingStatusText() {
    val motionScheme = MaterialTheme.motionScheme
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    var showFollowUpCopy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(4000L)
        showFollowUpCopy = true
    }

    val infiniteTransition = rememberInfiniteTransition(label = "analyzing_ellipsis")
    val phaseState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ellipsis_breathing_phase"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedContent(
            targetState = showFollowUpCopy,
            transitionSpec = {
                fadeIn(animationSpec = motionScheme.defaultEffectsSpec())
                    .togetherWith(fadeOut(animationSpec = motionScheme.fastEffectsSpec()))
                    .using(
                        SizeTransform(clip = false) { _, _ ->
                            motionScheme.defaultSpatialSpec()
                        }
                    )
            },
            label = "analyzing_copy_switch"
        ) { followUp ->
            Text(
                text = if (followUp) "快好了，正在对齐重音" else "正在逐词分析发音与语调",
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        for (dotIndex in 0..2) {
            Text(
                text = ".",
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
                modifier = Modifier.graphicsLayer {
                    val angle = (phaseState.value - dotIndex * 0.22f) * 2.0 * PI
                    alpha = 0.22f + 0.78f * ((sin(angle).toFloat() + 1f) * 0.5f)
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AccentRecordButton(
    dockState: RecordingDockState,
    buttonHeight: Dp,
    iconSize: Dp,
    onClick: () -> Unit
) {
    val motionScheme = MaterialTheme.motionScheme
    val isAnalyzing = dockState == RecordingDockState.ANALYZING

    val containerColor by animateColorAsState(
        targetValue = when (dockState) {
            RecordingDockState.RECORDING -> MaterialTheme.colorScheme.tertiary
            RecordingDockState.ANALYZING -> MaterialTheme.colorScheme.surfaceContainerLow
            RecordingDockState.IDLE, RecordingDockState.REPLAY_READY -> MaterialTheme.colorScheme.primary
        },
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "record_button_container_color"
    )
    val contentColor by animateColorAsState(
        targetValue = when (dockState) {
            RecordingDockState.RECORDING -> MaterialTheme.colorScheme.onTertiary
            RecordingDockState.ANALYZING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            RecordingDockState.IDLE, RecordingDockState.REPLAY_READY -> MaterialTheme.colorScheme.onPrimary
        },
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "record_button_content_color"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isAnalyzing) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
        } else {
            Color.Transparent
        },
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "record_button_border_color"
    )

    Button(
        onClick = onClick,
        enabled = !isAnalyzing,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor,
            disabledContentColor = contentColor
        ),
        border = BorderStroke(width = 2.dp, color = borderColor),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
        modifier = Modifier
            .height(buttonHeight)
            .testTag("accent_record_button")
    ) {
        AnimatedContent(
            targetState = dockState,
            transitionSpec = {
                (fadeIn(animationSpec = motionScheme.fastEffectsSpec()) +
                    scaleIn(initialScale = 0.92f, animationSpec = motionScheme.fastSpatialSpec()))
                    .togetherWith(
                        fadeOut(animationSpec = motionScheme.fastEffectsSpec()) +
                            scaleOut(targetScale = 0.92f, animationSpec = motionScheme.fastSpatialSpec())
                    )
                    .using(
                        SizeTransform(clip = false) { _, _ ->
                            motionScheme.fastSpatialSpec()
                        }
                    )
            },
            label = "record_button_content"
        ) { state ->
            val recording = state == RecordingDockState.RECORDING
            val analyzing = state == RecordingDockState.ANALYZING
            val actionLabel = when (state) {
                RecordingDockState.RECORDING -> "结束并评分"
                RecordingDockState.ANALYZING -> "评分中…"
                RecordingDockState.IDLE, RecordingDockState.REPLAY_READY -> "开始跟读"
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = when {
                        analyzing -> "正在分析发音"
                        recording -> "结束并评分"
                        else -> "开始跟读"
                    },
                    modifier = Modifier.size(iconSize)
                )
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun MinimalAccentSwitcher(
    selected: AccentType,
    onSelect: (AccentType) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .height(40.dp)
            .testTag("accent_toggle_row")
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AccentType.entries.forEach { accent ->
                val active = selected == accent
                Surface(
                    color = if (active) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { onSelect(accent) }
                        .testTag("accent_option_${accent.code.lowercase()}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = accent.code,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (active) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhraseLibraryBottomSheet(
    selectedLevel: PhraseLevel,
    selectedPhrase: PracticePhrase,
    isCustomActive: Boolean,
    masteredTexts: Set<String>,
    bestBands: Map<String, ScoreBand>,
    phraseProgressByText: Map<String, PhraseProgress>,
    onSelectLevel: (PhraseLevel) -> Unit,
    onSelectPhrase: (PracticePhrase) -> Unit,
    onOpenCustom: () -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = LocalSemanticScoreColors.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val groupedPhrases = remember(selectedLevel, phraseProgressByText) {
        val phrasesForLevel = CurriculumCatalog.phrases.filter { it.level == selectedLevel }
        groupPhrasesByLearningState(phrasesForLevel, phraseProgressByText)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "选择练习句",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(onClick = onOpenCustom) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("自定义句")
                }
            }

            // Level segmented tabs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PhraseLevel.entries.forEach { level ->
                    val active = selectedLevel == level
                    Surface(
                        color = if (active) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            1.dp,
                            if (active) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { onSelectLevel(level) }
                            .testTag("level_chip_${level.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = level.labelZh,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                groupedPhrases.forEachIndexed { groupIndex, group ->
                    item(key = "group_header_${selectedLevel.name}_${group.state.name}") {
                        Text(
                            text = "${group.state.labelZh} · ${group.phrases.size}",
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
                                .testTag("phrase_group_header_${group.state.name.lowercase()}")
                        )
                    }

                    items(group.phrases, key = { it.id }) { phrase ->
                        val isCurrent = !isCustomActive && selectedPhrase.id == phrase.id
                        val progress = phraseProgressByText[phrase.englishText]
                        val isMastered = phrase.englishText in masteredTexts
                        val bestBand = bestBands[phrase.englishText]
                        Surface(
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLowest
                            },
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(
                                1.dp,
                                if (isCurrent) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { onSelectPhrase(phrase) }
                                .testTag("phrase_card_${phrase.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (!isMastered && bestBand != null) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(semantic.colorFor(bestBand.tier))
                                            )
                                        }
                                        Text(
                                            text = phrase.titleZh,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isMastered) {
                                            Surface(
                                                color = semantic.containerColorFor(BandTier.GOOD),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = "已达标",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = semantic.colorFor(BandTier.GOOD),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = phrase.englishText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (
                                        progress != null &&
                                        progress.state == PhraseLearningState.PRACTICED &&
                                        progress.bestScore != null &&
                                        progress.attemptCount > 0
                                    ) {
                                        Text(
                                            text = "最佳 ${progress.bestScore} 分 · 练过 ${progress.attemptCount} 次",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = JetBrainsMonoFontFamily
                                            ),
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                    }
                                }
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "当前选中",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PronunciationReportCard(
    report: PronunciationReport,
    settings: UserSettings,
    mastery: PhraseMastery,
    hasUserRecording: Boolean,
    userRecordingSec: Float,
    isPlayingDemo: Boolean,
    isLoadingDemoTts: Boolean,
    isReplayingUser: Boolean,
    onReplayUserRecording: () -> Unit,
    selectedWord: WordFeedback?,
    onSelectWord: (WordFeedback) -> Unit,
    onPlayWord: (String) -> Unit,
    onNextPhrase: () -> Unit,
    onPlayDemo: () -> Unit,
    onStartFluencyDrill: () -> Unit,
    onFocusWeakestWord: () -> Unit,
    animateScoreReveal: Boolean = false,
    scoreRevealDelayMillis: Long = 0L,
    onScoreRevealComplete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val semantic = LocalSemanticScoreColors.current
    val overallBand = scoreBand(report.overallScore)
    val weakestDimension = weakestScoreDimension(report)
    val focusSentence = remember(report) { buildReportFocusSentence(report) }
    val reducedMotion = isSystemReducedMotionEnabled(context)
    var skipRevealSignal by remember { mutableIntStateOf(0) }
    val skipScoreReveal: () -> Unit = {
        skipRevealSignal += 1
        onScoreRevealComplete?.invoke()
    }

    fun actionForDimension(dim: ScoreDimension): Pair<String, () -> Unit> = when (dim) {
        ScoreDimension.ACCURACY -> "逐词纠错" to onFocusWeakestWord
        ScoreDimension.FLUENCY -> "流利度专练" to onStartFluencyDrill
        ScoreDimension.INTONATION, ScoreDimension.RHYTHM -> "影子跟读（听示范）" to onPlayDemo
    }

    val (primaryActionLabel, primaryActionClick) = when {
        mastery.status == MasteryStatus.MASTERED -> "下一句" to onNextPhrase
        mastery.status == MasteryStatus.BLOCKED -> {
            val blockedDim = ScoreDimension.entries
                .firstOrNull { it.labelZh == mastery.blockedLabel }
                ?: weakestDimension
            actionForDimension(blockedDim)
        }
        report.overallScore < FLOOR_LINE -> "先听示范" to onPlayDemo
        else -> actionForDimension(weakestDimension)
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pronunciation_report_card")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            // Pinned top focus section: weakest word + weakest dimension + A/B audio comparison
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("report_focus_section")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "值得重练的点",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = focusSentence,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("report_focus_text")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = if (isPlayingDemo) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLowest
                            },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isPlayingDemo) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable(
                                    enabled = !isLoadingDemoTts,
                                    role = Role.Button,
                                    onClick = onPlayDemo
                                )
                                .testTag("report_focus_play_demo_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                            ) {
                                if (isLoadingDemoTts) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "合成中…",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isPlayingDemo) {
                                            Icons.Rounded.Stop
                                        } else {
                                            Icons.AutoMirrored.Rounded.VolumeUp
                                        },
                                        contentDescription = if (isPlayingDemo) "停止示范" else "听示范",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (isPlayingDemo) "停止示范" else "听示范",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isPlayingDemo) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Surface(
                            color = if (isReplayingUser) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLowest
                            },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isReplayingUser) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable(
                                    enabled = hasUserRecording,
                                    role = Role.Button,
                                    onClick = onReplayUserRecording
                                )
                                .testTag("report_focus_play_mine_button")
                        ) {
                            val mineContentColor = when {
                                !hasUserRecording -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                isReplayingUser -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(
                                    imageVector = if (isReplayingUser) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isReplayingUser) "停止回放我的录音" else "听我的",
                                    tint = if (hasUserRecording) MaterialTheme.colorScheme.primary else mineContentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isReplayingUser) "停止回放" else "听我的",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = mineContentColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                AnimatedScoreRing(
                    score = report.overallScore,
                    animateFromZero = animateScoreReveal,
                    startDelayMillis = scoreRevealDelayMillis,
                    useHandwrittenDigits = true,
                    skipRevealSignal = skipRevealSignal,
                    onRevealAnimationComplete = onScoreRevealComplete
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DimensionScoreBar(
                        label = "音素准确",
                        score = report.accuracyScore,
                        isWeakest = weakestDimension == ScoreDimension.ACCURACY
                    )
                    DimensionScoreBar(
                        label = "语流连贯",
                        score = report.fluencyScore,
                        isWeakest = weakestDimension == ScoreDimension.FLUENCY,
                        onClick = onStartFluencyDrill,
                        modifier = Modifier.testTag("fluency_dimension_row")
                    )
                    DimensionScoreBar(
                        label = "语调自然",
                        score = report.intonationScore,
                        isWeakest = weakestDimension == ScoreDimension.INTONATION
                    )
                    DimensionScoreBar(
                        label = "重音节奏",
                        score = report.rhythmScore,
                        isWeakest = weakestDimension == ScoreDimension.RHYTHM
                    )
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
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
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

            when (mastery.status) {
                MasteryStatus.MASTERED -> {
                    val statusText = if (mastery.viaStreak) {
                        "✓ 已达标，这句可以过关了，连续两次达标，稳了"
                    } else {
                        "✓ 已达标，这句可以过关了"
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelLarge,
                        color = semantic.colorFor(BandTier.GOOD)
                    )
                }
                MasteryStatus.ONE_MORE -> {
                    Text(
                        text = "还差一次 ≥80 就能过关",
                        style = MaterialTheme.typography.labelLarge,
                        color = semantic.colorFor(BandTier.FAIR)
                    )
                }
                MasteryStatus.BLOCKED -> {
                    val blocked = mastery.blockedLabel ?: weakestDimension.labelZh
                    Text(
                        text = "总分够了，但『$blocked』还没过 60 的线",
                        style = MaterialTheme.typography.labelLarge,
                        color = semantic.colorFor(BandTier.NEEDS_WORK)
                    )
                }
                MasteryStatus.NONE -> {
                    Text(
                        text = "达标标准：总分 ≥80，且四项都 ≥60",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            Button(
                onClick = primaryActionClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("report_primary_action_button")
            ) {
                Text(text = primaryActionLabel)
            }

            if (report.transcript.isNotBlank() || hasUserRecording) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "你的发音",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                        if (report.transcript.isNotBlank()) {
                            Text(
                                text = "“${report.transcript}”",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (hasUserRecording) {
                        Spacer(modifier = Modifier.width(10.dp))
                        ReplayRecordingPill(
                            isPlaying = isReplayingUser,
                            durationSec = userRecordingSec,
                            onClick = onReplayUserRecording,
                            modifier = Modifier.testTag("replay_user_recording_button")
                        )
                    }
                }
            }

            if (report.summaryFeedback.isNotBlank()) {
                Text(
                    text = report.summaryFeedback,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (report.wordFeedbacks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "逐词音标诊断 · 点击查音",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        report.wordFeedbacks.forEach { wf ->
                            val (bg, fg) = when (wf.rating) {
                                WordRating.GOOD -> semantic.goodContainer to semantic.good
                                WordRating.FAIR -> semantic.fairContainer to semantic.fair
                                WordRating.NEEDS_WORK -> semantic.needsWorkContainer to semantic.needsWork
                            }
                            Surface(
                                color = bg,
                                shape = RoundedCornerShape(8.dp),
                                border = if (selectedWord == wf) BorderStroke(1.dp, fg) else null,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSelectWord(wf) }
                            ) {
                                Text(
                                    text = wf.word,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = fg,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = selectedWord != null) {
                        selectedWord?.let { wf ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = wf.word,
                                                style = MaterialTheme.typography.titleSmall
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
                                        Text(
                                            text = wf.tip.ifBlank { "发音清晰自然。" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { onPlayWord(wf.word) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = "朗读单词 ${wf.word}",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // Quiet hairline usage footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${report.usage.modelName} · ${formatCompactTokens(report.usage.totalTokens)} tok",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.outline
                )
                Text(
                    text = settings.formatCost(report.usage.costUsd),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "本分数为 AI 单句跟读评分，只看发音四项，与雅思等考试成绩无关。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
            }

            if (animateScoreReveal && !reducedMotion) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = "跳过分数揭晓动画",
                            onClick = skipScoreReveal
                        )
                        .testTag("score_reveal_skip_overlay")
                )
            }
        }
    }
}

@Composable
private fun ReplayRecordingPill(
    isPlaying: Boolean,
    durationSec: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pillHeight: Dp = 36.dp
) {
    Surface(
        color = if (isPlaying) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(50),
        border = BorderStroke(
            width = 1.dp,
            color = if (isPlaying) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier
            .height(pillHeight)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "停止回放我的录音" else "回放我的录音",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (isPlaying) {
                    "停止回放"
                } else {
                    "听我的录音 ${"%.1f".format(durationSec)}s"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (isPlaying) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

@Composable
private fun RetryScoringPill(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pillHeight: Dp = 32.dp
) {
    val containerColor = if (enabled) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }
    val borderColor = if (enabled) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(50),
        border = BorderStroke(width = 1.dp, color = borderColor),
        modifier = modifier
            .height(pillHeight)
            .clip(RoundedCornerShape(50))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "重新评分",
                tint = if (enabled) MaterialTheme.colorScheme.primary else contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "重新评分",
                style = MaterialTheme.typography.labelMedium,
                color = contentColor
            )
        }
    }
}

private class BelowCardPopupPositionProvider(
    private val verticalGapPx: Int,
    private val horizontalMarginPx: Int,
    private val topSafeMarginPx: Int,
    private val dockSafeReservePx: Int,
    private val studioBottomInWindowPx: Int?
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val desiredX = anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
        val maxX = (windowSize.width - popupContentSize.width - horizontalMarginPx).coerceAtLeast(0)
        val minX = horizontalMarginPx.coerceAtMost(maxX)
        val x = desiredX.coerceIn(minX, maxX)

        val safeBottom = (studioBottomInWindowPx ?: windowSize.height) - dockSafeReservePx
        val maxY = (safeBottom - popupContentSize.height).coerceAtLeast(topSafeMarginPx)
        val desiredY = anchorBounds.bottom + verticalGapPx
        val y = desiredY.coerceIn(topSafeMarginPx, maxY)

        return IntOffset(x, y)
    }
}

@Composable
private fun WordLookupPopupCard(
    word: String,
    state: WordLookupState,
    isPlayingAudio: Boolean,
    isLoadingAudio: Boolean,
    onPlayAudio: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ipaText = (state as? WordLookupState.Success)?.result?.ipa.orEmpty()

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 8.dp,
        modifier = modifier.testTag("word_lookup_popup")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = word,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("word_lookup_title")
                    )
                    if (ipaText.isNotBlank()) {
                        Text(
                            text = ipaText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("word_lookup_ipa")
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("word_lookup_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭单词卡片",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            when (state) {
                WordLookupState.Idle -> Unit
                is WordLookupState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .padding(vertical = 4.dp)
                            .testTag("word_lookup_loading")
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "正在结合本句查询释义…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is WordLookupState.Success -> {
                    Text(
                        text = state.result.meaningZh,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("word_lookup_meaning")
                    )
                    if (state.result.tipZh.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 3.dp)
                                    .width(2.dp)
                                    .height(12.dp)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
                            )
                            Text(
                                text = state.result.tipZh,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("word_lookup_tip")
                            )
                        }
                    }
                }
                is WordLookupState.Error -> {
                    Text(
                        text = state.message.ifBlank { "释义获取失败" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("word_lookup_error")
                    )
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (isPlayingAudio) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isPlayingAudio) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = !isLoadingAudio, onClick = onPlayAudio)
                        .testTag("word_lookup_play_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isLoadingAudio) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "合成中…",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlayingAudio) {
                                    Icons.Rounded.Stop
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                },
                                contentDescription = if (isPlayingAudio) "停止发音" else "听发音",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isPlayingAudio) "停止发音" else "听发音",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (state is WordLookupState.Error) {
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(34.dp)
                            .testTag("word_lookup_retry_button")
                    ) {
                        Text(
                            text = "重试",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

