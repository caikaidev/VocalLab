package im.kaiye.vocalab.ui.screens

import im.kaiye.vocalab.ui.components.LocalGlassBottomInset
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ripple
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.core.PhraseImportParseResult
import im.kaiye.vocalab.core.shouldShowPublicKeyOnboardingCard
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.CurriculumCatalog
import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PhraseScenarioMapping
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PronunciationReport
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.data.model.WordFeedback
import im.kaiye.vocalab.data.model.WordRating
import im.kaiye.vocalab.ui.FLUENCY_DRILL_TEMP_AUDIO_KEY
import im.kaiye.vocalab.ui.PhraseImportDialogState
import im.kaiye.vocalab.ui.USER_ACCENT_AUDIO_KEY
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.WordLookupState
import im.kaiye.vocalab.ui.components.AnalyzingSketchWaveform
import im.kaiye.vocalab.ui.components.AnimatedScoreRing
import im.kaiye.vocalab.ui.components.BandTier
import im.kaiye.vocalab.ui.components.CfTranscribeReportSummarySection
import im.kaiye.vocalab.ui.components.LiveWaveformBars
import im.kaiye.vocalab.ui.components.MicPermissionCard
import im.kaiye.vocalab.ui.components.PROGRESS_SCORE_DELTA
import im.kaiye.vocalab.ui.components.PhraseLearningState
import im.kaiye.vocalab.ui.components.PhraseMastery
import im.kaiye.vocalab.ui.components.PhraseProgress
import im.kaiye.vocalab.ui.components.PronunciationReportBottomSheet
import im.kaiye.vocalab.ui.components.PublicKeyOnboardingCard
import im.kaiye.vocalab.ui.components.ReportActionButtons
import im.kaiye.vocalab.ui.components.ReportAudioComparisonRow
import im.kaiye.vocalab.ui.components.ReportBandAndInterpretation
import im.kaiye.vocalab.ui.components.ReportDimensionBarsColumn
import im.kaiye.vocalab.ui.components.ReportFocusPointSection
import im.kaiye.vocalab.ui.components.ReportIntelligibilityRow
import im.kaiye.vocalab.ui.components.ReportMasteryStatusText
import im.kaiye.vocalab.ui.components.ReportPrimaryActionKind
import im.kaiye.vocalab.ui.components.ReportSummaryFeedbackSection
import im.kaiye.vocalab.ui.components.ReportTranscriptSection
import im.kaiye.vocalab.ui.components.ReportUsageFooter
import im.kaiye.vocalab.ui.components.ReportWordFeedbackSection
import im.kaiye.vocalab.ui.components.ScoreBand
import im.kaiye.vocalab.ui.components.StudioPracticeMode
import im.kaiye.vocalab.ui.components.TypingPracticeCardContent
import im.kaiye.vocalab.ui.components.WordHit
import im.kaiye.vocalab.ui.components.buildReportFocusSentence
import im.kaiye.vocalab.ui.components.colorFor
import im.kaiye.vocalab.ui.components.computeIntelligibility
import im.kaiye.vocalab.ui.components.containerColorFor
import im.kaiye.vocalab.ui.components.recordingCountdownLabel
import im.kaiye.vocalab.ui.components.groupPhrasesByLearningState
import im.kaiye.vocalab.ui.components.hitTestWordAtPosition
import im.kaiye.vocalab.ui.components.resolveReportPrimaryAction
import im.kaiye.vocalab.ui.components.scoreBand
import im.kaiye.vocalab.ui.components.weakestScoreDimension
import im.kaiye.vocalab.core.normalizeVocabularyWordKey
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalOpticalSurfaceTokens
import im.kaiye.vocalab.ui.theme.LocalSemanticScoreColors
import im.kaiye.vocalab.ui.theme.OpticalFolioCard
import im.kaiye.vocalab.ui.theme.OpticalGlassSurface
import im.kaiye.vocalab.ui.theme.opticalElevationShadow
import im.kaiye.vocalab.ui.theme.opticalSpecularBorder
import im.kaiye.vocalab.ui.theme.tactilePressScale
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
    val allPhrases by viewModel.allPhrases.collectAsStateWithLifecycle()
    val importedPhraseIds by viewModel.importedPhraseIds.collectAsStateWithLifecycle()
    val phraseImportDialogState by viewModel.phraseImportDialogState.collectAsStateWithLifecycle()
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
    val recordingMaxSec by viewModel.recordingMaxSeconds.collectAsStateWithLifecycle()
    val playingKey by viewModel.playingAudioKey.collectAsStateWithLifecycle()
    val ttsLoadingKey by viewModel.ttsLoadingKey.collectAsStateWithLifecycle()
    val slowMode by viewModel.slowSpeechMode.collectAsStateWithLifecycle()
    val hasUserRecording by viewModel.hasLatestAccentRecording.collectAsStateWithLifecycle()
    val userRecordingSec by viewModel.latestAccentDurationSec.collectAsStateWithLifecycle()
    val phraseMastery by viewModel.phraseMastery.collectAsStateWithLifecycle()
    val masteredTexts by viewModel.masteredTargetTexts.collectAsStateWithLifecycle()
    val bestBands by viewModel.bestBandByText.collectAsStateWithLifecycle()
    val phraseProgressByText by viewModel.phraseProgressByText.collectAsStateWithLifecycle()
    val apiConnectionState by viewModel.apiConnectionState.collectAsStateWithLifecycle()
    val publicKeyOnboardingDismissed by viewModel.publicKeyOnboardingDismissed.collectAsStateWithLifecycle()
    val showPublicKeyOnboarding = shouldShowPublicKeyOnboardingCard(
        connectionState = apiConnectionState,
        dismissed = publicKeyOnboardingDismissed
    )
    val wordLookupState by viewModel.wordLookupState.collectAsStateWithLifecycle()
    val vocabularyEntries by viewModel.vocabularyEntries.collectAsStateWithLifecycle()
    val fluencyDrillSession by viewModel.fluencyDrillSession.collectAsStateWithLifecycle()
    val accuracyDrillSession by viewModel.accuracyDrillSession.collectAsStateWithLifecycle()
    val dailyTargetRevealed by viewModel.dailyTargetRevealed.collectAsStateWithLifecycle()
    val isDrillRecording by viewModel.drillRecordingActive.collectAsStateWithLifecycle()
    val hasDrillTempRecording by viewModel.hasDrillTempRecording.collectAsStateWithLifecycle()
    val drillTempDurationSec by viewModel.drillTempDurationSec.collectAsStateWithLifecycle()
    val drillError by viewModel.drillError.collectAsStateWithLifecycle()
    val studioPracticeMode by viewModel.studioPracticeMode.collectAsStateWithLifecycle()
    val typingState by viewModel.typingState.collectAsStateWithLifecycle()
    val isTypingMode = studioPracticeMode == StudioPracticeMode.TYPING
    val isDailyPhrase = customSentence.isBlank() && selectedPhrase.level == PhraseLevel.DAILY
    val isDailyHidden = isDailyPhrase && !dailyTargetRevealed
    // The target sentence is fixed for the running recording / scoring; switching is blocked.
    val phraseSwitchLocked = isRecording || isAnalyzing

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
    var showPasteJsonDialog by remember { mutableStateOf(false) }
    var pasteJsonDraft by remember { mutableStateOf("") }
    var pendingDeleteImportedPhrase by remember { mutableStateOf<PracticePhrase?>(null) }
    var selectedWordTip by remember(report) { mutableStateOf<WordFeedback?>(null) }
    var showPhraseDetails by remember(selectedPhrase.id) { mutableStateOf(false) }

    val motionScheme = MaterialTheme.motionScheme
    val reportSlideOffsetPx = with(LocalDensity.current) { 24.dp.roundToPx() }
    val activeReport = report?.takeIf { !isAnalyzing && !isRecording && !accentScoreFailed }
    var sawAnalyzing by remember { mutableStateOf(false) }
    var displayedReport by remember { mutableStateOf(activeReport) }
    var reportCardVisible by remember { mutableStateOf(activeReport != null) }
    var lastSettledReport by remember { mutableStateOf(activeReport) }
    var showReportSheet by remember { mutableStateOf(false) }
    var sheetReport by remember { mutableStateOf<PronunciationReport?>(null) }
    var sheetRevealPending by remember { mutableStateOf(false) }
    var revealedReportRef by remember { mutableStateOf<PronunciationReport?>(activeReport) }

    val dismissReportSheet: () -> Unit = {
        sheetReport?.let { revealedReportRef = it }
        sheetRevealPending = false
        showReportSheet = false
    }

    LaunchedEffect(isAnalyzing, accentScoreFailed) {
        if (isAnalyzing) {
            sawAnalyzing = true
        } else if (accentScoreFailed) {
            sawAnalyzing = false
        }
    }

    LaunchedEffect(activeReport, fluencyDrillSession, accuracyDrillSession) {
        if (activeReport == null) {
            reportCardVisible = false
            showReportSheet = false
            sheetRevealPending = false
        } else if (fluencyDrillSession != null || accuracyDrillSession != null) {
            displayedReport = activeReport
            reportCardVisible = true
            showReportSheet = false
        } else if (activeReport === lastSettledReport && reportCardVisible) {
            sawAnalyzing = false
        } else {
            val isFreshScore = sawAnalyzing || activeReport !== lastSettledReport
            sawAnalyzing = false
            if (isFreshScore) {
                delay(REPORT_ENTRANCE_DELAY_MS)
                displayedReport = activeReport
                lastSettledReport = activeReport
                reportCardVisible = true
                sheetReport = activeReport
                sheetRevealPending = activeReport !== revealedReportRef
                showReportSheet = true
            } else {
                displayedReport = activeReport
                reportCardVisible = true
            }
        }
    }

    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        val action = pendingMicAction
        pendingMicAction = null
        if (granted) {
            action?.invoke()
        }
    }
    val runWithMicPermission: (() -> Unit) -> Unit = { action ->
        if (hasMicPermission) {
            action()
        } else {
            pendingMicAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importPhrasesFromUri(uri)
        }
    }

    val currentIndex = remember(selectedPhrase, allPhrases) {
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

    val playDemoAction: () -> Unit = {
        viewModel.playSpeech(
            audioKey = demoAudioKey,
            text = targetSentence,
            label = targetTitle
        )
    }
    val playWordAction: (String) -> Unit = { word ->
        viewModel.playSpeech(
            audioKey = "word_${word.lowercase()}",
            text = word,
            label = "单词 · $word"
        )
    }
    val nextPhraseAction: () -> Unit = {
        if (allPhrases.isNotEmpty() && !phraseSwitchLocked) {
            val next = (currentIndex + 1) % allPhrases.size
            viewModel.selectPhrase(allPhrases[next])
        }
    }
    val mappedDialogueScenario = remember(selectedPhrase.id, customSentence, CurriculumCatalog.scenarios) {
        if (customSentence.isBlank()) {
            PhraseScenarioMapping.scenarioForPhrase(selectedPhrase.id)
        } else {
            null
        }
    }
    val chatAboutTopicAction: (() -> Unit)? = if (mappedDialogueScenario != null) {
        {
            dismissReportSheet()
            viewModel.startDialogueFromPhrase(selectedPhrase)
        }
    } else {
        null
    }
    val startFluencyDrillForReport: (PronunciationReport) -> Unit = { targetReport ->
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
            entryFluencyScore = targetReport.fluencyScore
        )
    }
    val startAccuracyDrillForReport: (PronunciationReport) -> Unit = { targetReport ->
        viewModel.startAccuracyDrill(currentReport = targetReport)
    }
    val focusWeakestWordForReport: (PronunciationReport) -> Unit = { targetReport ->
        val weakestWord = targetReport.wordFeedbacks.maxByOrNull { wf ->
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
    }

    val activeSheetReport = sheetReport
    if (!isTypingMode &&
        showReportSheet &&
        activeSheetReport != null &&
        fluencyDrillSession == null &&
        accuracyDrillSession == null
    ) {
        PronunciationReportBottomSheet(
            report = activeSheetReport,
            settings = settings,
            mastery = phraseMastery,
            hasUserRecording = hasUserRecording,
            isPlayingDemo = playingKey == demoAudioKey,
            isLoadingDemoTts = ttsLoadingKey == demoAudioKey,
            isReplayingUser = playingKey == USER_ACCENT_AUDIO_KEY,
            onReplayUserRecording = { viewModel.playUserAccentRecording() },
            selectedWord = selectedWordTip,
            onSelectWord = { selectedWordTip = it },
            onPlayWord = playWordAction,
            onNextPhrase = {
                dismissReportSheet()
                nextPhraseAction()
            },
            onPlayDemo = playDemoAction,
            onStartAccuracyDrill = {
                dismissReportSheet()
                startAccuracyDrillForReport(activeSheetReport)
            },
            onStartFluencyDrill = {
                dismissReportSheet()
                startFluencyDrillForReport(activeSheetReport)
            },
            onFocusWeakestWord = { focusWeakestWordForReport(activeSheetReport) },
            onChatAboutTopic = chatAboutTopicAction,
            animateScoreReveal = sheetRevealPending,
            scoreRevealDelayMillis = if (sheetRevealPending) SCORE_RING_REVEAL_DELAY_MS else 0L,
            onScoreRevealComplete = {
                revealedReportRef = activeSheetReport
                sheetRevealPending = false
            },
            onDismiss = dismissReportSheet
        )
    }

    var showReadings by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (showReadings) ReadingLibrary(viewModel.readingStore, viewModel::readingFeedback) { showReadings = false }
    if (showPhraseSheet) {
        PhraseLibraryBottomSheet(
            allPhrases = allPhrases,
            importedPhraseIds = importedPhraseIds,
            selectedLevel = selectedLevel,
            selectedPhrase = selectedPhrase,
            isCustomActive = customSentence.isNotBlank(),
            masteredTexts = masteredTexts,
            bestBands = bestBands,
            phraseProgressByText = phraseProgressByText,
            onSelectLevel = { viewModel.selectLevel(it) },
            onSelectPhrase = { phrase ->
                if (!phraseSwitchLocked) {
                    viewModel.selectPhrase(phrase)
                }
                showPhraseSheet = false
            },
            onOpenCustom = {
                showPhraseSheet = false
                customInputDraft = customSentence
                showCustomDialog = true
            },
            onReadings = { showPhraseSheet = false; showReadings = true },
            onImportFile = {
                importJsonLauncher.launch(arrayOf("application/json", "text/plain"))
            },
            onOpenPasteJson = {
                pasteJsonDraft = ""
                showPasteJsonDialog = true
            },
            onRequestDeleteImported = { phrase ->
                pendingDeleteImportedPhrase = phrase
            },
            onDismiss = { showPhraseSheet = false }
        )
    }

    if (showPasteJsonDialog) {
        AlertDialog(
            onDismissRequest = { showPasteJsonDialog = false },
            title = { Text("粘贴 JSON 语料") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "支持顶层 JSON 数组 [...] 或 {\"phrases\":[...]}，每条需包含 englishText、chineseMeaning、titleZh。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pasteJsonDraft,
                        onValueChange = { pasteJsonDraft = it },
                        label = { Text("JSON 内容") },
                        placeholder = { Text("[{\"titleZh\":\"...\",\"englishText\":\"...\",\"chineseMeaning\":\"...\"}]") },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("paste_json_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val draft = pasteJsonDraft
                        showPasteJsonDialog = false
                        viewModel.importPhrasesFromJsonText(draft)
                    },
                    enabled = pasteJsonDraft.isNotBlank(),
                    modifier = Modifier.testTag("paste_json_parse_button")
                ) {
                    Text("解析并预览")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteJsonDialog = false }) {
                    Text("取消")
                }
            },
            modifier = Modifier.testTag("paste_json_dialog")
        )
    }

    when (val importState = phraseImportDialogState) {
        PhraseImportDialogState.Hidden -> Unit
        PhraseImportDialogState.Parsing -> {
            AlertDialog(
                onDismissRequest = { viewModel.dismissPhraseImportDialog() },
                title = { Text("正在解析语料") },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text(
                            text = "正在后台解析与校验 JSON，请稍候…",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissPhraseImportDialog() }) {
                        Text("取消")
                    }
                }
            )
        }
        is PhraseImportDialogState.Error -> {
            AlertDialog(
                onDismissRequest = { viewModel.dismissPhraseImportDialog() },
                title = { Text("无法导入语料") },
                text = {
                    Text(
                        text = importState.messageZh,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(onClick = { viewModel.dismissPhraseImportDialog() }) {
                        Text("知道了")
                    }
                },
                modifier = Modifier.testTag("phrase_import_error_dialog")
            )
        }
        is PhraseImportDialogState.Preview -> {
            PhraseImportPreviewDialog(
                result = importState.result,
                onConfirm = { viewModel.confirmPhraseImport() },
                onDismiss = { viewModel.dismissPhraseImportDialog() }
            )
        }
    }

    pendingDeleteImportedPhrase?.let { targetPhrase ->
        AlertDialog(
            onDismissRequest = { pendingDeleteImportedPhrase = null },
            title = { Text("删除导入语料") },
            text = {
                Text(
                    text = "确定删除「${targetPhrase.titleZh}」吗？删除后将从句子库与磨耳朵听单移除，已有的练习记录会保留。"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteImportedPhrase(targetPhrase.id)
                        pendingDeleteImportedPhrase = null
                    },
                    modifier = Modifier.testTag("confirm_delete_imported_phrase_button")
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteImportedPhrase = null }) {
                    Text("取消")
                }
            },
            modifier = Modifier.testTag("delete_imported_phrase_dialog")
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

    val glassBottomInset = LocalGlassBottomInset.current
    val glassBottomInsetPx = with(LocalDensity.current) { glassBottomInset.roundToPx() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                // Popups must stay clear of the glass bottom bar that overlaps this page.
                studioBottomInWindowPx = coords.boundsInWindow().bottom.roundToInt() - glassBottomInsetPx
            }
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 6.dp,
                end = 16.dp,
                bottom = (if (isTypingMode || isDailyHidden) 28.dp else 150.dp) + glassBottomInset
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 0. Public build self-provided API Key onboarding card (T51 / Issue #74)
            if (showPublicKeyOnboarding) {
                item(key = "accent_public_key_onboarding_card") {
                    PublicKeyOnboardingCard(
                        onGoFillKey = { viewModel.openApiKeyBindingSettings() },
                        onDismiss = { viewModel.dismissPublicKeyOnboarding() }
                    )
                }
            }

            // 2. Hero Editorial Folio Practice Card (with 1-tap prev/next cycling & inline TTS)
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            phraseCardWidthPx = coords.size.width
                        }
                ) {
                    OpticalFolioCard(
                        shape = MaterialTheme.shapes.large,
                        elevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val headerOptics = LocalOpticalSurfaceTokens.current
                        val headerPillFill = if (headerOptics.isDark) {
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.56f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.86f)
                        }
                        val headerPillBorder = BorderStroke(
                            width = 0.75.dp,
                            color = if (headerOptics.isDark) {
                                headerOptics.specularTop
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
                            }
                        )
                        val headerDividerColor = if (headerOptics.isDark) {
                            headerOptics.specularTop
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                        }
                        // Unified 34dp capsule header: library selector + paired stepper + mode toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                val pickerInteraction = remember { MutableInteractionSource() }
                                Surface(
                                    color = headerPillFill,
                                    shape = RoundedCornerShape(50),
                                    border = headerPillBorder,
                                    modifier = Modifier
                                        .height(34.dp)
                                        .tactilePressScale(pickerInteraction, pressedScale = 0.96f)
                                        .clip(RoundedCornerShape(50))
                                        .clickable(
                                            interactionSource = pickerInteraction,
                                            indication = ripple(bounded = true),
                                            enabled = !phraseSwitchLocked
                                        ) { showPhraseSheet = true }
                                        .testTag("open_phrase_picker_button")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        modifier = Modifier.padding(start = 11.dp, end = 8.dp)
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
                                            color = if (phraseSwitchLocked) {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "选择练习句库",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                alpha = if (phraseSwitchLocked) 0.5f else 1f
                                            ),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (customSentence.isNotBlank()) {
                                    val returnInteraction = remember { MutableInteractionSource() }
                                    Surface(
                                        color = headerPillFill,
                                        shape = RoundedCornerShape(50),
                                        border = headerPillBorder,
                                        modifier = Modifier
                                            .height(34.dp)
                                            .tactilePressScale(returnInteraction, pressedScale = 0.95f)
                                            .clip(RoundedCornerShape(50))
                                            .clickable(
                                                interactionSource = returnInteraction,
                                                indication = ripple(bounded = true),
                                                enabled = !phraseSwitchLocked
                                            ) { viewModel.clearCustomSentence() }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 11.dp)
                                        ) {
                                            Text(
                                                text = "返回句库",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (phraseSwitchLocked) {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                }
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        color = headerPillFill,
                                        shape = RoundedCornerShape(50),
                                        border = headerPillBorder,
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            val prevInteraction = remember { MutableInteractionSource() }
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .width(34.dp)
                                                    .fillMaxHeight()
                                                    .tactilePressScale(prevInteraction, pressedScale = 0.90f)
                                                    .clickable(
                                                        interactionSource = prevInteraction,
                                                        indication = ripple(bounded = true),
                                                        enabled = !phraseSwitchLocked
                                                    ) {
                                                        val prev = (currentIndex - 1 + allPhrases.size) % allPhrases.size
                                                        viewModel.selectPhrase(allPhrases[prev])
                                                    }
                                                    .testTag("prev_phrase_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                                    contentDescription = "上一句",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                        alpha = if (phraseSwitchLocked) 0.38f else 1f
                                                    ),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .width(0.75.dp)
                                                    .height(14.dp)
                                                    .background(headerDividerColor)
                                            )
                                            val nextInteraction = remember { MutableInteractionSource() }
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .width(34.dp)
                                                    .fillMaxHeight()
                                                    .tactilePressScale(nextInteraction, pressedScale = 0.90f)
                                                    .clickable(
                                                        interactionSource = nextInteraction,
                                                        indication = ripple(bounded = true),
                                                        enabled = !phraseSwitchLocked
                                                    ) {
                                                        val next = (currentIndex + 1) % allPhrases.size
                                                        viewModel.selectPhrase(allPhrases[next])
                                                    }
                                                    .testTag("next_phrase_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = "下一句",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                        alpha = if (phraseSwitchLocked) 0.38f else 1f
                                                    ),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                StudioPracticeModeIconButton(
                                    isTyping = isTypingMode,
                                    onSelectMode = { viewModel.switchStudioPracticeMode(it) }
                                )
                            }
                        }

                        if (customSentence.isBlank() && selectedPhrase.titleZh.isNotBlank()) {
                            Text(
                                text = selectedPhrase.titleZh,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (isTypingMode) {
                            typingState?.let { currentTypingState ->
                                TypingPracticeCardContent(
                                    state = currentTypingState,
                                    onToggleTile = { viewModel.toggleTypingTile(it) },
                                    onClearSelection = { viewModel.clearTypingAssemblySelection() },
                                    onCheckAssembly = { viewModel.checkTypingAssembly() },
                                    onProceedToFillBlank = { viewModel.proceedToTypingFillBlank() },
                                    onSelectBlankOption = { viewModel.selectTypingBlankOption(it) },
                                    onResetTyping = { viewModel.resetTypingExercise() },
                                    onNextPhrase = nextPhraseAction
                                )
                            }
                        } else if (isDailyHidden) {
                            DailyHiddenRetellContent(
                                phrase = selectedPhrase,
                                isRecording = isDrillRecording,
                                amplitude = amplitude,
                                recordingSec = recordingSec,
                                hasTempRecording = hasDrillTempRecording,
                                tempDurationSec = drillTempDurationSec,
                                isReplayingTemp = playingKey == FLUENCY_DRILL_TEMP_AUDIO_KEY,
                                errorMsg = drillError,
                                onToggleRecord = { runWithMicPermission { viewModel.toggleDrillRecording() } },
                                onCancelRecord = { viewModel.cancelDrillRecording() },
                                onReplayTemp = { viewModel.playDrillTempRecording() },
                                onRevealTarget = { viewModel.revealDailyTarget() }
                            )
                        } else {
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
                            style = MaterialTheme.typography.headlineMedium,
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
                            val ipaText = if (settings.accentEnum == AccentType.UK) selectedPhrase.ipaUk else selectedPhrase.ipaUs
                            if (ipaText.isNotBlank()) {
                                Text(
                                    text = ipaText,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }

                            if (isDailyPhrase && selectedPhrase.effectiveChunks.size > 1) {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("daily_revealed_chunks"),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    selectedPhrase.effectiveChunks.forEach { chunk ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.outlineVariant
                                            )
                                        ) {
                                            Text(
                                                text = chunk,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            val hasExpandableDetails = selectedPhrase.chineseMeaning.isNotBlank() ||
                                selectedPhrase.focusHintZh.isNotBlank() ||
                                selectedPhrase.effectiveKeyPhrases.isNotEmpty()
                            if (hasExpandableDetails) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    val detailOptics = LocalOpticalSurfaceTokens.current
                                    val detailsInteraction = remember { MutableInteractionSource() }
                                    val detailPillFill by animateColorAsState(
                                        targetValue = if (showPhraseDetails) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(
                                                alpha = if (detailOptics.isDark) 0.85f else 0.76f
                                            )
                                        } else {
                                            MaterialTheme.colorScheme.primary.copy(
                                                alpha = if (detailOptics.isDark) 0.12f else 0.065f
                                            )
                                        },
                                        animationSpec = motionScheme.fastEffectsSpec(),
                                        label = "phrase_details_pill_fill"
                                    )
                                    val detailPillBorder by animateColorAsState(
                                        targetValue = MaterialTheme.colorScheme.primary.copy(
                                            alpha = if (showPhraseDetails) {
                                                if (detailOptics.isDark) 0.34f else 0.26f
                                            } else {
                                                if (detailOptics.isDark) 0.22f else 0.16f
                                            }
                                        ),
                                        animationSpec = motionScheme.fastEffectsSpec(),
                                        label = "phrase_details_pill_border"
                                    )
                                    Surface(
                                        color = detailPillFill,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(width = 0.75.dp, color = detailPillBorder),
                                        modifier = Modifier
                                            .heightIn(min = 34.dp)
                                            .tactilePressScale(detailsInteraction, pressedScale = 0.96f)
                                            .clip(RoundedCornerShape(50))
                                            .clickable(
                                                interactionSource = detailsInteraction,
                                                indication = ripple(bounded = true)
                                            ) { showPhraseDetails = !showPhraseDetails }
                                            .testTag("toggle_phrase_details_button")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = if (showPhraseDetails) "收起释义" else "释义",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Icon(
                                                imageVector = if (showPhraseDetails) {
                                                    Icons.Rounded.ExpandLess
                                                } else {
                                                    Icons.Rounded.ExpandMore
                                                },
                                                contentDescription = if (showPhraseDetails) "收起释义与讲解" else "展开释义与讲解",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    AnimatedVisibility(
                                        visible = showPhraseDetails,
                                        enter = expandVertically(
                                            animationSpec = tween(
                                                durationMillis = 280,
                                                easing = FastOutSlowInEasing
                                            ),
                                            expandFrom = Alignment.Top
                                        ) + fadeIn(
                                            animationSpec = tween(
                                                durationMillis = 220,
                                                easing = FastOutSlowInEasing
                                            )
                                        ),
                                        exit = shrinkVertically(
                                            animationSpec = tween(
                                                durationMillis = 280,
                                                easing = FastOutSlowInEasing
                                            ),
                                            shrinkTowards = Alignment.Top
                                        ) + fadeOut(
                                            animationSpec = tween(
                                                durationMillis = 180,
                                                easing = FastOutSlowInEasing
                                            )
                                        ),
                                        label = "phrase_details_visibility"
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 12.dp)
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

                                            val phraseKeyPhrases = selectedPhrase.effectiveKeyPhrases
                                            if (phraseKeyPhrases.isNotEmpty()) {
                                                Column(
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = "关键词组",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.outline
                                                    )
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .horizontalScroll(rememberScrollState()),
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        phraseKeyPhrases.forEach { keyPhrase ->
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
                        }

                        if (isDailyPhrase &&
                            hasDrillTempRecording &&
                            fluencyDrillSession == null &&
                            accuracyDrillSession == null
                        ) {
                            val isReplayingRetell = playingKey == FLUENCY_DRILL_TEMP_AUDIO_KEY
                            Surface(
                                color = if (isReplayingRetell) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isReplayingRetell) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable { viewModel.playDrillTempRecording() }
                                    .testTag("daily_revealed_replay_retell_button")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = if (isReplayingRetell) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isReplayingRetell) "停止回放" else "回放先说一遍录音",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isReplayingRetell) {
                                            "停止回放"
                                        } else {
                                            "回放刚才复述 ${"%.1f".format(drillTempDurationSec)}s · 对照原句"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        }
                    }
                    }

                    if (!isTypingMode && !isDailyHidden && activeLookupWord != null) {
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
                        val isInVocabularyBook = remember(vocabularyEntries, activeLookupWord) {
                            val key = normalizeVocabularyWordKey(activeLookupWord)
                            vocabularyEntries.any { normalizeVocabularyWordKey(it.word) == key }
                        }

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
                                isInVocabularyBook = isInVocabularyBook,
                                onPlayAudio = {
                                    viewModel.playSpeech(
                                        audioKey = wordAudioKey,
                                        text = activeLookupWord,
                                        label = "单词 · $activeLookupWord"
                                    )
                                },
                                onAddToVocabularyBook = {
                                    val successResult = (wordLookupState as? WordLookupState.Success)?.result
                                    if (successResult != null && !isInVocabularyBook) {
                                        viewModel.addWordToVocabularyBook(
                                            word = successResult.word.ifBlank { activeLookupWord },
                                            ipa = successResult.ipa,
                                            meaning = successResult.meaningZh,
                                            sourceSentence = targetSentence
                                        )
                                    }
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

            // 3. Mic Permission Notice (only if denied and in speaking mode)
            if (!isTypingMode && !hasMicPermission) {
                item {
                    MicPermissionCard(
                        onRequestPermission = {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    )
                }
            }

            // 5. Transparent Error State (speaking mode)
            if (!isTypingMode && !isDailyHidden && errorMsg != null) {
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

            // 6. Detailed Minimalist Pronunciation Report (speaking mode only)
            if (!isTypingMode && !isDailyHidden) {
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
                            onPlayWord = playWordAction,
                            onNextPhrase = nextPhraseAction,
                            onPlayDemo = playDemoAction,
                            onStartAccuracyDrill = { startAccuracyDrillForReport(currentReport) },
                            onStartFluencyDrill = { startFluencyDrillForReport(currentReport) },
                            onFocusWeakestWord = { focusWeakestWordForReport(currentReport) },
                            onChatAboutTopic = chatAboutTopicAction
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }

        val onRecordButtonClick: () -> Unit = {
            runWithMicPermission { viewModel.toggleAccentRecording() }
        }
        val dockState = when {
            isRecording -> RecordingDockState.RECORDING
            isAnalyzing -> RecordingDockState.ANALYZING
            hasUserRecording && report == null -> RecordingDockState.REPLAY_READY
            else -> RecordingDockState.IDLE
        }

        // 4. Clean Floating Bottom Recording Action Dock (hidden in silent typing mode and DAILY hidden state)
        if (!isTypingMode && !isDailyHidden) {
            FloatingRecordingDock(
                dockState = dockState,
                amplitude = amplitude,
                recordingSec = recordingSec,
                recordingMaxSec = recordingMaxSec,
                userRecordingSec = userRecordingSec,
                isPlayingDemo = playingKey == demoAudioKey,
                isLoadingDemoTts = ttsLoadingKey == demoAudioKey,
                slowMode = slowMode,
                isReplayingUser = playingKey == USER_ACCENT_AUDIO_KEY,
                accentScoreFailed = accentScoreFailed,
                isAnalyzing = isAnalyzing,
                onPlayDemo = playDemoAction,
                onToggleSlowSpeech = { viewModel.toggleSlowSpeech() },
                onRecordButtonClick = onRecordButtonClick,
                onCancelRecording = { viewModel.cancelRecording() },
                onReplayUserRecording = { viewModel.playUserAccentRecording() },
                onRetryScoring = { viewModel.retryAccentScoring() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = glassBottomInset)
            )
        }

        fluencyDrillSession?.let { drillSession ->
            FluencyDrillOverlay(
                session = drillSession,
                viewModel = viewModel,
                onExit = { viewModel.exitFluencyDrill() },
                modifier = Modifier.fillMaxSize()
            )
        }

        accuracyDrillSession?.let { drillSession ->
            AccuracyDrillOverlay(
                session = drillSession,
                viewModel = viewModel,
                onExit = { viewModel.exitAccuracyDrill() },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

internal enum class RecordingDockState {
    IDLE,
    RECORDING,
    ANALYZING,
    REPLAY_READY
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun FloatingRecordingDock(
    dockState: RecordingDockState,
    amplitude: Float,
    recordingSec: Float,
    recordingMaxSec: Float,
    userRecordingSec: Float,
    isPlayingDemo: Boolean,
    isLoadingDemoTts: Boolean,
    slowMode: Boolean,
    isReplayingUser: Boolean,
    accentScoreFailed: Boolean,
    isAnalyzing: Boolean,
    onPlayDemo: () -> Unit,
    onToggleSlowSpeech: () -> Unit,
    onRecordButtonClick: () -> Unit,
    onCancelRecording: () -> Unit,
    onReplayUserRecording: () -> Unit,
    onRetryScoring: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motionScheme = MaterialTheme.motionScheme
    val isIdle = dockState == RecordingDockState.IDLE
    val slideOffsetPx = with(LocalDensity.current) { 8.dp.roundToPx() }

    // Keep button center invariant at 42.dp above the bottom bar across IDLE (12 + 6 + 24)
    // and expanded states (10 + 8 + 24) while keeping concentric 30dp = 24dp + 6dp geometry.
    val outerBottomPadding by animateDpAsState(
        targetValue = if (isIdle) 12.dp else 10.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_outer_bottom_padding"
    )
    val innerBottomPadding by animateDpAsState(
        targetValue = if (isIdle) 6.dp else 8.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_inner_bottom_padding"
    )
    val innerTopPadding by animateDpAsState(
        targetValue = if (isIdle) 6.dp else 10.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_inner_top_padding"
    )
    val innerHorizontalPadding by animateDpAsState(
        targetValue = if (isIdle) 6.dp else 12.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_inner_horizontal_padding"
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (isIdle) 30.dp else 28.dp,
        animationSpec = motionScheme.defaultSpatialSpec(),
        label = "dock_corner_radius"
    )
    val buttonHeight = 48.dp
    val iconSize = 19.dp
    val optics = LocalOpticalSurfaceTokens.current
    val surfaceColor = optics.dockFill
    val dockShape = RoundedCornerShape(cornerRadius.coerceAtLeast(0.dp))

    OpticalGlassSurface(
        modifier = modifier.padding(
            start = 20.dp,
            end = 20.dp,
            bottom = outerBottomPadding.coerceAtLeast(0.dp)
        ),
        shape = dockShape,
        containerColor = surfaceColor,
        elevation = if (isIdle) 6.dp else 10.dp,
        borderWidth = 0.75.dp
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
                                isRecording = dockState == RecordingDockState.RECORDING,
                                barHeight = 26.dp
                            )
                            val countdownLabel = recordingCountdownLabel(
                                elapsedSec = recordingSec,
                                maxSec = recordingMaxSec,
                                actionZh = "自动结束并评分"
                            )
                            Text(
                                text = if (countdownLabel != null) {
                                    "录音中 ${"%.1f".format(recordingSec)}s · $countdownLabel"
                                } else {
                                    "录音中 ${"%.1f".format(recordingSec)}s"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (countdownLabel != null) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                },
                                modifier = Modifier.testTag("accent_recording_status_text"),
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

            // Three-in-one audio dock: demo playback + record + speed. The side controls share
            // the concentric tray with the record pill while idle or replaying, then make way
            // for the waveform and cancel/finish controls during recording and analysis.
            val showSideControls = dockState == RecordingDockState.IDLE ||
                dockState == RecordingDockState.REPLAY_READY
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AnimatedVisibility(
                    visible = showSideControls,
                    enter = fadeIn(animationSpec = motionScheme.fastEffectsSpec()) +
                        scaleIn(initialScale = 0.85f, animationSpec = motionScheme.fastSpatialSpec()) +
                        expandIn(animationSpec = motionScheme.fastSpatialSpec()),
                    exit = fadeOut(animationSpec = motionScheme.fastEffectsSpec()) +
                        scaleOut(targetScale = 0.85f, animationSpec = motionScheme.fastSpatialSpec()) +
                        shrinkOut(animationSpec = motionScheme.fastSpatialSpec())
                ) {
                    DockDemoButton(
                        isPlaying = isPlayingDemo,
                        isLoading = isLoadingDemoTts,
                        onClick = onPlayDemo
                    )
                }

                AnimatedVisibility(
                    visible = dockState == RecordingDockState.RECORDING,
                    enter = fadeIn(animationSpec = motionScheme.fastEffectsSpec()) +
                        scaleIn(initialScale = 0.9f, animationSpec = motionScheme.fastSpatialSpec()),
                    exit = fadeOut(animationSpec = motionScheme.fastEffectsSpec()) +
                        scaleOut(targetScale = 0.9f, animationSpec = motionScheme.fastSpatialSpec())
                ) {
                    val cancelInteraction = remember { MutableInteractionSource() }
                    Surface(
                        color = if (optics.isDark) {
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.90f)
                        },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = if (optics.isDark) {
                                optics.specularTop
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.80f)
                            }
                        ),
                        modifier = Modifier
                            .height(buttonHeight)
                            .tactilePressScale(cancelInteraction, pressedScale = 0.94f)
                            .clip(RoundedCornerShape(50))
                            .clickable(
                                interactionSource = cancelInteraction,
                                indication = ripple(bounded = true),
                                role = Role.Button,
                                onClick = onCancelRecording
                            )
                            .testTag("accent_cancel_recording_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        ) {
                            Text(
                                text = "取消",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Single persistent AccentRecordButton instance across all 4 states
                AccentRecordButton(
                    dockState = dockState,
                    buttonHeight = buttonHeight,
                    iconSize = iconSize,
                    onClick = onRecordButtonClick
                )

                AnimatedVisibility(
                    visible = showSideControls,
                    enter = fadeIn(animationSpec = motionScheme.fastEffectsSpec()) +
                        scaleIn(initialScale = 0.85f, animationSpec = motionScheme.fastSpatialSpec()) +
                        expandIn(animationSpec = motionScheme.fastSpatialSpec()),
                    exit = fadeOut(animationSpec = motionScheme.fastEffectsSpec()) +
                        scaleOut(targetScale = 0.85f, animationSpec = motionScheme.fastSpatialSpec()) +
                        shrinkOut(animationSpec = motionScheme.fastSpatialSpec())
                ) {
                    DockSpeedButton(
                        slowMode = slowMode,
                        onClick = onToggleSlowSpeech
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DockDemoButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    val optics = LocalOpticalSurfaceTokens.current
    val motionScheme = MaterialTheme.motionScheme
    val interaction = remember { MutableInteractionSource() }
    val containerColor by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (optics.isDark) 0.86f else 0.85f)
        } else if (optics.isDark) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.90f)
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "dock_demo_container_color"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.primary.copy(alpha = if (optics.isDark) 0.36f else 0.28f)
        } else if (optics.isDark) {
            optics.specularTop
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.80f)
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "dock_demo_border_color"
    )
    val contentTint by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "dock_demo_content_tint"
    )
    Surface(
        color = containerColor,
        shape = CircleShape,
        border = BorderStroke(width = 0.75.dp, color = borderColor),
        modifier = Modifier
            .size(48.dp)
            .tactilePressScale(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                enabled = !isLoading,
                role = Role.Button,
                onClick = onClick
            )
            .testTag("play_demo_tts_button")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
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
                    contentDescription = if (isPlaying) "停止示范" else "听标准示范",
                    tint = contentTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DockSpeedButton(
    slowMode: Boolean,
    onClick: () -> Unit
) {
    val optics = LocalOpticalSurfaceTokens.current
    val motionScheme = MaterialTheme.motionScheme
    val interaction = remember { MutableInteractionSource() }
    val containerColor by animateColorAsState(
        targetValue = if (slowMode) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (optics.isDark) 0.86f else 0.85f)
        } else if (optics.isDark) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.90f)
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "dock_speed_container_color"
    )
    val borderColor by animateColorAsState(
        targetValue = if (slowMode) {
            MaterialTheme.colorScheme.primary.copy(alpha = if (optics.isDark) 0.36f else 0.28f)
        } else if (optics.isDark) {
            optics.specularTop
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.80f)
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "dock_speed_border_color"
    )
    val textColor by animateColorAsState(
        targetValue = if (slowMode) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "dock_speed_text_color"
    )
    Surface(
        color = containerColor,
        shape = CircleShape,
        border = BorderStroke(width = 0.75.dp, color = borderColor),
        modifier = Modifier
            .size(48.dp)
            .tactilePressScale(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick
            )
            .testTag("slow_speed_chip")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            Text(
                text = if (slowMode) "0.8x" else "1.0x",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp
                ),
                color = textColor,
                maxLines = 1,
                softWrap = false
            )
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
    val buttonInteraction = remember { MutableInteractionSource() }
    val pillShape = RoundedCornerShape(50)

    Button(
        onClick = onClick,
        enabled = !isAnalyzing,
        interactionSource = buttonInteraction,
        shape = pillShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor,
            disabledContentColor = contentColor
        ),
        border = BorderStroke(width = 1.5.dp, color = borderColor),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 0.dp),
        modifier = Modifier
            .height(buttonHeight)
            .widthIn(min = if (dockState == RecordingDockState.RECORDING) 136.dp else 148.dp)
            .opticalElevationShadow(
                shape = pillShape,
                elevation = if (isAnalyzing) 0.dp else 3.dp,
                surfaceColor = containerColor,
                accentTint = containerColor
            )
            .tactilePressScale(buttonInteraction, pressedScale = 0.96f)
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
                horizontalArrangement = Arrangement.spacedBy(7.dp)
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

/**
 * Small card-header toggle between speaking (跟读) and silent typing (打字) practice.
 * Collapsed to a 34dp tonal circle with an outlined keyboard icon matching the card header's
 * stepper and top-bar chrome; turns into an active-teal pill once typing is active.
 */
@Composable
private fun StudioPracticeModeIconButton(
    isTyping: Boolean,
    onSelectMode: (StudioPracticeMode) -> Unit
) {
    val optics = LocalOpticalSurfaceTokens.current
    val interaction = remember { MutableInteractionSource() }
    if (isTyping) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(
                alpha = if (optics.isDark) 0.85f else 0.82f
            ),
            shape = RoundedCornerShape(50),
            border = BorderStroke(
                width = 0.75.dp,
                color = MaterialTheme.colorScheme.primary.copy(
                    alpha = if (optics.isDark) 0.34f else 0.26f
                )
            ),
            modifier = Modifier
                .height(34.dp)
                .tactilePressScale(interaction, pressedScale = 0.94f)
                .clip(RoundedCornerShape(50))
                .clickable(
                    interactionSource = interaction,
                    indication = ripple(bounded = true),
                    role = Role.Button
                ) { onSelectMode(StudioPracticeMode.ACCENT) }
                .testTag("practice_mode_toggle_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "切回跟读练习",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "跟读",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    } else {
        Surface(
            color = if (optics.isDark) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.56f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.86f)
            },
            shape = CircleShape,
            border = BorderStroke(
                width = 0.75.dp,
                color = if (optics.isDark) {
                    optics.specularTop
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
                }
            ),
            modifier = Modifier
                .size(34.dp)
                .tactilePressScale(interaction, pressedScale = 0.92f)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interaction,
                    indication = ripple(bounded = true),
                    role = Role.Button
                ) { onSelectMode(StudioPracticeMode.TYPING) }
                .testTag("practice_mode_toggle_button")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Icons.Outlined.Keyboard,
                    contentDescription = "切到打字练习",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhraseLibraryBottomSheet(
    allPhrases: List<PracticePhrase>,
    importedPhraseIds: Set<String>,
    selectedLevel: PhraseLevel,
    selectedPhrase: PracticePhrase,
    isCustomActive: Boolean,
    masteredTexts: Set<String>,
    bestBands: Map<String, ScoreBand>,
    phraseProgressByText: Map<String, PhraseProgress>,
    onSelectLevel: (PhraseLevel) -> Unit,
    onSelectPhrase: (PracticePhrase) -> Unit,
    onOpenCustom: () -> Unit,
    onReadings: () -> Unit,
    onImportFile: () -> Unit,
    onOpenPasteJson: () -> Unit,
    onRequestDeleteImported: (PracticePhrase) -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = LocalSemanticScoreColors.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val groupedPhrases = remember(selectedLevel, allPhrases, phraseProgressByText) {
        val phrasesForLevel = allPhrases.filter { it.level == selectedLevel }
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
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

            OutlinedButton(onClick = onReadings) { Text("拾句 · 读完讲一遍") }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onImportFile,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("phrase_library_import_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导入语料", style = MaterialTheme.typography.labelLarge)
                }
                TextButton(
                    onClick = onOpenPasteJson,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("phrase_library_paste_json_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("粘贴 JSON", style = MaterialTheme.typography.labelLarge)
                }
            }

            // Level tabs (horizontally scrollable so all 5 levels including IMPORTED fit cleanly)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                            .height(38.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { onSelectLevel(level) }
                            .testTag("level_chip_${level.name.lowercase()}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Text(
                                text = level.labelZh,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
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

            if (groupedPhrases.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .testTag("phrase_library_empty_state")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (selectedLevel == PhraseLevel.IMPORTED) "还没有导入语料" else "当前分组暂无句子",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "点击上方「导入语料」选择 UTF-8 JSON 文件，或点击「粘贴 JSON」直接导入自定义练习句。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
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
                            val isImported = phrase.id in importedPhraseIds
                            val progress = phraseProgressByText[phrase.englishText]
                            val isMastered = phrase.englishText in masteredTexts
                            val isProgressed = !isMastered && progress?.state == PhraseLearningState.PROGRESSED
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
                                            if (!isMastered && !isProgressed && bestBand != null) {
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
                                            } else if (isProgressed) {
                                                Surface(
                                                    color = semantic.containerColorFor(BandTier.FAIR),
                                                    shape = RoundedCornerShape(6.dp),
                                                    modifier = Modifier.testTag("phrase_progressed_chip_${phrase.id}")
                                                ) {
                                                    Text(
                                                        text = "已进步",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = semantic.colorFor(BandTier.FAIR),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = if (phrase.level == PhraseLevel.DAILY && phrase.chineseMeaning.isNotBlank()) {
                                                phrase.chineseMeaning
                                            } else {
                                                phrase.englishText
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (
                                            progress != null &&
                                            (progress.state == PhraseLearningState.PRACTICED ||
                                                progress.state == PhraseLearningState.PROGRESSED) &&
                                            progress.bestScore != null &&
                                            progress.attemptCount > 0
                                        ) {
                                            val delta = progress.firstScore?.let { progress.bestScore - it }
                                            val progressMetaText = if (
                                                progress.state == PhraseLearningState.PROGRESSED &&
                                                delta != null &&
                                                delta >= PROGRESS_SCORE_DELTA
                                            ) {
                                                "较首次 +${delta} 分 · 最佳 ${progress.bestScore} 分 · 练过 ${progress.attemptCount} 次"
                                            } else {
                                                "最佳 ${progress.bestScore} 分 · 练过 ${progress.attemptCount} 次"
                                            }
                                            Text(
                                                text = progressMetaText,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily
                                                ),
                                                color = MaterialTheme.colorScheme.outline
                                            )
                                        } else if (
                                            progress != null &&
                                            progress.state == PhraseLearningState.UNLEARNED &&
                                            progress.attemptCount > 0
                                        ) {
                                            Text(
                                                text = "CF 识别练过 ${progress.attemptCount} 次",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily
                                                ),
                                                color = MaterialTheme.colorScheme.outline
                                            )
                                        }
                                    }
                                    if (isImported) {
                                        IconButton(
                                            onClick = { onRequestDeleteImported(phrase) },
                                            modifier = Modifier
                                                .size(32.dp)
                                                .testTag("delete_imported_phrase_${phrase.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "删除导入语料",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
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
}

@Composable
private fun PhraseImportPreviewDialog(
    result: PhraseImportParseResult.Success,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val validCount = result.candidates.size
    val skippedCount = result.skipped.size
    val renamedCount = result.renamedCount

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("语料导入预览") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = buildString {
                        append("将导入 $validCount 条 · 跳过 $skippedCount 条")
                        if (renamedCount > 0) {
                            append("（$renamedCount 条 ID 冲突已自动改名）")
                        }
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("phrase_import_preview_summary")
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (result.candidates.isNotEmpty()) {
                        item(key = "preview_valid_header") {
                            Text(
                                text = "将导入 ($validCount)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(result.candidates, key = { "valid_${it.index}_${it.phrase.id}" }) { candidate ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = candidate.phrase.titleZh,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Text(
                                            text = candidate.phrase.level.labelZh,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = candidate.phrase.englishText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    candidate.renamedFromId?.let { oldId ->
                                        Text(
                                            text = "ID 冲突已自动改名：$oldId → ${candidate.phrase.id}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (result.skipped.isNotEmpty()) {
                        item(key = "preview_skipped_header") {
                            Text(
                                text = "已跳过 ($skippedCount)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = if (result.candidates.isNotEmpty()) 4.dp else 0.dp)
                            )
                        }
                        items(result.skipped, key = { "skipped_${it.index}" }) { item ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "#${item.index} ${item.titleOrPreview}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.detailZh,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = validCount > 0,
                modifier = Modifier.testTag("phrase_import_confirm_button")
            ) {
                Text("确认导入 ($validCount)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
        modifier = Modifier.testTag("phrase_import_preview_dialog")
    )
}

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
    onStartAccuracyDrill: () -> Unit,
    onStartFluencyDrill: () -> Unit,
    onFocusWeakestWord: () -> Unit,
    onChatAboutTopic: (() -> Unit)? = null
) {
    val overallBand = scoreBand(report.overallScore)
    val weakestDimension = weakestScoreDimension(report)
    val focusSentence = remember(report) { buildReportFocusSentence(report) }
    val intelligibility = remember(report.targetText, report.transcript) {
        computeIntelligibility(report.targetText, report.transcript)
    }
    val primaryAction = remember(report, mastery) {
        resolveReportPrimaryAction(report, mastery)
    }
    val primaryActionClick: () -> Unit = when (primaryAction.kind) {
        ReportPrimaryActionKind.NEXT_PHRASE -> onNextPhrase
        ReportPrimaryActionKind.PLAY_DEMO -> onPlayDemo
        ReportPrimaryActionKind.FOCUS_WEAKEST_WORD -> onFocusWeakestWord
        ReportPrimaryActionKind.FLUENCY_DRILL -> onStartFluencyDrill
        ReportPrimaryActionKind.ACCURACY_DRILL -> onStartAccuracyDrill
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pronunciation_report_card")
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (report.isCfTranscribeMode) {
                CfTranscribeReportSummarySection(
                    report = report,
                    intelligibility = intelligibility
                )

                ReportAudioComparisonRow(
                    isPlayingDemo = isPlayingDemo,
                    isLoadingDemoTts = isLoadingDemoTts,
                    hasUserRecording = hasUserRecording,
                    isReplayingUser = isReplayingUser,
                    onPlayDemo = onPlayDemo,
                    onReplayUserRecording = onReplayUserRecording
                )

                ReportWordFeedbackSection(
                    wordFeedbacks = report.wordFeedbacks,
                    selectedWord = selectedWord,
                    onSelectWord = onSelectWord,
                    onPlayWord = onPlayWord,
                    headerText = "逐词差异 · 未识别词标红（点击听发音）",
                    modifier = Modifier.testTag("cf_word_diff_section")
                )

                ReportTranscriptSection(
                    targetText = report.targetText,
                    transcript = report.transcript,
                    showTargetText = false,
                    trailingAction = if (hasUserRecording) {
                        {
                            ReplayRecordingPill(
                                isPlaying = isReplayingUser,
                                durationSec = userRecordingSec,
                                onClick = onReplayUserRecording,
                                modifier = Modifier.testTag("replay_user_recording_button")
                            )
                        }
                    } else {
                        null
                    }
                )

                ReportActionButtons(
                    primaryLabel = primaryAction.label,
                    onPrimaryClick = primaryActionClick,
                    primaryButtonTestTag = "report_primary_action_button",
                    onChatAboutTopic = onChatAboutTopic,
                    secondaryButtonTestTag = "report_card_chat_topic_button"
                )

                ReportUsageFooter(
                    report = report,
                    settings = settings
                )
            } else {
                ReportFocusPointSection(
                    focusSentence = focusSentence,
                    footerContent = {
                        ReportAudioComparisonRow(
                            isPlayingDemo = isPlayingDemo,
                            isLoadingDemoTts = isLoadingDemoTts,
                            hasUserRecording = hasUserRecording,
                            isReplayingUser = isReplayingUser,
                            onPlayDemo = onPlayDemo,
                            onReplayUserRecording = onReplayUserRecording
                        )
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    AnimatedScoreRing(
                        score = report.overallScore,
                        animateFromZero = false,
                        useHandwrittenDigits = true
                    )

                    ReportDimensionBarsColumn(
                        report = report,
                        weakestDimension = weakestDimension,
                        onStartAccuracyDrill = onStartAccuracyDrill,
                        onStartFluencyDrill = onStartFluencyDrill,
                        modifier = Modifier.weight(1f)
                    )
                }

                intelligibility?.let { intel ->
                    ReportIntelligibilityRow(intelligibility = intel)
                }

                ReportBandAndInterpretation(
                    overallBand = overallBand,
                    stacked = false
                )

                ReportMasteryStatusText(
                    mastery = mastery,
                    weakestDimension = weakestDimension
                )

                ReportActionButtons(
                    primaryLabel = primaryAction.label,
                    onPrimaryClick = primaryActionClick,
                    primaryButtonTestTag = "report_primary_action_button",
                    onChatAboutTopic = onChatAboutTopic,
                    secondaryButtonTestTag = "report_card_chat_topic_button"
                )

                ReportTranscriptSection(
                    targetText = report.targetText,
                    transcript = report.transcript,
                    showTargetText = false,
                    trailingAction = if (hasUserRecording) {
                        {
                            ReplayRecordingPill(
                                isPlaying = isReplayingUser,
                                durationSec = userRecordingSec,
                                onClick = onReplayUserRecording,
                                modifier = Modifier.testTag("replay_user_recording_button")
                            )
                        }
                    } else {
                        null
                    }
                )

                ReportSummaryFeedbackSection(
                    summaryFeedback = report.summaryFeedback,
                    showHeader = false
                )

                ReportWordFeedbackSection(
                    wordFeedbacks = report.wordFeedbacks,
                    selectedWord = selectedWord,
                    onSelectWord = onSelectWord,
                    onPlayWord = onPlayWord
                )

                ReportUsageFooter(
                    report = report,
                    settings = settings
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
    val optics = LocalOpticalSurfaceTokens.current
    val interaction = remember { MutableInteractionSource() }
    Surface(
        color = if (isPlaying) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (optics.isDark) 0.85f else 0.82f)
        } else if (optics.isDark) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.88f)
        },
        shape = RoundedCornerShape(50),
        border = BorderStroke(
            width = 0.75.dp,
            color = if (isPlaying) {
                MaterialTheme.colorScheme.primary.copy(alpha = if (optics.isDark) 0.34f else 0.26f)
            } else if (optics.isDark) {
                optics.specularTop
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
            }
        ),
        modifier = modifier
            .height(pillHeight)
            .tactilePressScale(interaction, pressedScale = 0.96f)
            .clip(RoundedCornerShape(50))
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = onClick
            )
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
                    MaterialTheme.colorScheme.primary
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
    val optics = LocalOpticalSurfaceTokens.current
    val interaction = remember { MutableInteractionSource() }
    val containerColor = if (enabled) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (optics.isDark) 0.85f else 0.82f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }
    val borderColor = if (enabled) {
        MaterialTheme.colorScheme.primary.copy(alpha = if (optics.isDark) 0.34f else 0.26f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(50),
        border = BorderStroke(width = 0.75.dp, color = borderColor),
        modifier = modifier
            .height(pillHeight)
            .tactilePressScale(interaction, pressedScale = 0.96f)
            .clip(RoundedCornerShape(50))
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "重新评分",
                tint = contentColor,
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
    isInVocabularyBook: Boolean,
    onPlayAudio: () -> Unit,
    onAddToVocabularyBook: () -> Unit,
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
                } else if (isInVocabularyBook || state is WordLookupState.Success) {
                    val canAdd = !isInVocabularyBook && state is WordLookupState.Success
                    Surface(
                        color = if (isInVocabularyBook) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isInVocabularyBook) {
                                MaterialTheme.colorScheme.outlineVariant
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            }
                        ),
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable(enabled = canAdd, onClick = onAddToVocabularyBook)
                            .testTag("word_lookup_vocab_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (isInVocabularyBook) {
                                    Icons.Rounded.Check
                                } else {
                                    Icons.Rounded.BookmarkAdd
                                },
                                contentDescription = if (isInVocabularyBook) "已在生词本" else "加入生词本",
                                tint = if (isInVocabularyBook) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isInVocabularyBook) "已在生词本" else "加入生词本",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isInVocabularyBook) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyHiddenRetellContent(
    phrase: PracticePhrase,
    isRecording: Boolean,
    amplitude: Float,
    recordingSec: Float,
    hasTempRecording: Boolean,
    tempDurationSec: Float,
    isReplayingTemp: Boolean,
    errorMsg: String?,
    onToggleRecord: () -> Unit,
    onCancelRecord: () -> Unit,
    onReplayTemp: () -> Unit,
    onRevealTarget: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("daily_hidden_retell_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            shape = RoundedCornerShape(50)
        ) {
            Text(
                text = "先用自己的话说一遍，再展开对照",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 5.dp)
                    .testTag("daily_hidden_prompt")
            )
        }

        if (phrase.titleZh.isNotBlank()) {
            Text(
                text = phrase.titleZh,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("daily_hidden_title")
            )
        }

        Text(
            text = phrase.chineseMeaning.ifBlank { phrase.titleZh },
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_hidden_chinese")
        )

        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )

        if (isRecording) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LiveWaveformBars(
                    amplitude = amplitude,
                    isRecording = true,
                    barHeight = 26.dp
                )
                Text(
                    text = "录音中 ${"%.1f".format(recordingSec)}s · 不评分、不落库",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
        } else {
            Text(
                text = "录音仅本地回放对照，不评分、不落库",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }

        if (errorMsg != null) {
            Text(
                text = errorMsg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isRecording) {
                OutlinedButton(
                    onClick = onCancelRecord,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text("取消")
                }
                Button(
                    onClick = onToggleRecord,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("daily_retell_record_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "停止录音",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "停止录音",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            } else {
                OutlinedButton(
                    onClick = onToggleRecord,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("daily_retell_record_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = if (hasTempRecording) "再说一遍" else "先说一遍",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (hasTempRecording) "再说一遍" else "先说一遍",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        if (hasTempRecording && !isRecording) {
            Surface(
                color = if (isReplayingTemp) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                shape = RoundedCornerShape(50),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isReplayingTemp) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { onReplayTemp() }
                    .testTag("daily_retell_replay_button")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (isReplayingTemp) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = if (isReplayingTemp) "停止回放" else "回放我的复述",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isReplayingTemp) {
                            "停止回放"
                        } else {
                            "回放我的复述 ${"%.1f".format(tempDurationSec)}s"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Button(
            onClick = onRevealTarget,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .testTag("daily_reveal_target_button")
        ) {
            Text(
                text = "展开目标句",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}


