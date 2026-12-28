package im.kaiye.vocalab.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import im.kaiye.vocalab.core.AccuracyDrillStore
import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.core.ApiConnectionState
import im.kaiye.vocalab.core.ApiKeyStore
import im.kaiye.vocalab.core.DailyPassageStore
import im.kaiye.vocalab.core.DailyPassageStoreSnapshot
import im.kaiye.vocalab.core.FluencyDrillStore
import im.kaiye.vocalab.core.GptLiveConfig
import im.kaiye.vocalab.core.ImportedPhraseStore
import im.kaiye.vocalab.core.LiveEngine
import im.kaiye.vocalab.core.MonthlyCostCapCheckResult
import im.kaiye.vocalab.core.MonthlyCostCapExceededException
import im.kaiye.vocalab.core.MonthlyCostCapGuard
import im.kaiye.vocalab.core.MonthlyCostCapStore
import im.kaiye.vocalab.core.MonthlyCostCapViolation
import im.kaiye.vocalab.core.MonthlyCostEntry
import im.kaiye.vocalab.core.PHRASE_IMPORT_MAX_BYTES
import im.kaiye.vocalab.core.PhraseImportParseResult
import im.kaiye.vocalab.core.PhraseImportTooLargeException
import im.kaiye.vocalab.core.RelayBaseUrlValidation
import im.kaiye.vocalab.core.ServiceProfileStore
import im.kaiye.vocalab.core.ServiceProfileType
import im.kaiye.vocalab.core.ServiceProfilesConfig
import im.kaiye.vocalab.core.VocabularyBookStore
import im.kaiye.vocalab.core.VocabularyEntry
import im.kaiye.vocalab.core.VocabularyMasteryState
import im.kaiye.vocalab.core.computeLocalCalendarMonthCostUsd
import im.kaiye.vocalab.core.exceedsAccountHardCapHint
import im.kaiye.vocalab.core.formatUsdCap
import im.kaiye.vocalab.core.localCalendarMonthStartMillis
import im.kaiye.vocalab.core.masteryStateOf
import im.kaiye.vocalab.core.mergeCostEntriesById
import im.kaiye.vocalab.core.mergePhrases
import im.kaiye.vocalab.core.normalizeVocabularyWordKey
import im.kaiye.vocalab.core.parsePhraseImportJson
import im.kaiye.vocalab.core.readUtf8WithinLimit
import im.kaiye.vocalab.data.ai.API_KEY_REQUIRED_MESSAGE
import im.kaiye.vocalab.data.ai.ApiKeyRequiredException
import im.kaiye.vocalab.data.ai.BilledAiResponseException
import im.kaiye.vocalab.data.ai.CONNECTION_TEST_NETWORK_ERROR_MESSAGE
import im.kaiye.vocalab.data.ai.CfRelayTranscribeClient
import im.kaiye.vocalab.data.ai.CfRelayTranscribeException
import im.kaiye.vocalab.data.ai.CfRelayTtsClient
import im.kaiye.vocalab.data.ai.DEFAULT_CF_AUDIO_CONTENT_TYPE
import im.kaiye.vocalab.data.ai.DialogueEvaluationResult
import im.kaiye.vocalab.data.ai.GeminiAiService
import im.kaiye.vocalab.data.ai.GPT_LIVE_NOT_CONFIGURED_MESSAGE
import im.kaiye.vocalab.data.ai.LIVE_FIREBASE_ONLY_MESSAGE
import im.kaiye.vocalab.data.ai.SynthesizedSpeech
import im.kaiye.vocalab.data.ai.WordLookupResult
import im.kaiye.vocalab.data.ai.isLiveRouteSupported
import im.kaiye.vocalab.data.audio.ACCENT_MAX_RECORD_SECONDS
import im.kaiye.vocalab.data.audio.AndroidDailyPassageSpeechBackend
import im.kaiye.vocalab.data.audio.AudioPlayerManager
import im.kaiye.vocalab.data.audio.AudioRecorderManager
import im.kaiye.vocalab.data.audio.CachedAudioEntry
import im.kaiye.vocalab.data.audio.DIALOGUE_MAX_RECORD_SECONDS
import im.kaiye.vocalab.data.audio.DailyPassageLoopMode
import im.kaiye.vocalab.data.audio.DailyPassagePlaybackCoordinator
import im.kaiye.vocalab.data.audio.SpeechSpeed
import im.kaiye.vocalab.data.audio.DailyPassageUiState
import im.kaiye.vocalab.data.audio.EarTrainingCategory
import im.kaiye.vocalab.data.audio.EarTrainingCheckpoint
import im.kaiye.vocalab.data.audio.EarTrainingPlaybackService
import im.kaiye.vocalab.data.audio.EarTrainingPlaybackStatus
import im.kaiye.vocalab.data.audio.EarTrainingPreloadState
import im.kaiye.vocalab.data.audio.EarTrainingPreloader
import im.kaiye.vocalab.data.audio.EarTrainingRuntime
import im.kaiye.vocalab.data.audio.EarTrainingState
import im.kaiye.vocalab.data.audio.IntensiveListeningStep
import im.kaiye.vocalab.data.audio.SessionAudioStore
import im.kaiye.vocalab.data.audio.SpeechPlaybackFocus
import im.kaiye.vocalab.data.audio.buildEarTrainingPlaylist
import im.kaiye.vocalab.data.audio.ttsSpeechCacheKey
import im.kaiye.vocalab.data.firestore.UsageLogRecorder
import im.kaiye.vocalab.data.firestore.VocaLabRepository
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.CurriculumCatalog
import im.kaiye.vocalab.data.model.DailyPassage
import im.kaiye.vocalab.data.model.DailyPassageCatalog
import im.kaiye.vocalab.data.model.DialogueScenario
import im.kaiye.vocalab.data.model.DialogueTurn
import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PhraseScenarioMapping
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import im.kaiye.vocalab.data.model.PronunciationReport
import im.kaiye.vocalab.data.model.ScoringMode
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.TtsEngineMode
import im.kaiye.vocalab.data.model.UsageLog
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.data.model.WordFeedback
import im.kaiye.vocalab.data.model.WordPronunciationScore
import im.kaiye.vocalab.data.model.WordRating
import im.kaiye.vocalab.data.model.recommendDailyPassage
import im.kaiye.vocalab.ui.components.AccuracyDrillItem
import im.kaiye.vocalab.ui.components.AccuracyDrillSession
import im.kaiye.vocalab.ui.components.AccuracyDrillStage
import im.kaiye.vocalab.ui.components.resolveAccuracyDrillSingleWordTarget
import im.kaiye.vocalab.ui.components.scoreSingleWordFromCfTranscript
import im.kaiye.vocalab.ui.components.ArchiveStatsSummary
import im.kaiye.vocalab.ui.components.CF_TRANSCRIBE_SESSION_MARKER
import im.kaiye.vocalab.ui.components.DAILY_PASSAGE_SESSION_MARKER
import im.kaiye.vocalab.ui.components.EarTrainingPlaybackCommand
import im.kaiye.vocalab.ui.components.EarTrainingQuickResumeEntryState
import im.kaiye.vocalab.ui.components.FluencyDrillSession
import im.kaiye.vocalab.ui.components.executeEarTrainingPlaybackCommand
import im.kaiye.vocalab.ui.components.observeEarTrainingQuickResumeEntry
import im.kaiye.vocalab.ui.components.resolveEarTrainingQuickResumeEntryState
import im.kaiye.vocalab.ui.components.FluencyDrillStage
import im.kaiye.vocalab.ui.components.FluencyDrillSubStep
import im.kaiye.vocalab.ui.components.MasteryStatus
import im.kaiye.vocalab.ui.components.PhraseLearningState
import im.kaiye.vocalab.ui.components.PhraseMastery
import im.kaiye.vocalab.ui.components.PhraseProgress
import im.kaiye.vocalab.ui.components.ScoreBand
import im.kaiye.vocalab.ui.components.SpeedLadderStep
import im.kaiye.vocalab.ui.components.StudioPracticeMode
import im.kaiye.vocalab.ui.components.TYPING_MODE
import im.kaiye.vocalab.ui.components.TodayReviewItem
import im.kaiye.vocalab.ui.components.TypingPracticeUiState
import im.kaiye.vocalab.ui.components.TypingStep
import im.kaiye.vocalab.ui.components.VocabularyStudyItemResult
import im.kaiye.vocalab.ui.components.VocabularyStudySession
import im.kaiye.vocalab.ui.components.VocabularyStudyStage
import im.kaiye.vocalab.ui.components.WordMasterySummary
import im.kaiye.vocalab.ui.components.advanceAccuracyDrillStep
import im.kaiye.vocalab.ui.components.advanceAccuracyFromListen
import im.kaiye.vocalab.ui.components.computeArchiveStats
import im.kaiye.vocalab.ui.components.computeIntelligibilityDiff
import im.kaiye.vocalab.ui.components.computeMastery
import im.kaiye.vocalab.ui.components.computePhraseProgressMap
import im.kaiye.vocalab.ui.components.computeRecentAccuracyAverage
import im.kaiye.vocalab.ui.components.computeRecentFluencyAverage
import im.kaiye.vocalab.ui.components.computeTodayReviewRecommendations
import im.kaiye.vocalab.ui.components.computeTypingSessionResult
import im.kaiye.vocalab.ui.components.computeWordMastery
import im.kaiye.vocalab.ui.components.createVocabularyStudySession
import im.kaiye.vocalab.ui.components.generateTypingExercise
import im.kaiye.vocalab.ui.components.gradeFillBlank
import im.kaiye.vocalab.ui.components.gradeMeaningQuiz
import im.kaiye.vocalab.ui.components.gradeWordAssembly
import im.kaiye.vocalab.ui.components.isGeminiAccentSession
import im.kaiye.vocalab.ui.components.pickContinueLearningPhrase
import im.kaiye.vocalab.ui.components.scoreBand
import im.kaiye.vocalab.ui.components.selectAccuracyDrillItems
import im.kaiye.vocalab.ui.components.skipAccuracyDrillWord
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import java.util.UUID

private const val TAG = "VocaLabViewModel"
const val USER_ACCENT_AUDIO_KEY = "user_accent_recording"
const val FLUENCY_ENTRY_AUDIO_KEY = "fluency_entry_recording"
const val FLUENCY_DRILL_TEMP_AUDIO_KEY = "fluency_drill_temp_recording"
const val ACCURACY_ITEM_LOCAL_AUDIO_KEY = "accuracy_item_local_recording"
const val DAILY_PASSAGE_SHADOW_AUDIO_KEY = "daily_passage_shadow_recording"
const val DAILY_PASSAGE_RETELL_AUDIO_KEY = "daily_passage_retell_recording"

fun sessionAudioPlaybackKey(sessionId: String): String = "history_session_$sessionId"

enum class MainTab(val labelZh: String) {
    ACCENT("口音私教"),
    DIALOGUE("情景对话"),
    EAR_TRAINING("磨耳朵"),
    PROFILE("复习")
}

data class DailyUsagePoint(
    val dayLabel: String,
    val costUsd: Double,
    val tokens: Long
)

data class UsageDashboardSummary(
    val todayTokens: Long = 0L,
    val todayCostUsd: Double = 0.0,
    val monthTokens: Long = 0L,
    val monthCostUsd: Double = 0.0,
    val totalCalls: Int = 0,
    val avgCostPerCallUsd: Double = 0.0,
    val scoringCostUsd: Double = 0.0,
    val dialogueCostUsd: Double = 0.0,
    val ttsCostUsd: Double = 0.0,
    val lastSevenDays: List<DailyUsagePoint> = emptyList()
)

sealed interface SyncState<out T> {
    data object Loading : SyncState<Nothing>
    data class Ready<T>(val data: T) : SyncState<T>
    data class Error(val message: String) : SyncState<Nothing>
}

/** Practice history rows shown in lists; statistics always use the full history instead. */
const val PRACTICE_SESSION_DISPLAY_LIMIT = 50

internal fun <T> limitPracticeSessionsForDisplay(
    state: SyncState<List<T>>,
    limit: Int = PRACTICE_SESSION_DISPLAY_LIMIT
): SyncState<List<T>> = when (state) {
    is SyncState.Ready -> if (state.data.size <= limit) state else SyncState.Ready(state.data.take(limit))
    else -> state
}

data class CachedSpeechAudio(
    val bytes: ByteArray,
    val mimeType: String
)

sealed interface ApiKeyTestState {
    data object Idle : ApiKeyTestState
    data object Testing : ApiKeyTestState
    data class Success(
        val latencyMs: Long,
        val message: String? = null
    ) : ApiKeyTestState
    data class Failed(val message: String) : ApiKeyTestState
}

sealed interface WordLookupState {
    data object Idle : WordLookupState
    data class Loading(val word: String) : WordLookupState
    data class Success(val result: WordLookupResult) : WordLookupState
    data class Error(val word: String, val message: String) : WordLookupState
}

sealed interface PhraseImportDialogState {
    data object Hidden : PhraseImportDialogState
    data object Parsing : PhraseImportDialogState
    data class Preview(val result: PhraseImportParseResult.Success) : PhraseImportDialogState
    data class Error(val messageZh: String) : PhraseImportDialogState
}

class VocaLabViewModel(
    private val appContext: Context,
    private val userId: String,
    private val repository: VocaLabRepository,
    private val apiKeyStore: ApiKeyStore,
    private val serviceProfileStore: ServiceProfileStore,
    private val aiService: GeminiAiService,
    private val recorder: AudioRecorderManager,
    private val player: AudioPlayerManager,
    private val sessionAudioStore: SessionAudioStore,
    private val fluencyDrillStore: FluencyDrillStore,
    private val accuracyDrillStore: AccuracyDrillStore,
    private val vocabularyBookStore: VocabularyBookStore,
    private val importedPhraseStore: ImportedPhraseStore,
    private val monthlyCostCapStore: MonthlyCostCapStore,
    private val monthlyCostCapGuard: MonthlyCostCapGuard,
    private val usageLogRecorder: UsageLogRecorder,
    private val cfRelayTtsClient: CfRelayTtsClient = CfRelayTtsClient(
        ttsProfileProvider = { serviceProfileStore.resolveProfile(ServiceProfileType.TTS) }
    ),
    private val cfRelayTranscribeClient: CfRelayTranscribeClient = CfRelayTranscribeClient(
        textProfileProvider = { serviceProfileStore.resolveProfile(ServiceProfileType.TEXT) }
    )
) : ViewModel() {

    private val readingClient by lazy { im.kaiye.vocalab.ui.screens.ReadingProviderClient() }
    internal val readingStore by lazy { im.kaiye.vocalab.ui.screens.ReadingStore(appContext, userId) }

    internal suspend fun readingFeedback(wav: ByteArray, reading: im.kaiye.vocalab.ui.screens.Reading): String {
        val provider = readingStore.selectedProvider()
        if (provider != im.kaiye.vocalab.ui.screens.ReadingProvider.GEMINI) {
            check(monthlyCostCapGuard.check() is MonthlyCostCapCheckResult.Allowed) { "已达到本月费用上限" }
            return readingClient.feedback(readingStore.profile(provider), wav, reading)
        }
        val (feedback, usage) = try {
            aiService.retellFeedback(wav, reading.article, reading.question, userSettings.value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleAiFailureSideEffects(e)
            throw e
        }
        recordUsageAsync(usage)
        return feedback
    }

    private data class PendingAccentAttempt(
        val wavBytes: ByteArray,
        val durationSeconds: Double,
        val targetText: String,
        val title: String
    )

    /** Sentence fixed when a shadowing recording starts; scoring and saving always use it. */
    private data class AccentRecordingTarget(
        val targetText: String,
        val title: String
    )

    /** A recorded dialogue turn kept until the model successfully answers it (retry source). */
    private data class PendingDialogueTurn(
        val sessionToken: Long,
        val scenario: DialogueScenario,
        val wavBytes: ByteArray,
        val durationSeconds: Double,
        val history: List<DialogueTurn>,
        val seedPhraseText: String?
    )

    private val syncRetryTrigger = MutableStateFlow(0)
    private val practiceOutbox = PracticeOutbox(appContext.noBackupFilesDir, userId)
    private var pendingSettingsSave: UserSettings? = null
    private val _syncSaveError = MutableStateFlow<String?>(null)
    val syncSaveError: StateFlow<String?> = _syncSaveError.asStateFlow()
    private val _syncRetrying = MutableStateFlow(false)
    val syncRetrying: StateFlow<Boolean> = _syncRetrying.asStateFlow()

    val apiConnectionState: StateFlow<ApiConnectionState> = apiKeyStore.state
    val gptLiveConfigState: StateFlow<GptLiveConfig> = apiKeyStore.gptLiveConfig
    val serviceProfiles: StateFlow<ServiceProfilesConfig> = serviceProfileStore.config
    val publicKeyOnboardingDismissed: StateFlow<Boolean> = apiKeyStore.publicKeyOnboardingDismissed
    val monthlyCostCapUsd: StateFlow<Double> = monthlyCostCapStore.capUsd
    val costCapViolation: StateFlow<MonthlyCostCapViolation?> = monthlyCostCapGuard.activeViolation

    private val _openCostCapEditorRequest = MutableStateFlow(0)
    val openCostCapEditorRequest: StateFlow<Int> = _openCostCapEditorRequest.asStateFlow()

    private val _openApiKeyBindingRequest = MutableStateFlow(0)
    val openApiKeyBindingRequest: StateFlow<Int> = _openApiKeyBindingRequest.asStateFlow()

    private val _apiKeyTestState = MutableStateFlow<ApiKeyTestState>(ApiKeyTestState.Idle)
    val apiKeyTestState: StateFlow<ApiKeyTestState> = _apiKeyTestState.asStateFlow()

    private val _textProfileTestState = MutableStateFlow<ApiKeyTestState>(ApiKeyTestState.Idle)
    val textProfileTestState: StateFlow<ApiKeyTestState> = _textProfileTestState.asStateFlow()

    private val _ttsProfileTestState = MutableStateFlow<ApiKeyTestState>(ApiKeyTestState.Idle)
    val ttsProfileTestState: StateFlow<ApiKeyTestState> = _ttsProfileTestState.asStateFlow()

    private val _selectedTab = MutableStateFlow(MainTab.ACCENT)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    private val _showQuotaLedger = MutableStateFlow(false)
    val showQuotaLedger: StateFlow<Boolean> = _showQuotaLedger.asStateFlow()

    private val _showVocabularyBook = MutableStateFlow(false)
    val showVocabularyBook: StateFlow<Boolean> = _showVocabularyBook.asStateFlow()

    val vocabularyEntries: StateFlow<List<VocabularyEntry>> = vocabularyBookStore.entries
    val vocabularyStudyCount: StateFlow<Int> = vocabularyBookStore.studySessionCount

    val importedPhrases: StateFlow<List<PracticePhrase>> = importedPhraseStore.phrases

    val importedPhraseIds: StateFlow<Set<String>> = importedPhraseStore.phrases
        .map { list -> list.mapTo(HashSet(list.size)) { it.id } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = importedPhraseStore.phrases.value.mapTo(HashSet()) { it.id }
        )

    val allPhrases: StateFlow<List<PracticePhrase>> = importedPhraseStore.phrases
        .map { imported -> mergePhrases(CurriculumCatalog.phrases, imported) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = mergePhrases(CurriculumCatalog.phrases, importedPhraseStore.phrases.value)
        )

    private val _phraseImportDialogState = MutableStateFlow<PhraseImportDialogState>(PhraseImportDialogState.Hidden)
    val phraseImportDialogState: StateFlow<PhraseImportDialogState> = _phraseImportDialogState.asStateFlow()

    private var phraseImportJob: Job? = null

    private val _vocabularyStudySession = MutableStateFlow<VocabularyStudySession?>(null)
    val vocabularyStudySession: StateFlow<VocabularyStudySession?> = _vocabularyStudySession.asStateFlow()

    private val _vocabularyStudyTtsNotice = MutableStateFlow<String?>(null)
    val vocabularyStudyTtsNotice: StateFlow<String?> = _vocabularyStudyTtsNotice.asStateFlow()

    // Ear Training (background audio service-backed) state
    private val earTrainingCoordinator = EarTrainingRuntime.coordinator(appContext)
    private val earTrainingStore = EarTrainingRuntime.store(appContext)
    private val ttsAudioCache = EarTrainingRuntime.ttsCache(appContext)
    val earTrainingState: StateFlow<EarTrainingState> = earTrainingCoordinator.state
    val earTrainingCheckpoint: StateFlow<EarTrainingCheckpoint?> = earTrainingStore.checkpoint
    val earTrainingTotalMinutes: StateFlow<Int> = earTrainingStore.totalMinutes

    // Daily Intensive Listening (每日精听 · 归属磨耳朵)
    private val dailyPassageStore = DailyPassageStore(appContext)
    val dailyPassageProgress: StateFlow<DailyPassageStoreSnapshot> = dailyPassageStore.snapshot
    private val _dailyPassages = MutableStateFlow(
        run {
            DailyPassageCatalog.load(appContext)
            DailyPassageCatalog.passages
        }
    )
    val dailyPassages: StateFlow<List<DailyPassage>> = _dailyPassages.asStateFlow()

    private val dailyPassageBackend = AndroidDailyPassageSpeechBackend(
        context = appContext,
        ttsCache = ttsAudioCache,
        aiService = aiService,
        usageLogRecorder = usageLogRecorder,
        usageScope = viewModelScope,
        cfRelayTtsClient = cfRelayTtsClient
    )
    private val dailyPassageCoordinator = DailyPassagePlaybackCoordinator(
        scope = viewModelScope,
        backend = dailyPassageBackend,
        onListeningSecondsElapsed = { deltaSec ->
            earTrainingStore.addListeningSeconds(deltaSec)
        },
        onPassagePassCompleted = { passageId, speed ->
            dailyPassageStore.recordPassCompleted(passageId, speed)
        },
        onSentenceChanged = { passageId, sentenceIndex ->
            dailyPassageStore.updateSentencePosition(passageId, sentenceIndex)
        }
    ).apply {
        focus = SpeechPlaybackFocus.process(appContext)
    }
    val dailyPassageState: StateFlow<DailyPassageUiState> = dailyPassageCoordinator.state

    private var dailyShadowWavBytes: ByteArray? = null
    private var dailyRetellWavBytes: ByteArray? = null

    private val _dailyShadowRecordingActive = MutableStateFlow(false)
    val dailyShadowRecordingActive: StateFlow<Boolean> = _dailyShadowRecordingActive.asStateFlow()

    private val _dailyHasShadowRecording = MutableStateFlow(false)
    val dailyHasShadowRecording: StateFlow<Boolean> = _dailyHasShadowRecording.asStateFlow()

    private val _dailyShadowDurationSec = MutableStateFlow(0f)
    val dailyShadowDurationSec: StateFlow<Float> = _dailyShadowDurationSec.asStateFlow()

    private val _dailyRetellRecordingActive = MutableStateFlow(false)
    val dailyRetellRecordingActive: StateFlow<Boolean> = _dailyRetellRecordingActive.asStateFlow()

    private val _dailyHasRetellRecording = MutableStateFlow(false)
    val dailyHasRetellRecording: StateFlow<Boolean> = _dailyHasRetellRecording.asStateFlow()

    private val _dailyRetellDurationSec = MutableStateFlow(0f)
    val dailyRetellDurationSec: StateFlow<Float> = _dailyRetellDurationSec.asStateFlow()
    val earTrainingQuickResumeEntry: StateFlow<EarTrainingQuickResumeEntryState> =
        observeEarTrainingQuickResumeEntry(
            stateFlow = earTrainingState,
            checkpointFlow = earTrainingCheckpoint,
            allPhrasesFlow = allPhrases
        ).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = resolveEarTrainingQuickResumeEntryState(
                state = earTrainingState.value,
                checkpoint = earTrainingCheckpoint.value,
                allPhrases = allPhrases.value
            )
        )
    val ttsAudioCacheSizeBytes: StateFlow<Long> = ttsAudioCache.totalSizeBytes

    private val earTrainingPreloader = EarTrainingPreloader(
        scope = viewModelScope,
        ttsCache = ttsAudioCache,
        synthesizePhrase = { phrase, accent ->
            val settings = userSettings.value
            if (settings.ttsEngineEnum == TtsEngineMode.CF_RELAY) {
                val audio = cfRelayTtsClient.synthesizeSpeech(phrase.englishText, accent)
                CachedAudioEntry(
                    bytes = audio.audioBytes,
                    mimeType = audio.mimeType
                )
            } else {
                val synthesized = synthesizeSpeechWithBilling(
                    text = phrase.englishText,
                    accent = accent,
                    label = "磨耳朵预下载 · ${phrase.titleZh}",
                    settings = settings,
                    onAudioChunk = null
                )
                recordUsageAsync(synthesized.usage)
                CachedAudioEntry(
                    bytes = synthesized.audioBytes,
                    mimeType = synthesized.mimeType
                )
            }
        }
    )
    val earTrainingPreloadState: StateFlow<EarTrainingPreloadState> = earTrainingPreloader.state

    // Firestore-backed streams with two-tier Flow error unwrapping
    private var lastCloudSettings: UserSettings? = null
    private var settingsStreamFailed = false

    @OptIn(ExperimentalCoroutinesApi::class)
    val userSettings: StateFlow<UserSettings> = syncRetryTrigger
        .flatMapLatest {
            repository.observeUserSettings()
                .onEach { settings ->
                    lastCloudSettings = settings
                    if (settingsStreamFailed) {
                        settingsStreamFailed = false
                        refreshSyncSaveError()
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.e(TAG, "Settings observe error", firestoreError ?: error)
                    settingsStreamFailed = true
                    refreshSyncSaveError()
                    emit(lastCloudSettings ?: UserSettings(userId = userId))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UserSettings(userId = userId)
        )

    /**
     * Full practice history. Progress, review, mastery and archive statistics must be computed
     * from this stream; only display lists use the truncated [sessionsState].
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val allSessionsState: StateFlow<SyncState<List<PracticeSession>>> = syncRetryTrigger
        .flatMapLatest {
            repository.observePracticeSessions(limitCount = null)
                .map<List<PracticeSession>, SyncState<List<PracticeSession>>> { SyncState.Ready(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val root = firestoreError ?: error
                    emit(SyncState.Error(root.message ?: "无法同步练习记录"))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = SyncState.Loading
        )

    val sessionsState: StateFlow<SyncState<List<PracticeSession>>> = allSessionsState
        .map { state -> limitPracticeSessionsForDisplay(state) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = SyncState.Loading
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val usageLogsState: StateFlow<SyncState<List<UsageLog>>> = syncRetryTrigger
        .flatMapLatest {
            repository.observeUsageLogs()
                .map<List<UsageLog>, SyncState<List<UsageLog>>> { SyncState.Ready(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val root = firestoreError ?: error
                    emit(SyncState.Error(root.message ?: "无法同步额度账单"))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = SyncState.Loading
        )

    /** Every usage log of the current local calendar month (no count limit) for the cost cap. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val monthUsageLogsState: StateFlow<SyncState<List<UsageLog>>> = syncRetryTrigger
        .flatMapLatest {
            repository.observeUsageLogsSince(localCalendarMonthStartMillis())
                .map<List<UsageLog>, SyncState<List<UsageLog>>> { SyncState.Ready(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val root = firestoreError ?: error
                    emit(SyncState.Error(root.message ?: "无法同步本月额度账单"))
                }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = SyncState.Loading
        )

    val usageSyncError: StateFlow<String?> = combine(usageLogsState, monthUsageLogsState) { recent, month ->
        (recent as? SyncState.Error)?.message ?: (month as? SyncState.Error)?.message
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = null
    )

    val usageSummary: StateFlow<UsageDashboardSummary> = combine(
        usageLogsState,
        monthUsageLogsState
    ) { recent, month ->
        computeUsageSummary(
            recentLogs = (recent as? SyncState.Ready)?.data.orEmpty(),
            monthLogs = (month as? SyncState.Ready)?.data.orEmpty()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = UsageDashboardSummary()
    )

    // Audio playback & recording streams
    val recordingAmplitude: StateFlow<Float> = recorder.amplitude
    val recordingSeconds: StateFlow<Float> = recorder.durationSeconds
    val recordingMaxSeconds: StateFlow<Float> = recorder.maxDurationSeconds
    val playingAudioKey: StateFlow<String?> = player.playingKey

    private val _ttsLoadingKey = MutableStateFlow<String?>(null)
    val ttsLoadingKey: StateFlow<String?> = _ttsLoadingKey.asStateFlow()

    private val _slowSpeechMode = MutableStateFlow(false)
    val slowSpeechMode: StateFlow<Boolean> = _slowSpeechMode.asStateFlow()

    // Accent Studio state
    private val initialFallbackPhrase: PracticePhrase = CurriculumCatalog.phrases.first()

    private val _selectedLevel = MutableStateFlow(initialFallbackPhrase.level)
    val selectedLevel: StateFlow<PhraseLevel> = _selectedLevel.asStateFlow()

    private val _selectedPhrase = MutableStateFlow(initialFallbackPhrase)
    val selectedPhrase: StateFlow<PracticePhrase> = _selectedPhrase.asStateFlow()

    private val _customSentence = MutableStateFlow("")
    val customSentence: StateFlow<String> = _customSentence.asStateFlow()

    private val _dailyTargetRevealed = MutableStateFlow(false)
    val dailyTargetRevealed: StateFlow<Boolean> = _dailyTargetRevealed.asStateFlow()

    private var initialPhraseInitialized = false

    private fun currentAllPhrases(): List<PracticePhrase> = allPhrases.value

    val phraseProgressByText: StateFlow<Map<String, PhraseProgress>> = combine(
        allSessionsState,
        allPhrases
    ) { state, phrases ->
        val sessions = (state as? SyncState.Ready)?.data.orEmpty()
        computePhraseProgressMap(phrases, sessions)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = computePhraseProgressMap(currentAllPhrases(), emptyList())
    )

    val todayReviewItems: StateFlow<List<TodayReviewItem>> = combine(
        allSessionsState,
        allPhrases
    ) { state, phrases ->
        val sessions = (state as? SyncState.Ready)?.data.orEmpty()
        computeTodayReviewRecommendations(
            phrases = phrases,
            sessions = sessions
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    val archiveStats: StateFlow<ArchiveStatsSummary> = combine(
        allSessionsState,
        allPhrases
    ) { state, phrases ->
        val sessions = (state as? SyncState.Ready)?.data.orEmpty()
        computeArchiveStats(
            phrases = phrases,
            sessions = sessions
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = computeArchiveStats(currentAllPhrases(), emptyList())
    )

    val phraseMastery: StateFlow<PhraseMastery> = combine(
        allSessionsState,
        selectedPhrase,
        customSentence
    ) { state, phrase, custom ->
        val sessions = (state as? SyncState.Ready)?.data ?: return@combine PhraseMastery(MasteryStatus.NONE)
        val targetText = custom.ifBlank { phrase.englishText }
        val attempts = sessions.filter { it.isGeminiAccentSession() && it.targetText == targetText }
        computeMastery(attempts)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = PhraseMastery(MasteryStatus.NONE)
    )

    /** Weak-word mastery over the full practice history (not the truncated display list). */
    val wordMasterySummary: StateFlow<WordMasterySummary> = allSessionsState
        .map { state -> computeWordMastery((state as? SyncState.Ready)?.data.orEmpty()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = WordMasterySummary()
        )

    val masteredTargetTexts: StateFlow<Set<String>> = phraseProgressByText
        .map { progressMap ->
            progressMap
                .filterValues { it.state == PhraseLearningState.MASTERED }
                .keys
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptySet()
        )

    val bestBandByText: StateFlow<Map<String, ScoreBand>> = phraseProgressByText
        .map { progressMap ->
            progressMap.mapNotNull { (text, progress) ->
                progress.bestScore?.let { text to scoreBand(it) }
            }.toMap()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyMap()
        )

    private val _accentRecordingActive = MutableStateFlow(false)
    val accentRecordingActive: StateFlow<Boolean> = _accentRecordingActive.asStateFlow()

    private val _accentAnalyzing = MutableStateFlow(false)
    val accentAnalyzing: StateFlow<Boolean> = _accentAnalyzing.asStateFlow()

    private val _latestReport = MutableStateFlow<PronunciationReport?>(null)
    val latestReport: StateFlow<PronunciationReport?> = _latestReport.asStateFlow()

    private val _accentError = MutableStateFlow<String?>(null)
    val accentError: StateFlow<String?> = _accentError.asStateFlow()

    private var latestAccentWavBytes: ByteArray? = null
    private var pendingAccentAttempt: PendingAccentAttempt? = null
    private var accentRecordingTarget: AccentRecordingTarget? = null
    private var accentScoringJob: Job? = null
    private var accentScoringToken: Long = 0L
    private val _hasLatestAccentRecording = MutableStateFlow(false)
    val hasLatestAccentRecording: StateFlow<Boolean> = _hasLatestAccentRecording.asStateFlow()
    private val _latestAccentDurationSec = MutableStateFlow(0f)
    val latestAccentDurationSec: StateFlow<Float> = _latestAccentDurationSec.asStateFlow()
    private val _accentScoreFailed = MutableStateFlow(false)
    val accentScoreFailed: StateFlow<Boolean> = _accentScoreFailed.asStateFlow()

    // Typing Mode (silent practice) state
    private val _studioPracticeMode = MutableStateFlow(StudioPracticeMode.ACCENT)
    val studioPracticeMode: StateFlow<StudioPracticeMode> = _studioPracticeMode.asStateFlow()

    private val _typingState = MutableStateFlow<TypingPracticeUiState?>(null)
    val typingState: StateFlow<TypingPracticeUiState?> = _typingState.asStateFlow()

    // Fluency Drill state & unscored temporary audio channel (in-memory, discarded on exit)
    val fluencyDrillCount: StateFlow<Int> = fluencyDrillStore.drillCount
    val recentFluencyAverage: StateFlow<Int?> = allSessionsState
        .map { state ->
            val sessions = (state as? SyncState.Ready)?.data.orEmpty()
            computeRecentFluencyAverage(sessions, limit = 10)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null
        )

    private val _fluencyDrillSession = MutableStateFlow<FluencyDrillSession?>(null)
    val fluencyDrillSession: StateFlow<FluencyDrillSession?> = _fluencyDrillSession.asStateFlow()

    private var fluencyEntryWavBytes: ByteArray? = null
    private var fluencyEntrySessionId: String? = null
    private var drillTempWavBytes: ByteArray? = null
    private var drillStopJob: Job? = null

    private val _drillRecordingActive = MutableStateFlow(false)
    val drillRecordingActive: StateFlow<Boolean> = _drillRecordingActive.asStateFlow()

    private val _hasDrillTempRecording = MutableStateFlow(false)
    val hasDrillTempRecording: StateFlow<Boolean> = _hasDrillTempRecording.asStateFlow()

    private val _drillTempDurationSec = MutableStateFlow(0f)
    val drillTempDurationSec: StateFlow<Float> = _drillTempDurationSec.asStateFlow()

    private val _drillError = MutableStateFlow<String?>(null)
    val drillError: StateFlow<String?> = _drillError.asStateFlow()

    // Single-word pronunciation scoring state for Accuracy Drill word steps
    private data class PendingDrillWordAttempt(
        val wavBytes: ByteArray,
        val durationSeconds: Double,
        val targetWord: String,
        val expectedIpa: String
    )
    private var drillWordScoringJob: Job? = null
    private var drillWordScoringToken: Long = 0L
    private var pendingDrillWordAttempt: PendingDrillWordAttempt? = null

    private val _drillWordScoring = MutableStateFlow(false)
    val drillWordScoring: StateFlow<Boolean> = _drillWordScoring.asStateFlow()

    private val _drillWordScore = MutableStateFlow<WordPronunciationScore?>(null)
    val drillWordScore: StateFlow<WordPronunciationScore?> = _drillWordScore.asStateFlow()

    private val _drillWordScoreFailed = MutableStateFlow(false)
    val drillWordScoreFailed: StateFlow<Boolean> = _drillWordScoreFailed.asStateFlow()

    // Accuracy Drill state (reuses unscored temporary drill recording channel)
    val accuracyDrillCount: StateFlow<Int> = accuracyDrillStore.drillCount
    val recentAccuracyAverage: StateFlow<Int?> = allSessionsState
        .map { state ->
            val sessions = (state as? SyncState.Ready)?.data.orEmpty()
            computeRecentAccuracyAverage(sessions, limit = 10)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null
        )

    private val _accuracyDrillSession = MutableStateFlow<AccuracyDrillSession?>(null)
    val accuracyDrillSession: StateFlow<AccuracyDrillSession?> = _accuracyDrillSession.asStateFlow()

    private var accuracyEntryWavBytes: ByteArray? = null

    // In-memory contextual word lookup cache keyed by (phraseId + word.lowercase)
    private val wordLookupCache = LinkedHashMap<String, WordLookupResult>()
    private var wordLookupJob: Job? = null
    private val _wordLookupState = MutableStateFlow<WordLookupState>(WordLookupState.Idle)
    val wordLookupState: StateFlow<WordLookupState> = _wordLookupState.asStateFlow()

    // Dialogue Coach state
    private val _reviewTurn = MutableStateFlow<String?>(null)
    val reviewTurn = _reviewTurn.asStateFlow()
    private val reviewAudio = LinkedHashMap<String, ByteArray>()
    private val _reviewIds = MutableStateFlow(emptySet<String>())
    val reviewIds = _reviewIds.asStateFlow()
    private val dialogueUserAudioMap = LinkedHashMap<String, ByteArray>()
    private val _recordedTurnIds = MutableStateFlow<Set<String>>(emptySet())
    val recordedTurnIds: StateFlow<Set<String>> = _recordedTurnIds.asStateFlow()

    private val _activeScenario = MutableStateFlow<DialogueScenario?>(null)
    val activeScenario: StateFlow<DialogueScenario?> = _activeScenario.asStateFlow()

    private val _dialogueTurns = MutableStateFlow<List<DialogueTurn>>(emptyList())
    val dialogueTurns: StateFlow<List<DialogueTurn>> = _dialogueTurns.asStateFlow()

    private val _dialogueRecordingActive = MutableStateFlow(false)
    val dialogueRecordingActive: StateFlow<Boolean> = _dialogueRecordingActive.asStateFlow()

    private val _dialogueProcessing = MutableStateFlow(false)
    val dialogueProcessing: StateFlow<Boolean> = _dialogueProcessing.asStateFlow()

    private val _dialogueError = MutableStateFlow<String?>(null)
    val dialogueError: StateFlow<String?> = _dialogueError.asStateFlow()

    private val _dialogueSeedPhraseText = MutableStateFlow<String?>(null)
    val dialogueSeedPhraseText: StateFlow<String?> = _dialogueSeedPhraseText.asStateFlow()

    private var dialogueOpeningJob: Job? = null
    private var dialogueTurnJob: Job? = null
    private var dialogueSessionToken: Long = 0L
    private val dialogueSubmission = DialogueSubmission<PendingDialogueTurn>()

    private val _dialogueTurnRetryAvailable = MutableStateFlow(false)
    val dialogueTurnRetryAvailable: StateFlow<Boolean> = _dialogueTurnRetryAvailable.asStateFlow()

    // Live Real-time Dialogue state (Firebase AI Logic Live API)
    private val _showLiveDialogue = MutableStateFlow(false)
    val showLiveDialogue: StateFlow<Boolean> = _showLiveDialogue.asStateFlow()

    private val liveDialogueController = LiveDialogueController(
        scope = viewModelScope,
        costCapGuard = monthlyCostCapGuard,
        routeModeProvider = { apiKeyStore.state.value.routeMode },
        reviewTranscript = { scenario, entries, accent, settings ->
            aiService.reviewLiveDialogueTranscript(
                scenario = scenario,
                entries = entries,
                accent = accent,
                settings = settings
            )
        },
        recordUsage = { usage -> recordUsageAsync(usage) },
        onAiFailureSideEffects = { error -> handleAiFailureSideEffects(error) },
        liveEngineProvider = { apiKeyStore.gptLiveConfig.value.engine },
        gptConnector = GptLiveSessionConnector(
            connectionProvider = {
                val config = apiKeyStore.gptLiveConfig.value
                val key = apiKeyStore.getGptLiveApiKey()
                if (config.baseUrl.isBlank() || key.isNullOrBlank()) {
                    null
                } else {
                    GptLiveConnection(baseUrl = config.baseUrl, apiKey = key)
                }
            }
        )
    )
    val liveDialogueState: StateFlow<LiveDialogueUiState> = liveDialogueController.state

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _apiKeyRequiredNotice = MutableStateFlow<String?>(null)
    val apiKeyRequiredNotice: StateFlow<String?> = _apiKeyRequiredNotice.asStateFlow()

    init {
        viewModelScope.launch {
            practiceOutbox.restore()
            refreshSyncSaveError()
        }
        monthlyCostCapGuard.resetForUserSwitch()
        usageLogRecorder.onUserSessionStarted(userId)
        initializeDefaultPhraseFromSessions()
        viewModelScope.launch {
            combine(usageLogsState, monthUsageLogsState) { recent, month ->
                val recentEntries = (recent as? SyncState.Ready)?.data?.toCostEntries()
                val monthEntries = (month as? SyncState.Ready)?.data?.toCostEntries()
                if (recentEntries == null && monthEntries == null) {
                    null
                } else {
                    mergeCostEntriesById(monthEntries.orEmpty(), recentEntries.orEmpty())
                }
            }.collect { merged ->
                if (merged != null) {
                    monthlyCostCapGuard.syncUsageLogs(merged)
                    usageLogRecorder.markConfirmed(merged.map { it.first })
                }
            }
        }
        viewModelScope.launch {
            usageLogRecorder.failedCount.collect {
                refreshSyncSaveError()
            }
        }
        viewModelScope.launch {
            usageSyncError.collect {
                refreshSyncSaveError()
            }
        }
        viewModelScope.launch {
            ttsAudioCache.refreshTotalSizeBytes()
        }
        viewModelScope.launch {
            userSettings.collect { settings ->
                EarTrainingRuntime.updateSpeechConfig(appContext, settings)
                dailyPassageBackend.updateSettings(settings)
            }
        }
        initializeRecommendedDailyPassage()
        viewModelScope.launch {
            combine(
                earTrainingState.map { it.category to it.playlist }.distinctUntilChanged(),
                userSettings.map { it.accentEnum to it.ttsEngineEnum }.distinctUntilChanged(),
                ttsAudioCache.cacheRevision,
                allPhrases
            ) { (category, _), (accent, engine), _, phrases ->
                val targetPhrases = buildEarTrainingPlaylist(phrases, category, shuffle = false)
                Triple(category, targetPhrases, accent to engine)
            }.collect { (category, targetPhrases, accentAndEngine) ->
                val (accent, engine) = accentAndEngine
                earTrainingPreloader.refreshStatus(category, accent, targetPhrases, engine = engine)
            }
        }
    }

    private fun initializeDefaultPhraseFromSessions() {
        viewModelScope.launch {
            val firstLoaded = allSessionsState.first { it !is SyncState.Loading }
            if (initialPhraseInitialized) return@launch
            initialPhraseInitialized = true

            val phrases = currentAllPhrases()
            if (phrases.isEmpty()) return@launch
            val sessions = (firstLoaded as? SyncState.Ready)?.data.orEmpty()
            val progress = computePhraseProgressMap(phrases, sessions)
            val landingPhrase = pickContinueLearningPhrase(phrases, progress)
            if (_selectedPhrase.value.id != landingPhrase.id) {
                _selectedPhrase.value = landingPhrase
                _dailyTargetRevealed.value = false
            }
            if (_selectedLevel.value != landingPhrase.level) {
                _selectedLevel.value = landingPhrase.level
            }
        }
    }

    fun selectTab(tab: MainTab) {
        if (_selectedTab.value == tab && !_showSettings.value && !_showQuotaLedger.value && !_showVocabularyBook.value) return
        if (_vocabularyStudySession.value != null) {
            exitVocabularyStudy()
        }
        _showSettings.value = false
        _showQuotaLedger.value = false
        _showVocabularyBook.value = false
        if (tab != MainTab.ACCENT) {
            cancelAccentRecordingAndScoring()
            dismissWordLookup()
            if (_fluencyDrillSession.value != null) {
                exitFluencyDrill()
            } else if (_accuracyDrillSession.value != null) {
                exitAccuracyDrill()
            } else if (_drillRecordingActive.value) {
                cancelDrillRecording()
            }
        }
        if (tab != MainTab.DIALOGUE) {
            liveDialogueController.stopIfActive(triggerReview = false)
        }
        if (tab == MainTab.EAR_TRAINING) {
            earTrainingCoordinator.ensurePlaylistLoaded()
            earTrainingCoordinator.restoreCheckpointIfIdle()
        }
        _selectedTab.value = tab
    }

    fun openSettings() {
        liveDialogueController.stopIfActive(triggerReview = false)
        _showQuotaLedger.value = false
        _showSettings.value = true
        viewModelScope.launch {
            ttsAudioCache.refreshTotalSizeBytes()
        }
    }

    fun closeSettings() {
        _showQuotaLedger.value = false
        _showSettings.value = false
    }

    fun openQuotaLedger() {
        liveDialogueController.stopIfActive(triggerReview = false)
        if (_vocabularyStudySession.value != null) {
            exitVocabularyStudy()
        }
        _showQuotaLedger.value = true
    }

    fun closeQuotaLedger() {
        _showQuotaLedger.value = false
    }

    fun openVocabularyBook() {
        _showQuotaLedger.value = false
        _showVocabularyBook.value = true
    }

    fun closeVocabularyBook() {
        if (_vocabularyStudySession.value != null) {
            exitVocabularyStudy()
        }
        _showVocabularyBook.value = false
    }

    fun addWordToVocabularyBook(
        word: String,
        ipa: String,
        meaning: String,
        sourceSentence: String
    ): Boolean {
        val added = vocabularyBookStore.addWord(
            word = word,
            ipa = ipa,
            meaning = meaning,
            sourceSentence = sourceSentence
        )
        if (added) {
            _toastMessage.value = "已加入生词本"
        }
        return added
    }

    fun removeVocabularyWord(word: String) {
        val audioKey = vocabularyAudioKey(word)
        if (playingAudioKey.value == audioKey) {
            player.stop()
        }
        vocabularyBookStore.removeWord(word)
    }

    fun playVocabularyWord(entry: VocabularyEntry) {
        playSpeech(
            audioKey = vocabularyAudioKey(entry.word),
            text = entry.word,
            label = "生词本 · ${entry.word}"
        )
    }

    fun resetVocabularyWordToLearning(word: String) {
        if (vocabularyBookStore.resetMasteryToLearning(word)) {
            _toastMessage.value = "已将「$word」重置回学习中"
        }
    }

    // --- T44 Progressive Vocabulary Study Session ---

    fun startVocabularyStudy() {
        val session = createVocabularyStudySession(
            allEntries = vocabularyBookStore.entries.value,
            curriculumPhrases = currentAllPhrases(),
            sessionSeed = vocabularyBookStore.studySessionCount.value.toLong()
        )
        if (session == null) {
            _toastMessage.value = "当前无可学生词，请先去练句收藏"
            return
        }
        stopDrillPlaybackAndClearTemp()
        _vocabularyStudyTtsNotice.value = null
        openVocabularyBook()
        _vocabularyStudySession.value = session
    }

    fun exitVocabularyStudy() {
        stopDrillPlaybackAndClearTemp()
        _vocabularyStudyTtsNotice.value = null
        _vocabularyStudySession.value = null
    }

    fun advanceVocabularyFromRecognize() {
        val session = _vocabularyStudySession.value ?: return
        if (session.stage != VocabularyStudyStage.RECOGNIZE) return
        player.stop()
        _vocabularyStudyTtsNotice.value = null
        _vocabularyStudySession.value = session.copy(stage = VocabularyStudyStage.MEANING_QUIZ)
    }

    fun submitVocabularyMeaningChoice(option: String) {
        val session = _vocabularyStudySession.value ?: return
        if (session.stage != VocabularyStudyStage.MEANING_QUIZ) return
        val item = session.currentItem ?: return
        if (item.meaningGrade != null) return

        val grade = gradeMeaningQuiz(
            correctMeaning = item.meaningQuiz.correctMeaning,
            selectedOption = option
        )
        val updatedItems = session.items.toMutableList()
        updatedItems[session.currentIndex] = item.copy(meaningGrade = grade)
        _vocabularyStudySession.value = session.copy(items = updatedItems)
    }

    fun advanceVocabularyFromMeaning() {
        val session = _vocabularyStudySession.value ?: return
        if (session.stage != VocabularyStudyStage.MEANING_QUIZ) return
        val item = session.currentItem ?: return
        if (item.meaningGrade == null) return
        _vocabularyStudySession.value = session.copy(stage = VocabularyStudyStage.SENTENCE_BLANK)
    }

    fun submitVocabularyBlankChoice(option: String) {
        val session = _vocabularyStudySession.value ?: return
        if (session.stage != VocabularyStudyStage.SENTENCE_BLANK) return
        val item = session.currentItem ?: return
        if (item.blankGrade != null) return

        val grade = gradeFillBlank(
            correctWord = item.blankQuiz.correctWord,
            selectedOption = option
        )
        val updatedItems = session.items.toMutableList()
        updatedItems[session.currentIndex] = item.copy(blankGrade = grade)
        _vocabularyStudySession.value = session.copy(items = updatedItems)
    }

    fun advanceVocabularyFromBlank() {
        val session = _vocabularyStudySession.value ?: return
        if (session.stage != VocabularyStudyStage.SENTENCE_BLANK) return
        val item = session.currentItem ?: return
        if (item.blankGrade == null) return
        stopDrillPlaybackAndClearTemp()
        _vocabularyStudyTtsNotice.value = null
        _vocabularyStudySession.value = session.copy(stage = VocabularyStudyStage.SHADOW_READ)
    }

    fun completeVocabularyShadowStep(skipped: Boolean) {
        val session = _vocabularyStudySession.value ?: return
        if (session.stage != VocabularyStudyStage.SHADOW_READ) return
        val item = session.currentItem ?: return

        val shadowRecorded = !skipped && _hasDrillTempRecording.value
        stopDrillPlaybackAndClearTemp()
        _vocabularyStudyTtsNotice.value = null

        val passed = item.passedAllGradedStages
        val transition = vocabularyBookStore.recordStudyResult(
            word = item.entry.word,
            passed = passed
        )
        val resultingState = transition?.newState ?: masteryStateOf(item.entry.mastery)
        val newlyMastered = transition?.newlyMastered == true

        val updatedItems = session.items.toMutableList()
        updatedItems[session.currentIndex] = item.copy(shadowRecorded = shadowRecorded)

        val itemResult = VocabularyStudyItemResult(
            entry = item.entry.copy(mastery = resultingState.level),
            meaningCorrect = item.meaningGrade?.isCorrect == true,
            blankCorrect = item.blankGrade?.isCorrect == true,
            shadowRecorded = shadowRecorded,
            passed = passed,
            resultingState = resultingState,
            newlyMastered = newlyMastered
        )
        val updatedResults = session.results + itemResult

        val nextIndex = session.currentIndex + 1
        if (nextIndex < updatedItems.size) {
            _vocabularyStudySession.value = session.copy(
                items = updatedItems,
                currentIndex = nextIndex,
                stage = VocabularyStudyStage.RECOGNIZE,
                results = updatedResults
            )
        } else {
            if (!session.sessionCountRecorded) {
                vocabularyBookStore.incrementStudySessionCount()
            }
            _vocabularyStudySession.value = session.copy(
                items = updatedItems,
                stage = VocabularyStudyStage.SUMMARY,
                results = updatedResults,
                sessionCountRecorded = true
            )
        }
    }

    /**
     * Plays TTS during vocabulary study using the existing TTS channel and cache:
     * - Device TTS plays locally without network or AI cost.
     * - Gemini TTS checks disk cache first: cache hits always play normally even when offline or at T45 cap.
     * - On cache miss: if T45 monthly cost cap is reached or network/synthesis fails, degrades cleanly to
     *   read-only mode with an inline notice without blocking or interrupting the study session.
     */
    fun playVocabularyStudySpeech(
        audioKey: String,
        text: String,
        label: String,
        accent: AccentType = userSettings.value.accentEnum
    ) {
        if (text.isBlank() || isRecordingSpeech()) return
        if (playingAudioKey.value == audioKey) {
            player.stop()
            return
        }
        val settings = userSettings.value

        if (settings.ttsEngineEnum == TtsEngineMode.DEVICE_TTS) {
            _vocabularyStudyTtsNotice.value = null
            player.speakWithDeviceTts(
                scope = viewModelScope,
                key = audioKey,
                text = text,
                accent = accent,
                slowMode = false,
                onError = {
                    _vocabularyStudyTtsNotice.value = "当前语音播放不可用，已降级为只看不听模式，可继续学习"
                }
            )
            return
        }

        val engine = settings.ttsEngineEnum
        val cacheKey = ttsSpeechCacheKey(engine, accent.code, text)
        player.prepare(viewModelScope, audioKey, { _vocabularyStudyTtsNotice.value = it }) prepare@{ current ->
            val cached = player.ttsCache.get(cacheKey)
            if (!current()) return@prepare
            if (cached != null) {
                _vocabularyStudyTtsNotice.value = null
                player.playPcmOrWav(
                    scope = viewModelScope,
                    key = audioKey,
                    audioBytes = cached.bytes,
                    mimeType = cached.mimeType,
                    slowMode = false,
                    onError = {
                        _vocabularyStudyTtsNotice.value = "缓存音频播放失败，已降级为只看不听模式，可继续学习"
                    }
                )
                return@prepare
            }

            if (engine == TtsEngineMode.CF_RELAY) {
                _vocabularyStudyTtsNotice.value = null
                _ttsLoadingKey.value = audioKey
                player.playFetchedAudio(
                    scope = viewModelScope,
                    key = audioKey,
                    slowMode = { false },
                    onAudioReady = {
                        if (_ttsLoadingKey.value == audioKey) {
                            _ttsLoadingKey.value = null
                        }
                    },
                    onError = { msg ->
                        _vocabularyStudyTtsNotice.value = msg
                    },
                    onFinally = {
                        if (_ttsLoadingKey.value == audioKey) {
                            _ttsLoadingKey.value = null
                        }
                    }
                ) {
                    val audio = cfRelayTtsClient.synthesizeSpeech(text, accent)
                    player.ttsCache.put(cacheKey, audio.audioBytes, audio.mimeType)
                    audio.audioBytes to audio.mimeType
                }
                return@prepare
            }

            if (monthlyCostCapGuard.check() is MonthlyCostCapCheckResult.Blocked) {
                _vocabularyStudyTtsNotice.value = "本月 AI 费用已达上限，未缓存词已降级为只看不听模式（已缓存词仍可正常播）"
                return@prepare
            }

            _vocabularyStudyTtsNotice.value = null
            _ttsLoadingKey.value = audioKey
            player.playPcmStream(
                scope = viewModelScope,
                key = audioKey,
                onFirstChunkPlaying = {
                    if (_ttsLoadingKey.value == audioKey) {
                        _ttsLoadingKey.value = null
                    }
                },
                onError = {
                    _vocabularyStudyTtsNotice.value = "当前离线或语音合成不可用，已降级为只看不听模式，可继续学习"
                },
                onFinally = {
                    if (_ttsLoadingKey.value == audioKey) {
                        _ttsLoadingKey.value = null
                    }
                }
            ) { emitChunk ->
                try {
                    val synthesized = synthesizeSpeechWithBilling(
                        text = text,
                        accent = accent,
                        label = label,
                        settings = settings,
                        onAudioChunk = emitChunk
                    )
                    player.ttsCache.put(cacheKey, synthesized.audioBytes, synthesized.mimeType)
                    recordUsageAsync(synthesized.usage)
                } catch (e: MonthlyCostCapExceededException) {
                    _vocabularyStudyTtsNotice.value = "本月 AI 费用已达上限，未缓存词已降级为只看不听模式（已缓存词仍可正常播）"
                    throw e
                }
            }
        }
    }

    // --- Ear Training (磨耳朵) Controls ---

    fun selectEarTrainingCategory(category: EarTrainingCategory) {
        earTrainingCoordinator.selectCategory(category)
    }

    fun setEarTrainingShuffle(enabled: Boolean) {
        earTrainingCoordinator.setShuffleEnabled(enabled)
    }

    fun dispatchEarTrainingPlaybackCommand(command: EarTrainingPlaybackCommand) {
        executeEarTrainingPlaybackCommand(
            command = command,
            currentState = { earTrainingState.value },
            ensurePlaylistLoaded = { earTrainingCoordinator.ensurePlaylistLoaded() },
            restoreCheckpointIfIdle = { earTrainingCoordinator.restoreCheckpointIfIdle() },
            startPlayback = {
                EarTrainingRuntime.updateSpeechConfig(appContext, userSettings.value)
                EarTrainingPlaybackService.startPlayback(appContext)
            },
            pausePlayback = {
                EarTrainingPlaybackService.pausePlayback(appContext)
            }
        )
    }

    fun playEarTraining() {
        dispatchEarTrainingPlaybackCommand(EarTrainingPlaybackCommand.PLAY)
    }

    fun pauseEarTraining() {
        dispatchEarTrainingPlaybackCommand(EarTrainingPlaybackCommand.PAUSE)
    }

    fun resumeEarTraining() {
        dispatchEarTrainingPlaybackCommand(EarTrainingPlaybackCommand.RESUME)
    }

    fun openEarTrainingAndResume() {
        selectTab(MainTab.EAR_TRAINING)
        resumeEarTraining()
    }

    fun nextEarTrainingPhrase() {
        earTrainingCoordinator.next()
    }

    fun previousEarTrainingPhrase() {
        earTrainingCoordinator.previous()
    }

    fun stopEarTraining() {
        EarTrainingPlaybackService.stopPlayback(appContext)
    }

    fun preloadCurrentEarTrainingPlaylist() {
        if (userSettings.value.ttsEngineEnum == TtsEngineMode.DEVICE_TTS) {
            _toastMessage.value = "当前为系统朗读模式，已支持离线播放；切换至 Gemini TTS 后可预下载"
            return
        }
        earTrainingCoordinator.ensurePlaylistLoaded()
        val state = earTrainingState.value
        val phrases = buildEarTrainingPlaylist(
            allPhrases = currentAllPhrases(),
            category = state.category,
            shuffle = false
        )
        earTrainingPreloader.startPreload(
            category = state.category,
            accent = userSettings.value.accentEnum,
            phrases = phrases,
            engine = userSettings.value.ttsEngineEnum
        )
    }

    fun cancelEarTrainingPreload() {
        earTrainingPreloader.cancel()
    }

    fun retryFailedEarTrainingPreload() {
        if (userSettings.value.ttsEngineEnum == TtsEngineMode.DEVICE_TTS) {
            _toastMessage.value = "当前为系统朗读模式，已支持离线播放；切换至 Gemini TTS 后可预下载"
            return
        }
        val state = earTrainingState.value
        val phrases = buildEarTrainingPlaylist(
            allPhrases = currentAllPhrases(),
            category = state.category,
            shuffle = false
        )
        earTrainingPreloader.retryFailed(
            category = state.category,
            accent = userSettings.value.accentEnum,
            phrases = phrases,
            engine = userSettings.value.ttsEngineEnum
        )
    }

    fun clearTtsAudioCache() {
        earTrainingPreloader.cancel()
        viewModelScope.launch {
            ttsAudioCache.clear()
            _toastMessage.value = "已清除音频缓存"
        }
    }

    // --- Daily Intensive Listening (每日精听 · 归属磨耳朵) ---

    private fun initializeRecommendedDailyPassage() {
        val passages = _dailyPassages.value
        if (passages.isEmpty()) return
        val recommended = recommendDailyPassage(passages) ?: passages.first()
        val record = dailyPassageStore.snapshot.value.recordFor(recommended.id)
        dailyPassageCoordinator.selectPassage(
            passage = recommended,
            recommendedPassageId = recommended.id,
            persistedPasses = record.listenPasses,
            persistedSentenceIndex = record.lastSentenceIndex,
            persistedSpeeds = record.speedsUsed,
            resetStep = true
        )
    }

    fun selectDailyPassage(passageId: String) {
        val passage = _dailyPassages.value.firstOrNull { it.id == passageId } ?: return
        stopDailyPassageRecordingsIfActive()
        dailyShadowWavBytes = null
        dailyRetellWavBytes = null
        _dailyHasShadowRecording.value = false
        _dailyShadowDurationSec.value = 0f
        _dailyHasRetellRecording.value = false
        _dailyRetellDurationSec.value = 0f
        val recommended = recommendDailyPassage(_dailyPassages.value)
        val record = dailyPassageStore.snapshot.value.recordFor(passage.id)
        dailyPassageCoordinator.selectPassage(
            passage = passage,
            recommendedPassageId = recommended?.id,
            persistedPasses = record.listenPasses,
            persistedSentenceIndex = record.lastSentenceIndex,
            persistedSpeeds = record.speedsUsed,
            resetStep = true
        )
    }

    fun setDailyPassageStep(step: IntensiveListeningStep) {
        if (step != IntensiveListeningStep.SHADOW_READ && _dailyShadowRecordingActive.value) {
            stopDailyPassageShadowRecording()
        }
        if (step != IntensiveListeningStep.RETELL_CHECKIN && _dailyRetellRecordingActive.value) {
            stopDailyPassageRetellRecording()
        }
        dailyPassageCoordinator.setStep(step)
    }

    fun advanceDailyPassageStep() {
        val next = dailyPassageState.value.step.next() ?: return
        setDailyPassageStep(next)
    }

    fun toggleDailyPassagePlayPause() {
        stopDailyPassageRecordingsIfActive()
        player.stop()
        dailyPassageBackend.updateSettings(userSettings.value)
        dailyPassageCoordinator.togglePlayPause()
    }

    fun pauseDailyPassagePlayback() {
        dailyPassageCoordinator.pause()
    }

    fun setDailyPassageSpeed(speed: SpeechSpeed) {
        dailyPassageCoordinator.setSpeed(speed)
    }

    fun setDailyPassageLoopMode(mode: DailyPassageLoopMode) {
        dailyPassageCoordinator.setLoopMode(mode)
    }

    fun toggleDailyPassageSentenceLoop() {
        dailyPassageCoordinator.toggleSentenceLoop()
    }

    fun toggleDailyPassagePassageLoop() {
        dailyPassageCoordinator.togglePassageLoop()
    }

    fun seekDailyPassageSentence(index: Int, autoPlay: Boolean = true) {
        stopDailyPassageRecordingsIfActive()
        player.stop()
        dailyPassageBackend.updateSettings(userSettings.value)
        dailyPassageCoordinator.seekToSentence(index, autoPlay = autoPlay)
    }

    fun nextDailyPassageSentence() {
        dailyPassageCoordinator.nextSentence()
    }

    fun previousDailyPassageSentence() {
        dailyPassageCoordinator.previousSentence()
    }

    fun restartDailyPassage() {
        stopDailyPassageRecordingsIfActive()
        player.stop()
        dailyPassageBackend.updateSettings(userSettings.value)
        dailyPassageCoordinator.restartPassage(autoPlay = true)
    }

    fun toggleDailyPassageChineseTranslation() {
        dailyPassageCoordinator.toggleChineseTranslation()
    }

    fun toggleDailyPassageBlindPeek() {
        dailyPassageCoordinator.toggleBlindPeekText()
    }

    fun toggleDailyPassageRetellPeek() {
        dailyPassageCoordinator.toggleRetellPeekText()
    }

    fun setDailyPassageShadowSentenceOnly(sentenceOnly: Boolean) {
        dailyPassageCoordinator.setShadowSentenceOnly(sentenceOnly)
    }

    fun setDailyPassageComprehension(percent: Int) {
        dailyPassageCoordinator.setComprehensionPercent(percent)
    }

    fun playDailyPassageKeyPhrase(phrase: String) {
        if (phrase.isBlank()) return
        dailyPassageCoordinator.pause()
        playSpeech(
            audioKey = "daily_kp_${phrase.lowercase(Locale.ROOT)}",
            text = phrase,
            label = "每日精听词组 · $phrase"
        )
    }

    fun toggleDailyPassageShadowRecording() {
        if (_dailyShadowRecordingActive.value) {
            stopDailyPassageShadowRecording()
            return
        }
        if (_accentRecordingActive.value || _dialogueRecordingActive.value || _drillRecordingActive.value || _dailyRetellRecordingActive.value) {
            return
        }
        dailyPassageCoordinator.pause()
        player.stop()
        val started = recorder.startRecording(
            scope = viewModelScope,
            maxDurationSeconds = DIALOGUE_MAX_RECORD_SECONDS,
            onMaxDurationReached = { stopDailyPassageShadowRecording() },
            onError = { msg ->
                _dailyShadowRecordingActive.value = false
                _toastMessage.value = msg
            }
        )
        _dailyShadowRecordingActive.value = started
    }

    private fun stopDailyPassageShadowRecording() {
        if (!_dailyShadowRecordingActive.value) return
        _dailyShadowRecordingActive.value = false
        viewModelScope.launch {
            val recorded = recorder.stopRecording()
            if (recorded == null) {
                _toastMessage.value = "录音太短，请再跟读一次。"
                return@launch
            }
            dailyShadowWavBytes = recorded.wavBytes
            _dailyHasShadowRecording.value = true
            _dailyShadowDurationSec.value = recorded.durationSeconds.toFloat()
        }
    }

    fun playDailyPassageShadowRecording() {
        if (playingAudioKey.value == DAILY_PASSAGE_SHADOW_AUDIO_KEY) {
            player.stop()
            return
        }
        val wav = dailyShadowWavBytes
        if (wav == null || wav.isEmpty()) {
            _toastMessage.value = "还没有跟读录音，先录一段吧。"
            return
        }
        dailyPassageCoordinator.pause()
        player.playPcmOrWav(
            scope = viewModelScope,
            key = DAILY_PASSAGE_SHADOW_AUDIO_KEY,
            audioBytes = wav,
            mimeType = "audio/wav",
            slowMode = false,
            onError = { msg -> _toastMessage.value = msg }
        )
    }

    fun toggleDailyPassageRetellRecording() {
        if (_dailyRetellRecordingActive.value) {
            stopDailyPassageRetellRecording()
            return
        }
        if (_accentRecordingActive.value || _dialogueRecordingActive.value || _drillRecordingActive.value || _dailyShadowRecordingActive.value) {
            return
        }
        dailyPassageCoordinator.pause()
        player.stop()
        val started = recorder.startRecording(
            scope = viewModelScope,
            maxDurationSeconds = DIALOGUE_MAX_RECORD_SECONDS,
            onMaxDurationReached = { stopDailyPassageRetellRecording() },
            onError = { msg ->
                _dailyRetellRecordingActive.value = false
                _toastMessage.value = msg
            }
        )
        _dailyRetellRecordingActive.value = started
    }

    private fun stopDailyPassageRetellRecording() {
        if (!_dailyRetellRecordingActive.value) return
        _dailyRetellRecordingActive.value = false
        viewModelScope.launch {
            val recorded = recorder.stopRecording()
            if (recorded == null) {
                _toastMessage.value = "复述录音太短，请再试一次。"
                return@launch
            }
            dailyRetellWavBytes = recorded.wavBytes
            _dailyHasRetellRecording.value = true
            _dailyRetellDurationSec.value = recorded.durationSeconds.toFloat()
        }
    }

    fun playDailyPassageRetellRecording() {
        if (playingAudioKey.value == DAILY_PASSAGE_RETELL_AUDIO_KEY) {
            player.stop()
            return
        }
        val wav = dailyRetellWavBytes
        if (wav == null || wav.isEmpty()) {
            _toastMessage.value = "还没有复述录音，先开口复述一遍吧。"
            return
        }
        dailyPassageCoordinator.pause()
        player.playPcmOrWav(
            scope = viewModelScope,
            key = DAILY_PASSAGE_RETELL_AUDIO_KEY,
            audioBytes = wav,
            mimeType = "audio/wav",
            slowMode = false,
            onError = { msg -> _toastMessage.value = msg }
        )
    }

    private fun stopDailyPassageRecordingsIfActive() {
        if (_dailyShadowRecordingActive.value) {
            _dailyShadowRecordingActive.value = false
            recorder.cancelRecording()
        }
        if (_dailyRetellRecordingActive.value) {
            _dailyRetellRecordingActive.value = false
            recorder.cancelRecording()
        }
    }

    fun completeDailyPassageCheckIn() {
        val state = dailyPassageState.value
        val passage = state.passage ?: return
        stopDailyPassageRecordingsIfActive()
        dailyPassageCoordinator.pause()

        val effectivePasses = state.completedPasses.coerceAtLeast(1)
        val speedsUsed = state.speedsUsed.ifEmpty { setOf(state.speed) }
        val hasShadow = _dailyHasShadowRecording.value
        val hasRetell = _dailyHasRetellRecording.value
        val comprehension = state.comprehensionPercent.coerceIn(0, 100)

        dailyPassageStore.recordCheckIn(
            passageId = passage.id,
            passageTitleZh = passage.titleZh,
            listenPasses = effectivePasses,
            speedsUsed = speedsUsed,
            hasShadowRecording = hasShadow,
            hasRetellRecording = hasRetell,
            comprehensionPercent = comprehension
        )

        val speedsLabel = speedsUsed.sortedBy { it.rate }.joinToString("/") { it.label }
        val practiceTags = buildList {
            if (hasShadow) add("已跟读")
            if (hasRetell) add("已复述")
        }.joinToString(" · ").let { if (it.isNotEmpty()) " · $it" else "" }
        val summary = "$DAILY_PASSAGE_SESSION_MARKER ${passage.titleZh}（${passage.wordCount} 词）· 已精听 $effectivePasses 遍（$speedsLabel）· 听懂约 $comprehension%$practiceTags"

        val pending = PendingSessionSave(
            id = UUID.randomUUID().toString(),
            mode = "ACCENT",
            accent = userSettings.value.accentEnum.code,
            title = "每日精听 · ${passage.titleZh}".take(120),
            targetText = passage.fullEnglishText.take(1000),
            transcript = "",
            overallScore = comprehension,
            accuracyScore = comprehension,
            fluencyScore = comprehension,
            intonationScore = comprehension,
            rhythmScore = comprehension,
            summaryFeedback = summary.take(1000),
            weakWords = passage.keyPhrases.map { it.phrase }.take(15)
        )
        persistPractice(pending, audio = dailyRetellWavBytes ?: dailyShadowWavBytes)
        _toastMessage.value = "每日精听打卡完成！已同步至练习记录"
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun dismissCostCapViolation() {
        monthlyCostCapGuard.dismissViolation()
    }

    fun openMonthlyCostCapSettings() {
        monthlyCostCapGuard.dismissViolation()
        openSettings()
        _openCostCapEditorRequest.value += 1
    }

    fun consumeCostCapEditorRequest() {
        _openCostCapEditorRequest.value = 0
    }

    fun openApiKeyBindingSettings() {
        openSettings()
        _openApiKeyBindingRequest.value += 1
    }

    fun consumeApiKeyBindingRequest() {
        _openApiKeyBindingRequest.value = 0
    }

    fun dismissPublicKeyOnboarding() {
        apiKeyStore.dismissPublicKeyOnboarding()
    }

    fun updateMonthlyCostCapUsd(newCapUsd: Double) {
        val saved = monthlyCostCapStore.setCapUsd(newCapUsd)
        monthlyCostCapGuard.dismissViolation()
        if (earTrainingPreloader.state.value.isPausedByCostCap &&
            monthlyCostCapGuard.check() is MonthlyCostCapCheckResult.Allowed
        ) {
            earTrainingPreloader.clearCostCapPause()
        }
        _toastMessage.value = if (exceedsAccountHardCapHint(saved)) {
            "月度上限已调整为 ${formatUsdCap(saved)}（账号侧硬上限为 $10，超出部分会被账号拦截）"
        } else {
            "月度费用上限已调整为 ${formatUsdCap(saved)}"
        }
    }

    fun toggleSlowSpeech() {
        _slowSpeechMode.value = !_slowSpeechMode.value
        // Rebuild the current demo or replay with the new group boundaries.
        val key = player.playingKey.value ?: return
        if (key == USER_ACCENT_AUDIO_KEY) {
            player.stop()
            playUserAccentRecording()
        } else if (key.startsWith("accent_demo_")) {
            val text = currentTargetSentence()
            val settings = userSettings.value
            if (settings.ttsEngineEnum == TtsEngineMode.DEVICE_TTS) {
                player.stop()
                playSpeech(key, text, currentTargetTitle())
                return
            }
            // A Gemini stream can start before its cache write. Never re-bill a live switch.
            viewModelScope.launch {
                val cacheKey = ttsSpeechCacheKey(settings.ttsEngineEnum, settings.accentEnum.code, text)
                val clip = player.ttsCache.get(cacheKey) ?: return@launch
                if (player.playingKey.value != key || currentTargetSentence() != text) return@launch
                player.playPcmOrWav(
                    scope = viewModelScope, key = key, audioBytes = clip.bytes, mimeType = clip.mimeType,
                    slowMode = _slowSpeechMode.value, text = text, chunks = _selectedPhrase.value.effectiveChunks,
                    onError = { _toastMessage.value = it }
                )
            }
        }
    }

    fun selectLevel(level: PhraseLevel) {
        initialPhraseInitialized = true
        _selectedLevel.value = level
        val firstInLevel = currentAllPhrases().firstOrNull { it.level == level }
        if (firstInLevel != null) {
            selectPhrase(firstInLevel)
        }
    }

    // --- T48 Corpus Import (语料导入) ---

    fun importPhrasesFromUri(uri: Uri) {
        phraseImportJob?.cancel()
        _phraseImportDialogState.value = PhraseImportDialogState.Parsing
        val builtInSnapshot = CurriculumCatalog.phrases
        val existingImportedSnapshot = importedPhraseStore.phrases.value
        phraseImportJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val reportedSize = queryContentLength(uri)
                    if (reportedSize != null && reportedSize > PHRASE_IMPORT_MAX_BYTES) {
                        return@withContext PhraseImportParseResult.Error("文件超过 2MB 限制，请拆分后再导入")
                    }
                    val rawJson = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        readUtf8WithinLimit(stream, PHRASE_IMPORT_MAX_BYTES)
                    } ?: return@withContext PhraseImportParseResult.Error("无法读取所选文件，请重试")
                    withContext(Dispatchers.Default) {
                        parsePhraseImportJson(
                            rawJson = rawJson,
                            builtInPhrases = builtInSnapshot,
                            existingImportedPhrases = existingImportedSnapshot
                        )
                    }
                } catch (e: PhraseImportTooLargeException) {
                    PhraseImportParseResult.Error(e.message ?: "文件超过 2MB 限制，请拆分后再导入")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to read import JSON uri", e)
                    PhraseImportParseResult.Error("读取文件失败：${e.localizedMessage ?: "请确认为 UTF-8 JSON 文件"}")
                }
            }
            applyPhraseImportParseResult(result)
        }
    }

    fun importPhrasesFromJsonText(rawJson: String) {
        phraseImportJob?.cancel()
        _phraseImportDialogState.value = PhraseImportDialogState.Parsing
        val builtInSnapshot = CurriculumCatalog.phrases
        val existingImportedSnapshot = importedPhraseStore.phrases.value
        phraseImportJob = viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                parsePhraseImportJson(
                    rawJson = rawJson,
                    builtInPhrases = builtInSnapshot,
                    existingImportedPhrases = existingImportedSnapshot
                )
            }
            applyPhraseImportParseResult(result)
        }
    }

    private fun applyPhraseImportParseResult(result: PhraseImportParseResult) {
        _phraseImportDialogState.value = when (result) {
            is PhraseImportParseResult.Success -> PhraseImportDialogState.Preview(result)
            is PhraseImportParseResult.Error -> PhraseImportDialogState.Error(result.messageZh)
        }
    }

    fun confirmPhraseImport() {
        val current = _phraseImportDialogState.value as? PhraseImportDialogState.Preview ?: return
        val toAdd = current.result.candidates.map { it.phrase }
        val skippedCount = current.result.skipped.size
        _phraseImportDialogState.value = PhraseImportDialogState.Hidden
        if (toAdd.isEmpty()) return

        val addedCount = importedPhraseStore.addPhrases(toAdd)
        if (addedCount > 0) {
            earTrainingCoordinator.onPhraseCatalogChanged()
            val targetLevel = toAdd.first().level
            _selectedLevel.value = targetLevel
            _toastMessage.value = if (skippedCount > 0) {
                "已导入 $addedCount 条语料（跳过 $skippedCount 条）"
            } else {
                "已导入 $addedCount 条语料"
            }
        } else {
            _toastMessage.value = "未新增语料（均已存在）"
        }
    }

    fun dismissPhraseImportDialog() {
        phraseImportJob?.cancel()
        phraseImportJob = null
        _phraseImportDialogState.value = PhraseImportDialogState.Hidden
    }

    fun deleteImportedPhrase(phraseId: String) {
        if (!importedPhraseStore.removePhrase(phraseId)) return
        ensureSelectedPhraseStillValid()
        earTrainingCoordinator.onPhraseCatalogChanged()
        _toastMessage.value = "已删除该条导入语料"
    }

    fun clearAllImportedPhrases() {
        val cleared = importedPhraseStore.clearAll()
        if (cleared <= 0) return
        ensureSelectedPhraseStillValid()
        earTrainingCoordinator.onPhraseCatalogChanged()
        _toastMessage.value = "已清空全部 $cleared 条导入语料"
    }

    private fun ensureSelectedPhraseStillValid() {
        val available = mergePhrases(CurriculumCatalog.phrases, importedPhraseStore.phrases.value)
        if (available.isEmpty()) return
        if (available.none { it.id == _selectedPhrase.value.id }) {
            val fallback = available.firstOrNull { it.level == _selectedLevel.value } ?: available.first()
            _selectedPhrase.value = fallback
            _dailyTargetRevealed.value = false
        }
    }

    private fun queryContentLength(uri: Uri): Long? {
        return runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && cursor.moveToFirst() && !cursor.isNull(sizeIndex)) {
                    cursor.getLong(sizeIndex)
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    fun selectPhrase(phrase: PracticePhrase) {
        cancelAccentRecordingAndScoring()
        if (_fluencyDrillSession.value != null) {
            exitFluencyDrill()
        } else if (_accuracyDrillSession.value != null) {
            exitAccuracyDrill()
        } else {
            stopDrillPlaybackAndClearTemp()
        }
        initialPhraseInitialized = true
        _selectedLevel.value = phrase.level
        _selectedPhrase.value = phrase
        _customSentence.value = ""
        _dailyTargetRevealed.value = false
        dismissWordLookup()
        clearLatestAccentPlayback()
        _latestReport.value = null
        _accentError.value = null
        if (_studioPracticeMode.value == StudioPracticeMode.TYPING) {
            resetTypingExercise()
        }
    }

    fun startReviewPractice(item: TodayReviewItem) {
        selectTab(MainTab.ACCENT)
        if (_studioPracticeMode.value != StudioPracticeMode.ACCENT) {
            switchStudioPracticeMode(StudioPracticeMode.ACCENT)
        }
        val phrase = item.phrase
        if (phrase != null) {
            selectPhrase(phrase)
        } else {
            applyCustomSentence(item.targetText)
        }
    }

    fun revealDailyTarget() {
        if (_selectedPhrase.value.level != PhraseLevel.DAILY || _customSentence.value.isNotBlank()) {
            return
        }
        initialPhraseInitialized = true
        if (_drillRecordingActive.value) {
            cancelDrillRecording()
        }
        _drillError.value = null
        _dailyTargetRevealed.value = true
    }

    fun applyCustomSentence(sentence: String) {
        val cleaned = sentence.trim().take(320)
        if (cleaned.isNotEmpty()) {
            cancelAccentRecordingAndScoring()
            if (_fluencyDrillSession.value != null) {
                exitFluencyDrill()
            } else if (_accuracyDrillSession.value != null) {
                exitAccuracyDrill()
            } else {
                stopDrillPlaybackAndClearTemp()
            }
            initialPhraseInitialized = true
            _customSentence.value = cleaned
            _dailyTargetRevealed.value = false
            dismissWordLookup()
            clearLatestAccentPlayback()
            _latestReport.value = null
            _accentError.value = null
            if (_studioPracticeMode.value == StudioPracticeMode.TYPING) {
                resetTypingExercise()
            }
        }
    }

    fun clearCustomSentence() {
        cancelAccentRecordingAndScoring()
        if (_fluencyDrillSession.value != null) {
            exitFluencyDrill()
        } else if (_accuracyDrillSession.value != null) {
            exitAccuracyDrill()
        } else {
            stopDrillPlaybackAndClearTemp()
        }
        _customSentence.value = ""
        _dailyTargetRevealed.value = false
        dismissWordLookup()
        clearLatestAccentPlayback()
        _latestReport.value = null
        _accentError.value = null
        if (_studioPracticeMode.value == StudioPracticeMode.TYPING) {
            resetTypingExercise()
        }
    }

    // --- Typing Mode (Silent Practice) ---

    fun switchStudioPracticeMode(mode: StudioPracticeMode) {
        if (_studioPracticeMode.value == mode) return
        initialPhraseInitialized = true
        if (mode == StudioPracticeMode.TYPING) {
            dismissWordLookup()
            player.stop()
            if (_accentRecordingActive.value) {
                cancelRecording()
            }
            if (_fluencyDrillSession.value != null) {
                exitFluencyDrill()
            } else if (_accuracyDrillSession.value != null) {
                exitAccuracyDrill()
            } else {
                stopDrillPlaybackAndClearTemp()
            }
            _studioPracticeMode.value = StudioPracticeMode.TYPING
            resetTypingExercise()
        } else {
            _studioPracticeMode.value = StudioPracticeMode.ACCENT
            _typingState.value = null
        }
    }

    fun resetTypingExercise() {
        val isCustom = _customSentence.value.isNotBlank()
        val phrase = _selectedPhrase.value
        val targetText = currentTargetSentence()
        val chineseMeaning = if (isCustom) "" else phrase.chineseMeaning
        val chunks = if (isCustom) emptyList() else phrase.effectiveChunks
        val corpusSentences = currentAllPhrases().map { it.englishText }
        val sessions = (allSessionsState.value as? SyncState.Ready)?.data.orEmpty()
        val activeWeakWords = computeWordMastery(sessions).activeWeakWords.map { it.word }

        val exercise = generateTypingExercise(
            englishText = targetText,
            chineseMeaning = chineseMeaning,
            chunks = chunks,
            corpusSentences = corpusSentences,
            activeWeakWords = activeWeakWords
        )
        _typingState.value = TypingPracticeUiState(exercise = exercise)
    }

    fun toggleTypingTile(tileId: Int) {
        val current = _typingState.value ?: return
        if (current.step != TypingStep.ASSEMBLY) return
        val existing = current.selectedTileIds
        val updated = if (tileId in existing) {
            existing - tileId
        } else if (existing.size < current.exercise.expectedWords.size) {
            existing + tileId
        } else {
            existing
        }
        if (updated == existing) return
        _typingState.value = current.copy(
            selectedTileIds = updated,
            assemblyGrade = null
        )
    }

    fun clearTypingAssemblySelection() {
        val current = _typingState.value ?: return
        if (current.step != TypingStep.ASSEMBLY) return
        _typingState.value = current.copy(
            selectedTileIds = emptyList(),
            assemblyGrade = null
        )
    }

    fun checkTypingAssembly() {
        val current = _typingState.value ?: return
        if (!current.canCheckAssembly) return
        val selectedWords = current.selectedTiles.map { it.text }
        val grade = gradeWordAssembly(
            expectedWords = current.exercise.expectedWords,
            selectedWords = selectedWords
        )
        _typingState.value = current.copy(assemblyGrade = grade)
    }

    fun proceedToTypingFillBlank() {
        val current = _typingState.value ?: return
        if (current.step != TypingStep.ASSEMBLY) return
        val assemblyGrade = current.assemblyGrade ?: return
        if (current.exercise.blankSelection == null) {
            val result = computeTypingSessionResult(
                targetText = current.exercise.targetText,
                assembledWords = current.selectedTiles.map { it.text },
                assemblyGrade = assemblyGrade,
                fillBlankGrade = null
            )
            _typingState.value = current.copy(
                step = TypingStep.COMPLETED,
                sessionResult = result,
                sessionSaved = true
            )
            persistTypingSession(result)
            return
        }
        _typingState.value = current.copy(step = TypingStep.FILL_BLANK)
    }

    fun selectTypingBlankOption(option: String) {
        val current = _typingState.value ?: return
        if (current.step != TypingStep.FILL_BLANK || current.fillBlankGrade != null) return
        val blank = current.exercise.blankSelection ?: return
        val assemblyGrade = current.assemblyGrade ?: return
        val blankGrade = gradeFillBlank(
            correctWord = blank.word,
            selectedOption = option
        )
        val result = computeTypingSessionResult(
            targetText = current.exercise.targetText,
            assembledWords = current.selectedTiles.map { it.text },
            assemblyGrade = assemblyGrade,
            fillBlankGrade = blankGrade
        )
        _typingState.value = current.copy(
            step = TypingStep.COMPLETED,
            fillBlankGrade = blankGrade,
            sessionResult = result,
            sessionSaved = true
        )
        persistTypingSession(result)
    }

    private fun currentTypingTitle(): String =
        if (_customSentence.value.isNotBlank()) "自定义句打字" else _selectedPhrase.value.titleZh

    private fun persistTypingSession(result: im.kaiye.vocalab.ui.components.TypingSessionResult) {
        val settings = userSettings.value
        val title = currentTypingTitle()
        persistPractice(
            PendingSessionSave(
                mode = TYPING_MODE,
                accent = settings.accentEnum.code,
                title = title,
                targetText = result.targetText,
                transcript = result.transcript,
                overallScore = result.overallScore,
                accuracyScore = 0,
                fluencyScore = 0,
                intonationScore = 0,
                rhythmScore = 0,
                summaryFeedback = result.summaryFeedback,
                weakWords = result.weakWords
            )
        )
    }

    // --- Accent Studio Contextual Word Lookup ---

    private fun currentWordLookupPhraseId(sentenceText: String): String {
        return if (_customSentence.value.isNotBlank()) {
            "custom_${sentenceText.trim().hashCode()}"
        } else {
            _selectedPhrase.value.id
        }
    }

    fun lookupWord(word: String, sentenceText: String) {
        val cleanedWord = word.trim()
        if (cleanedWord.isEmpty()) return

        val phraseId = currentWordLookupPhraseId(sentenceText)
        val cacheKey = "${phraseId}_${cleanedWord.lowercase(Locale.ROOT)}"

        wordLookupJob?.cancel()
        wordLookupJob = null

        val cached = wordLookupCache[cacheKey]
        if (cached != null) {
            _wordLookupState.value = WordLookupState.Success(cached.copy(word = cleanedWord))
            return
        }

        _wordLookupState.value = WordLookupState.Loading(cleanedWord)
        wordLookupJob = viewModelScope.launch {
            try {
                val outcome = aiService.wordLookup(
                    word = cleanedWord,
                    sentenceText = sentenceText,
                    settings = userSettings.value
                )
                recordUsageAsync(outcome.usage)
                val result = outcome.result
                if (wordLookupCache.size >= 200) {
                    val oldestKey = wordLookupCache.keys.firstOrNull()
                    if (oldestKey != null) wordLookupCache.remove(oldestKey)
                }
                wordLookupCache[cacheKey] = result
                _wordLookupState.value = WordLookupState.Success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: MonthlyCostCapExceededException) {
                _wordLookupState.value = WordLookupState.Error(
                    word = cleanedWord,
                    message = e.message ?: "已达月度费用上限，AI 生成已暂停"
                )
            } catch (e: Exception) {
                Log.w(TAG, "Word lookup failed for '$cleanedWord'", e)
                handleAiFailureSideEffects(e)
                _wordLookupState.value = WordLookupState.Error(
                    word = cleanedWord,
                    message = if (e is ApiKeyRequiredException || e.message == "未配置文本模型 API Key") {
                        "尚未配置查词服务，请在设置中绑定文本模型 API Key。"
                    } else {
                        "释义获取失败"
                    }
                )
            }
        }
    }

    fun dismissWordLookup() {
        wordLookupJob?.cancel()
        wordLookupJob = null
        if (_wordLookupState.value !is WordLookupState.Idle) {
            _wordLookupState.value = WordLookupState.Idle
        }
    }

    private fun clearLatestAccentPlayback() {
        if (player.playingKey.value == USER_ACCENT_AUDIO_KEY) {
            player.stop()
        }
        latestAccentWavBytes = null
        pendingAccentAttempt = null
        _hasLatestAccentRecording.value = false
        _latestAccentDurationSec.value = 0f
        _accentScoreFailed.value = false
    }

    fun playUserAccentRecording() {
        if (player.playingKey.value == USER_ACCENT_AUDIO_KEY) {
            player.stop()
            return
        }
        val wav = latestAccentWavBytes
        if (wav == null || wav.isEmpty()) {
            _toastMessage.value = "暂无可回放的录音，请先跟读录制一句。"
            return
        }
        player.playPcmOrWav(
            scope = viewModelScope,
            key = USER_ACCENT_AUDIO_KEY,
            audioBytes = wav,
            mimeType = "audio/wav",
            slowMode = _slowSpeechMode.value,
            text = currentTargetSentence(),
            chunks = _selectedPhrase.value.effectiveChunks,
            normalizeLoudness = true,
            onError = { msg -> _toastMessage.value = msg }
        )
    }

    fun playUserDialogueRecording(turnId: String, review: Boolean = false) {
        if (_dialogueRecordingActive.value) return
        val key = if (review) "review_turn_$turnId" else "user_turn_$turnId"
        if (player.playingKey.value == key) {
            player.stop()
            return
        }
        val wav = if (review) reviewAudio[turnId] else dialogueUserAudioMap[turnId]
        if (wav == null || wav.isEmpty()) {
            _toastMessage.value = "该条录音缓存已释放。"
            return
        }
        player.playPcmOrWav(
            scope = viewModelScope,
            key = key,
            audioBytes = wav,
            mimeType = "audio/wav",
            slowMode = false,
            normalizeLoudness = true,
            onError = { msg -> _toastMessage.value = msg }
        )
    }

    fun hasSessionAudio(sessionId: String): Boolean {
        if (sessionId.isBlank()) return false
        return sessionAudioStore.exists(sessionId)
    }

    fun playSessionAudio(sessionId: String) {
        val key = sessionAudioPlaybackKey(sessionId)
        if (player.playingKey.value == key) {
            player.stop()
            return
        }
        if (sessionId.isBlank()) return
        player.prepare(viewModelScope, key, { _toastMessage.value = it }) prepare@{ current ->
            val wavBytes = withContext(Dispatchers.IO) {
                runCatching {
                    val file = sessionAudioStore.file(sessionId)
                    if (file.isFile && file.length() > 0L) file.readBytes() else null
                }.onFailure { err ->
                    Log.w(TAG, "Failed to read local session audio for $sessionId", err)
                }.getOrNull()
            }
            if (!current()) return@prepare
            if (wavBytes == null || wavBytes.isEmpty()) {
                _toastMessage.value = "未找到该条记录的本地录音文件。"
                return@prepare
            }
            player.playPcmOrWav(
                scope = viewModelScope,
                key = key,
                audioBytes = wavBytes,
                mimeType = "audio/wav",
                slowMode = false,
                normalizeLoudness = true,
                onError = { msg -> _toastMessage.value = msg }
            )
        }
    }

    fun stopSessionAudioPlayback(sessionId: String) {
        if (player.playingKey.value == sessionAudioPlaybackKey(sessionId)) {
            player.stop()
        }
    }

    fun currentTargetSentence(): String =
        _customSentence.value.ifBlank { _selectedPhrase.value.englishText }

    fun currentTargetTitle(): String =
        if (_customSentence.value.isNotBlank()) "自定义句跟读" else _selectedPhrase.value.titleZh

    // --- Accent Studio Recording & Scoring ---

    fun toggleAccentRecording() {
        val inAccuracyRetest = _accuracyDrillSession.value?.stage == AccuracyDrillStage.RETEST
        if (!inAccuracyRetest) {
            if (_studioPracticeMode.value == StudioPracticeMode.TYPING) return
            if (_customSentence.value.isBlank() &&
                _selectedPhrase.value.level == PhraseLevel.DAILY &&
                !_dailyTargetRevealed.value
            ) {
                return
            }
        }
        if (_accentAnalyzing.value || _dialogueRecordingActive.value || _drillRecordingActive.value) return
        initialPhraseInitialized = true
        if (_accentRecordingActive.value) {
            stopAndScoreAccent()
        } else {
            dismissWordLookup()
            player.stop()
            _accentError.value = null
            _accentScoreFailed.value = false
            val target = resolveAccentRecordingTarget()
            val started = recorder.startRecording(
                scope = viewModelScope,
                maxDurationSeconds = ACCENT_MAX_RECORD_SECONDS,
                onMaxDurationReached = { stopAndScoreAccent() },
                onError = { msg ->
                    _accentRecordingActive.value = false
                    accentRecordingTarget = null
                    _accentError.value = msg
                }
            )
            accentRecordingTarget = if (started) target else null
            _accentRecordingActive.value = started
        }
    }

    private fun resolveAccentRecordingTarget(): AccentRecordingTarget {
        val accuracyRetestItem = _accuracyDrillSession.value
            ?.takeIf { it.stage == AccuracyDrillStage.RETEST }
            ?.retestItem
        return AccentRecordingTarget(
            targetText = accuracyRetestItem?.sentenceText ?: currentTargetSentence(),
            title = accuracyRetestItem?.sentenceTitle ?: currentTargetTitle()
        )
    }

    /**
     * Stops any shadowing recording and in-flight scoring before the target sentence or tab
     * changes, so a score can never be attributed to a different sentence or billed in the
     * background after the user left.
     */
    private fun cancelAccentRecordingAndScoring() {
        if (_accentRecordingActive.value) {
            cancelRecording()
        }
        accentRecordingTarget = null
        if (accentScoringJob?.isActive == true || _accentAnalyzing.value) {
            cancelAccentScoringJob()
        }
    }

    private fun cancelAccentScoringJob() {
        accentScoringToken += 1L
        accentScoringJob?.cancel()
        accentScoringJob = null
        pendingAccentAttempt = null
        _accentAnalyzing.value = false
        _accentScoreFailed.value = false
        _accentError.value = null
    }

    fun cancelRecording() {
        if (!_accentRecordingActive.value) return
        _accentRecordingActive.value = false
        accentRecordingTarget = null
        recorder.cancelRecording()
        pendingAccentAttempt = null
        _accentScoreFailed.value = false
        _accentError.value = null
        if (_latestReport.value == null) {
            clearLatestAccentPlayback()
        }
    }

    private fun stopAndScoreAccent() {
        if (!_accentRecordingActive.value) return
        _accentRecordingActive.value = false
        val target = accentRecordingTarget ?: resolveAccentRecordingTarget()
        accentRecordingTarget = null
        accentScoringJob = viewModelScope.launch {
            val recorded = recorder.stopRecording()
            if (recorded == null) {
                _accentError.value = "录音时间太短，请清晰朗读完整句子后再结束录音。"
                return@launch
            }
            latestAccentWavBytes = recorded.wavBytes
            _hasLatestAccentRecording.value = true
            _latestAccentDurationSec.value = recorded.durationSeconds.toFloat()
            pendingAccentAttempt = PendingAccentAttempt(
                wavBytes = recorded.wavBytes,
                durationSeconds = recorded.durationSeconds,
                targetText = target.targetText,
                title = target.title
            )
            scoreLatestAccentRecording()
        }
    }

    fun retryAccentScoring() {
        if (_accentAnalyzing.value || _accentRecordingActive.value || _drillRecordingActive.value) return
        if (!_accentScoreFailed.value || pendingAccentAttempt == null) return
        accentScoringJob = viewModelScope.launch {
            scoreLatestAccentRecording()
        }
    }

    private suspend fun scoreLatestAccentRecording() {
        val attempt = pendingAccentAttempt ?: return
        val scoringToken = ++accentScoringToken
        _accentAnalyzing.value = true
        _accentError.value = null
        val settings = userSettings.value
        val useCfTranscribe = apiKeyStore.state.value.routeMode == AiRouteMode.CF_TRANSCRIBE
        try {
            val report = if (useCfTranscribe) {
                scoreWithCfTranscribe(attempt)
            } else {
                aiService.scorePronunciation(
                    audioWavBytes = attempt.wavBytes,
                    audioSeconds = attempt.durationSeconds,
                    targetText = attempt.targetText,
                    phraseTitle = attempt.title,
                    accent = settings.accentEnum,
                    settings = settings
                )
            }
            if (!report.isCfTranscribeMode) {
                recordUsageAsync(report.usage)
            }
            // Cancelled because the sentence or tab changed: the spend is billed, but the
            // report belongs to a target the user already left, so it is neither shown nor saved.
            if (accentScoringToken != scoringToken) return
            val activeAccuracyDrill = _accuracyDrillSession.value
            val isAccuracyRetest = activeAccuracyDrill != null &&
                activeAccuracyDrill.stage == AccuracyDrillStage.RETEST
            if (!isAccuracyRetest || attempt.targetText == currentTargetSentence()) {
                _latestReport.value = report
            }
            _accentScoreFailed.value = false
            pendingAccentAttempt = null
            val activeDrill = _fluencyDrillSession.value
            if (activeDrill != null && activeDrill.stage == FluencyDrillStage.RETEST) {
                val isFirstRetest = activeDrill.retestReport == null
                _fluencyDrillSession.value = activeDrill.copy(retestReport = report)
                if (isFirstRetest) {
                    fluencyDrillStore.incrementDrillCount()
                }
            }
            if (isAccuracyRetest && activeAccuracyDrill != null) {
                val isFirstRetest = activeAccuracyDrill.retestReport == null
                _accuracyDrillSession.value = activeAccuracyDrill.copy(retestReport = report)
                if (isFirstRetest) {
                    accuracyDrillStore.incrementDrillCount()
                }
            }
            // The report is shown right away; the cloud write must never hold the analyzing state.
            if (accentScoringToken == scoringToken) {
                _accentAnalyzing.value = false
            }
            val weakWords = report.wordFeedbacks
                .filter { it.rating != WordRating.GOOD }
                .map { it.word }
                .take(15)
            persistAccentSessionAsync(
                accentCode = settings.accentEnum.code,
                attempt = attempt,
                report = report,
                weakWords = weakWords
            )
        } catch (e: CfRelayTranscribeException) {
            Log.e(TAG, "CF transcribe scoring failed", e)
            _accentScoreFailed.value = true
            _accentError.value = e.message
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Pronunciation scoring timed out", e)
            _accentScoreFailed.value = true
            _accentError.value = "口音分析超时，请检查网络后重试。"
        } catch (e: CancellationException) {
            throw e
        } catch (e: MonthlyCostCapExceededException) {
            _accentScoreFailed.value = true
            _accentError.value = e.message
        } catch (e: Exception) {
            Log.e(TAG, "Pronunciation scoring failed", e)
            handleAiFailureSideEffects(e)
            _accentScoreFailed.value = true
            _accentError.value = e.localizedMessage ?: "口音评分失败，请稍后重试。"
        } finally {
            if (accentScoringToken == scoringToken) {
                _accentAnalyzing.value = false
            }
        }
    }

    private fun persistAccentSessionAsync(
        accentCode: String,
        attempt: PendingAccentAttempt,
        report: PronunciationReport,
        weakWords: List<String>
    ) {
        persistPractice(
            PendingSessionSave(
                mode = "ACCENT",
                accent = accentCode,
                title = attempt.title,
                targetText = attempt.targetText,
                transcript = report.transcript,
                overallScore = report.overallScore,
                accuracyScore = report.accuracyScore,
                fluencyScore = report.fluencyScore,
                intonationScore = report.intonationScore,
                rhythmScore = report.rhythmScore,
                summaryFeedback = report.summaryFeedback,
                weakWords = weakWords
            ), attempt.wavBytes
        )
    }

    /** Bills tokens of an unusable-but-paid response and surfaces the "bind a key" guide. */
    private fun handleAiFailureSideEffects(error: Throwable) {
        if (error is BilledAiResponseException) {
            recordUsageAsync(error.usage)
        }
        if (error is ApiKeyRequiredException) {
            _apiKeyRequiredNotice.value = error.message ?: API_KEY_REQUIRED_MESSAGE
        }
    }

    fun dismissApiKeyRequiredNotice() {
        _apiKeyRequiredNotice.value = null
    }

    fun openApiKeyBindingFromNotice() {
        _apiKeyRequiredNotice.value = null
        openApiKeyBindingSettings()
    }

    private suspend fun scoreWithCfTranscribe(attempt: PendingAccentAttempt): PronunciationReport {
        val result = cfRelayTranscribeClient.transcribe(
            audioBytes = attempt.wavBytes,
            contentType = DEFAULT_CF_AUDIO_CONTENT_TYPE
        )
        val diff = computeIntelligibilityDiff(
            targetText = attempt.targetText,
            transcript = result.text
        ) ?: throw CfRelayTranscribeException("无法计算可懂度，请确认目标句或重新朗读")
        val understoodLabel = if (diff.isUnderstood) "被听懂" else "未听懂"
        val summaryFeedback = "$CF_TRANSCRIBE_SESSION_MARKER 可懂度 ${diff.percent}%（${diff.intelligibility.matchedWords}/${diff.intelligibility.totalWords} 词被识别 · $understoodLabel）"
        val wordFeedbacks = diff.wordDiffs.map { token ->
            WordFeedback(
                word = token.word,
                expectedIpa = "",
                rating = if (token.matched) WordRating.GOOD else WordRating.NEEDS_WORK,
                tip = if (token.matched) "已准确识别" else "转写未匹配到该词，建议放慢语速重读"
            )
        }
        return PronunciationReport(
            targetText = attempt.targetText,
            transcript = result.text,
            overallScore = diff.percent,
            accuracyScore = 0,
            fluencyScore = 0,
            intonationScore = 0,
            rhythmScore = 0,
            summaryFeedback = summaryFeedback,
            wordFeedbacks = wordFeedbacks,
            usage = TokenUsageResult(
                operation = UsageOperation.ACCENT_SCORING,
                modelName = result.model,
                promptTokens = 0L,
                candidatesTokens = 0L,
                thoughtsTokens = 0L,
                totalTokens = 0L,
                audioSeconds = attempt.durationSeconds,
                costUsd = 0.0,
                label = "CF 识别 · ${attempt.title}"
            ),
            scoringMode = ScoringMode.CF_TRANSCRIBE
        )
    }

    private suspend fun saveAccentSessionAudioQuietly(sessionId: String, wavBytes: ByteArray) {
        if (sessionId.isBlank() || wavBytes.isEmpty()) return
        try {
            withContext(Dispatchers.IO) {
                sessionAudioStore.save(sessionId, wavBytes)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist local accent audio for session $sessionId", e)
        }
    }

    // --- Fluency Drill Session & Unscored Recording Channel ---

    fun startFluencyDrill(phrase: PracticePhrase, entryFluencyScore: Int) {
        dismissWordLookup()
        player.stop()
        cancelDrillRecording()
        clearDrillTempRecording()
        _drillError.value = null
        _accentError.value = null

        val inMemoryBytes = latestAccentWavBytes?.takeIf { it.isNotEmpty() }
        val fallbackSessionId = if (inMemoryBytes == null) {
            val sessions = (allSessionsState.value as? SyncState.Ready)?.data.orEmpty()
            sessions
                .firstOrNull {
                    it.mode == "ACCENT" &&
                        it.targetText == phrase.englishText &&
                        sessionAudioStore.exists(it.id)
                }
                ?.id
        } else {
            null
        }
        fluencyEntryWavBytes = inMemoryBytes?.copyOf()
        fluencyEntrySessionId = fallbackSessionId
        val hasEntryAudio = fluencyEntryWavBytes != null || fallbackSessionId != null

        _fluencyDrillSession.value = FluencyDrillSession(
            phrase = phrase,
            entryFluencyScore = entryFluencyScore.coerceIn(0, 100),
            hasEntryRecording = hasEntryAudio
        )
    }

    fun exitFluencyDrill() {
        val active = _fluencyDrillSession.value
        player.stop()
        cancelDrillRecording()
        if (active != null && active.stage == FluencyDrillStage.RETEST) {
            if (_accentRecordingActive.value) {
                cancelRecording()
            }
            if (_accentAnalyzing.value) {
                cancelAccentScoringJob()
            }
        }
        clearDrillTempRecording()
        fluencyEntryWavBytes = null
        fluencyEntrySessionId = null
        _drillError.value = null
        _fluencyDrillSession.value = null
    }

    fun advanceFluencyToDrill() {
        val session = _fluencyDrillSession.value ?: return
        stopDrillPlaybackAndClearTemp()
        _fluencyDrillSession.value = session.copy(
            stage = FluencyDrillStage.DRILL,
            drillSubStep = FluencyDrillSubStep.CHUNK_SHADOWING,
            chunkIndex = 0,
            isChunkFullSentencePass = false
        )
    }

    fun advanceFluencyChunk() {
        val session = _fluencyDrillSession.value ?: return
        if (session.stage != FluencyDrillStage.DRILL || session.drillSubStep != FluencyDrillSubStep.CHUNK_SHADOWING) return
        stopDrillPlaybackAndClearTemp()
        _fluencyDrillSession.value = if (!session.isChunkFullSentencePass) {
            if (session.chunkIndex < session.chunks.lastIndex) {
                session.copy(chunkIndex = session.chunkIndex + 1)
            } else {
                session.copy(isChunkFullSentencePass = true)
            }
        } else {
            session.copy(
                drillSubStep = FluencyDrillSubStep.SPEED_LADDER,
                speedLadderStep = SpeedLadderStep.SLOW
            )
        }
    }

    fun skipFluencyChunkDrill() {
        val session = _fluencyDrillSession.value ?: return
        stopDrillPlaybackAndClearTemp()
        _fluencyDrillSession.value = session.copy(
            stage = FluencyDrillStage.DRILL,
            drillSubStep = FluencyDrillSubStep.SPEED_LADDER,
            speedLadderStep = SpeedLadderStep.SLOW
        )
    }

    fun advanceFluencySpeedLadder() {
        val session = _fluencyDrillSession.value ?: return
        if (session.stage != FluencyDrillStage.DRILL || session.drillSubStep != FluencyDrillSubStep.SPEED_LADDER) return
        stopDrillPlaybackAndClearTemp()
        if (session.speedLadderStep == SpeedLadderStep.SLOW) {
            _fluencyDrillSession.value = session.copy(speedLadderStep = SpeedLadderStep.NORMAL)
        } else {
            _accentError.value = null
            _accentScoreFailed.value = false
            _fluencyDrillSession.value = session.copy(stage = FluencyDrillStage.RETEST)
        }
    }

    fun skipFluencySpeedLadder() {
        val session = _fluencyDrillSession.value ?: return
        stopDrillPlaybackAndClearTemp()
        _accentError.value = null
        _accentScoreFailed.value = false
        _fluencyDrillSession.value = session.copy(stage = FluencyDrillStage.RETEST)
    }

    fun playFluencyEntryRecording() {
        if (player.playingKey.value == FLUENCY_ENTRY_AUDIO_KEY) {
            player.stop()
            return
        }
        val inMemory = fluencyEntryWavBytes
        if (inMemory != null && inMemory.isNotEmpty()) {
            player.playPcmOrWav(
                scope = viewModelScope,
                key = FLUENCY_ENTRY_AUDIO_KEY,
                audioBytes = inMemory,
                mimeType = "audio/wav",
                slowMode = false,
                normalizeLoudness = true,
                onError = { msg -> _toastMessage.value = msg }
            )
            return
        }
        val sessionId = fluencyEntrySessionId
        if (sessionId.isNullOrBlank()) {
            _toastMessage.value = "暂无进入前的本地录音可回放。"
            return
        }
        player.prepare(viewModelScope, FLUENCY_ENTRY_AUDIO_KEY, { _toastMessage.value = it }) prepare@{ current ->
            val wavBytes = withContext(Dispatchers.IO) {
                runCatching {
                    val file = sessionAudioStore.file(sessionId)
                    if (file.isFile && file.length() > 0L) file.readBytes() else null
                }.onFailure { err ->
                    Log.w(TAG, "Failed to read fluency entry audio for $sessionId", err)
                }.getOrNull()
            }
            if (!current()) return@prepare
            if (wavBytes == null || wavBytes.isEmpty()) {
                _toastMessage.value = "未找到进入前的本地录音文件。"
                return@prepare
            }
            if (_fluencyDrillSession.value == null) return@prepare
            fluencyEntryWavBytes = wavBytes
            player.playPcmOrWav(
                scope = viewModelScope,
                key = FLUENCY_ENTRY_AUDIO_KEY,
                audioBytes = wavBytes,
                mimeType = "audio/wav",
                slowMode = false,
                normalizeLoudness = true,
                onError = { msg -> _toastMessage.value = msg }
            )
        }
    }

    fun toggleDrillRecording() {
        if (_accentRecordingActive.value || _accentAnalyzing.value || _dialogueRecordingActive.value || _dialogueProcessing.value || _drillWordScoring.value) {
            return
        }
        if (_drillRecordingActive.value) {
            stopDrillRecording()
        } else {
            startDrillRecording()
        }
    }

    fun startDrillRecording() {
        if (_drillRecordingActive.value || _drillWordScoring.value || _accentRecordingActive.value || _accentAnalyzing.value || _dialogueRecordingActive.value) {
            return
        }
        initialPhraseInitialized = true
        player.stop()
        clearDrillWordScoring()
        _drillError.value = null
        val started = recorder.startRecording(
            scope = viewModelScope,
            onMaxDurationReached = { stopDrillRecording() },
            onError = { msg ->
                _drillRecordingActive.value = false
                _drillError.value = msg
            }
        )
        _drillRecordingActive.value = started
    }

    fun stopDrillRecording() {
        if (!_drillRecordingActive.value) return
        _drillRecordingActive.value = false
        val startedInFluencyDrill = _fluencyDrillSession.value != null
        val startedAccuracySession = _accuracyDrillSession.value
        val startedInAccuracyDrill = startedAccuracySession != null
        val startedInVocabularyStudy = _vocabularyStudySession.value != null
        val startedPhraseId = _selectedPhrase.value.id
        drillStopJob?.cancel()
        drillStopJob = viewModelScope.launch {
            val recorded = recorder.stopRecording()
            val stillValid = when {
                startedInFluencyDrill -> _fluencyDrillSession.value != null
                startedInAccuracyDrill -> _accuracyDrillSession.value != null
                startedInVocabularyStudy -> _vocabularyStudySession.value != null
                else -> _fluencyDrillSession.value == null &&
                    _accuracyDrillSession.value == null &&
                    _vocabularyStudySession.value == null &&
                    _customSentence.value.isBlank() &&
                    _studioPracticeMode.value == StudioPracticeMode.ACCENT &&
                    _selectedPhrase.value.id == startedPhraseId
            }
            if (!stillValid) return@launch
            if (recorded == null) {
                _drillError.value = "录音时间太短，请清晰朗读后再结束录音。"
                return@launch
            }
            drillTempWavBytes = recorded.wavBytes
            _hasDrillTempRecording.value = true
            _drillTempDurationSec.value = recorded.durationSeconds.toFloat()

            // In Accuracy Drill word-level steps, immediately score the single word
            val currentAccuracy = _accuracyDrillSession.value
            if (currentAccuracy != null &&
                currentAccuracy.stage == AccuracyDrillStage.DRILL &&
                startedAccuracySession != null &&
                currentAccuracy.currentItemIndex == startedAccuracySession.currentItemIndex &&
                currentAccuracy.drillSubStep == startedAccuracySession.drillSubStep
            ) {
                val item = currentAccuracy.currentItem
                val target = item?.let { resolveAccuracyDrillSingleWordTarget(it, currentAccuracy.drillSubStep) }
                if (target != null) {
                    pendingDrillWordAttempt = PendingDrillWordAttempt(
                        wavBytes = recorded.wavBytes,
                        durationSeconds = recorded.durationSeconds,
                        targetWord = target.word,
                        expectedIpa = target.expectedIpa
                    )
                    scorePendingDrillWord()
                }
            }
        }
    }

    fun retryDrillWordScoring() {
        if (_drillWordScoring.value || _drillRecordingActive.value) return
        if (!_drillWordScoreFailed.value || pendingDrillWordAttempt == null) return
        drillWordScoringJob?.cancel()
        drillWordScoringJob = viewModelScope.launch {
            scorePendingDrillWord()
        }
    }

    private suspend fun scorePendingDrillWord() {
        val attempt = pendingDrillWordAttempt ?: return
        val token = ++drillWordScoringToken
        _drillWordScoring.value = true
        _drillWordScoreFailed.value = false
        _drillError.value = null
        val settings = userSettings.value
        val useCfTranscribe = apiKeyStore.state.value.routeMode == AiRouteMode.CF_TRANSCRIBE
        try {
            val result = if (useCfTranscribe) {
                val transcribed = cfRelayTranscribeClient.transcribe(
                    audioBytes = attempt.wavBytes,
                    contentType = DEFAULT_CF_AUDIO_CONTENT_TYPE
                )
                scoreSingleWordFromCfTranscript(
                    targetWord = attempt.targetWord,
                    expectedIpa = attempt.expectedIpa,
                    transcript = transcribed.text,
                    modelName = transcribed.model,
                    audioSeconds = attempt.durationSeconds
                )
            } else {
                aiService.scoreSingleWord(
                    audioWavBytes = attempt.wavBytes,
                    audioSeconds = attempt.durationSeconds,
                    targetWord = attempt.targetWord,
                    expectedIpa = attempt.expectedIpa,
                    accent = settings.accentEnum,
                    settings = settings
                )
            }
            if (!result.isCfTranscribeMode) {
                recordUsageAsync(result.usage)
            }
            if (drillWordScoringToken != token) return
            _drillWordScore.value = result
            _drillWordScoreFailed.value = false
            pendingDrillWordAttempt = null
        } catch (e: CfRelayTranscribeException) {
            if (drillWordScoringToken != token) return
            Log.e(TAG, "CF single-word scoring failed", e)
            _drillWordScoreFailed.value = true
            _drillError.value = e.message
        } catch (e: TimeoutCancellationException) {
            if (drillWordScoringToken != token) return
            Log.e(TAG, "Single-word scoring timed out", e)
            _drillWordScoreFailed.value = true
            _drillError.value = "单词评分超时，可点重试或继续下一步。"
        } catch (e: CancellationException) {
            throw e
        } catch (e: MonthlyCostCapExceededException) {
            if (drillWordScoringToken != token) return
            _drillWordScoreFailed.value = true
            _drillError.value = e.message
        } catch (e: Exception) {
            if (drillWordScoringToken != token) return
            Log.e(TAG, "Single-word scoring failed", e)
            handleAiFailureSideEffects(e)
            _drillWordScoreFailed.value = true
            _drillError.value = e.localizedMessage ?: "单词评分失败，可点重试或继续下一步。"
        } finally {
            if (drillWordScoringToken == token) {
                _drillWordScoring.value = false
            }
        }
    }

    private fun clearDrillWordScoring() {
        drillWordScoringToken += 1L
        drillWordScoringJob?.cancel()
        drillWordScoringJob = null
        pendingDrillWordAttempt = null
        _drillWordScoring.value = false
        _drillWordScore.value = null
        _drillWordScoreFailed.value = false
    }

    fun cancelDrillRecording() {
        drillStopJob?.cancel()
        drillStopJob = null
        clearDrillWordScoring()
        if (!_drillRecordingActive.value) return
        _drillRecordingActive.value = false
        recorder.cancelRecording()
        _drillError.value = null
    }

    fun playDrillTempRecording() {
        if (player.playingKey.value == FLUENCY_DRILL_TEMP_AUDIO_KEY) {
            player.stop()
            return
        }
        val wav = drillTempWavBytes
        if (wav == null || wav.isEmpty()) {
            _toastMessage.value = "暂无练习录音，请先录制一段。"
            return
        }
        player.playPcmOrWav(
            scope = viewModelScope,
            key = FLUENCY_DRILL_TEMP_AUDIO_KEY,
            audioBytes = wav,
            mimeType = "audio/wav",
            slowMode = false,
            normalizeLoudness = true,
            onError = { msg -> _toastMessage.value = msg }
        )
    }

    fun clearDrillTempRecording() {
        drillStopJob?.cancel()
        drillStopJob = null
        clearDrillWordScoring()
        if (player.playingKey.value == FLUENCY_DRILL_TEMP_AUDIO_KEY) {
            player.stop()
        }
        drillTempWavBytes = null
        _hasDrillTempRecording.value = false
        _drillTempDurationSec.value = 0f
    }

    private fun stopDrillPlaybackAndClearTemp() {
        player.stop()
        cancelDrillRecording()
        clearDrillTempRecording()
        _drillError.value = null
    }

    // --- Accuracy Drill Session (Reuses Unscored Drill Recording Channel) ---

    fun startAccuracyDrill(currentReport: PronunciationReport) {
        if (_fluencyDrillSession.value != null) {
            exitFluencyDrill()
        }
        dismissWordLookup()
        player.stop()
        cancelDrillRecording()
        clearDrillTempRecording()
        _drillError.value = null
        _accentError.value = null

        val entrySentence = currentTargetSentence().trim()
        val entryTitle = currentTargetTitle().trim()
        val reportMatchesCurrentSentence = currentReport.targetText.trim() == entrySentence
        val inMemoryBytes = if (reportMatchesCurrentSentence) {
            latestAccentWavBytes?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        accuracyEntryWavBytes = inMemoryBytes?.copyOf()

        val sessions = (allSessionsState.value as? SyncState.Ready)?.data.orEmpty()
        val items = selectAccuracyDrillItems(
            sessions = sessions,
            currentReport = currentReport,
            phrases = currentAllPhrases(),
            hasEntryMemoryAudio = accuracyEntryWavBytes != null,
            sessionHasLocalAudio = { sessionId -> sessionAudioStore.exists(sessionId) },
            currentSentenceText = entrySentence,
            currentSentenceTitle = entryTitle
        )

        _accuracyDrillSession.value = AccuracyDrillSession(
            items = items,
            entryAccuracyScore = currentReport.accuracyScore.coerceIn(0, 100),
            entrySentenceText = entrySentence,
            entrySentenceTitle = entryTitle
        )
    }

    fun exitAccuracyDrill() {
        val active = _accuracyDrillSession.value
        player.stop()
        cancelDrillRecording()
        if (active != null && active.stage == AccuracyDrillStage.RETEST) {
            if (_accentRecordingActive.value) {
                cancelRecording()
            }
            if (_accentAnalyzing.value) {
                cancelAccentScoringJob()
            }
        }
        clearDrillTempRecording()
        accuracyEntryWavBytes = null
        _drillError.value = null
        _accuracyDrillSession.value = null
    }

    fun advanceAccuracyToDrill() {
        val session = _accuracyDrillSession.value ?: return
        stopDrillPlaybackAndClearTemp()
        _accuracyDrillSession.value = advanceAccuracyFromListen(session)
    }

    fun advanceAccuracyStep() {
        val session = _accuracyDrillSession.value ?: return
        stopDrillPlaybackAndClearTemp()
        val next = advanceAccuracyDrillStep(session)
        if (next.stage == AccuracyDrillStage.RETEST && session.stage != AccuracyDrillStage.RETEST) {
            _accentError.value = null
            _accentScoreFailed.value = false
        }
        _accuracyDrillSession.value = next
    }

    fun skipAccuracyCurrentWord() {
        val session = _accuracyDrillSession.value ?: return
        stopDrillPlaybackAndClearTemp()
        val next = skipAccuracyDrillWord(session)
        if (next.stage == AccuracyDrillStage.RETEST && session.stage != AccuracyDrillStage.RETEST) {
            _accentError.value = null
            _accentScoreFailed.value = false
        }
        _accuracyDrillSession.value = next
    }

    fun playAccuracyItemLocalRecording(item: AccuracyDrillItem) {
        if (player.playingKey.value == ACCURACY_ITEM_LOCAL_AUDIO_KEY) {
            player.stop()
            return
        }
        if (item.useEntryMemoryAudio) {
            val activeSession = _accuracyDrillSession.value
            val entrySentence = activeSession?.entrySentenceText?.trim().orEmpty()
            val matchesEntrySentence = entrySentence.isNotEmpty() &&
                item.sentenceText.trim() == entrySentence
            val inMemory = if (matchesEntrySentence) accuracyEntryWavBytes else null
            if (inMemory != null && inMemory.isNotEmpty()) {
                player.playPcmOrWav(
                    scope = viewModelScope,
                    key = ACCURACY_ITEM_LOCAL_AUDIO_KEY,
                    audioBytes = inMemory,
                    mimeType = "audio/wav",
                    slowMode = false,
                    normalizeLoudness = true,
                    onError = { msg -> _toastMessage.value = msg }
                )
                return
            }
        }
        val sessionId = item.localAudioSessionId
        if (sessionId.isNullOrBlank()) {
            _toastMessage.value = "暂无该原句的本地录音可回放。"
            return
        }
        player.prepare(viewModelScope, ACCURACY_ITEM_LOCAL_AUDIO_KEY, { _toastMessage.value = it }) prepare@{ current ->
            val wavBytes = withContext(Dispatchers.IO) {
                runCatching {
                    val file = sessionAudioStore.file(sessionId)
                    if (file.isFile && file.length() > 0L) file.readBytes() else null
                }.onFailure { err ->
                    Log.w(TAG, "Failed to read accuracy drill local audio for $sessionId", err)
                }.getOrNull()
            }
            if (!current()) return@prepare
            if (wavBytes == null || wavBytes.isEmpty()) {
                _toastMessage.value = "未找到该原句的本地录音文件。"
                return@prepare
            }
            if (_accuracyDrillSession.value == null) return@prepare
            player.playPcmOrWav(
                scope = viewModelScope,
                key = ACCURACY_ITEM_LOCAL_AUDIO_KEY,
                audioBytes = wavBytes,
                mimeType = "audio/wav",
                slowMode = false,
                normalizeLoudness = true,
                onError = { msg -> _toastMessage.value = msg }
            )
        }
    }

    // --- Live Real-time Dialogue ---

    /** 返回不可用原因；null 表示当前引擎可开启实时对话。 */
    private fun liveDialogueBlockReason(): String? {
        val config = apiKeyStore.gptLiveConfig.value
        return when (config.engine) {
            LiveEngine.GPT -> if (config.isReady) null else GPT_LIVE_NOT_CONFIGURED_MESSAGE
            LiveEngine.GEMINI -> if (isLiveRouteSupported(apiKeyStore.state.value.routeMode)) {
                null
            } else {
                LIVE_FIREBASE_ONLY_MESSAGE
            }
        }
    }

    fun openLiveDialogue() {
        val blockReason = liveDialogueBlockReason()
        if (blockReason != null) {
            _toastMessage.value = blockReason
            return
        }
        player.stop()
        _showLiveDialogue.value = true
    }

    fun closeLiveDialogue() {
        liveDialogueController.stopIfActive(triggerReview = false)
        _showLiveDialogue.value = false
    }

    fun selectLiveScenario(scenario: DialogueScenario) {
        liveDialogueController.selectScenario(scenario)
    }

    fun startLiveDialogue() {
        val blockReason = liveDialogueBlockReason()
        if (blockReason != null) {
            _toastMessage.value = blockReason
            return
        }
        if (_accentRecordingActive.value || _drillRecordingActive.value || _dialogueRecordingActive.value) {
            _toastMessage.value = "其他录音正在进行，麦克风已被占用，请先结束当前录音"
            return
        }
        player.stop()
        liveDialogueController.start(settings = userSettings.value)
    }

    fun stopLiveDialogue() {
        liveDialogueController.endSession(reachedDurationCap = false, triggerReview = true)
    }

    fun stopLiveDialogueIfActive() {
        liveDialogueController.stopIfActive(triggerReview = false)
    }

    fun retryLiveDialogueReview() {
        liveDialogueController.retryReview(settings = userSettings.value)
    }

    // --- Dialogue Coach ---

    fun startScenario(scenario: DialogueScenario) {
        liveDialogueController.stopIfActive(triggerReview = false)
        _showLiveDialogue.value = false
        dialogueSessionToken += 1L
        dialogueOpeningJob?.cancel()
        dialogueOpeningJob = null
        dialogueTurnJob?.cancel()
        dialogueTurnJob = null
        player.stop()
        recorder.cancelRecording()
        _reviewTurn.value = null
        reviewAudio.clear()
        _reviewIds.value = emptySet()
        dialogueUserAudioMap.clear()
        clearPendingDialogueTurn()
        _recordedTurnIds.value = emptySet()
        _dialogueRecordingActive.value = false
        _dialogueProcessing.value = false
        _dialogueError.value = null
        _dialogueSeedPhraseText.value = null
        _activeScenario.value = scenario
        _dialogueTurns.value = listOf(
            DialogueTurn(
                id = "opening_${scenario.id}",
                speaker = "coach",
                englishText = scenario.openingLineEn,
                chineseHint = scenario.openingLineZh
            )
        )
    }

    fun startDialogueFromPhrase(phrase: PracticePhrase) {
        val scenario = PhraseScenarioMapping.scenarioForPhrase(phrase.id) ?: return
        liveDialogueController.stopIfActive(triggerReview = false)
        _showLiveDialogue.value = false
        if (_accentRecordingActive.value) {
            cancelRecording()
        }
        selectTab(MainTab.DIALOGUE)

        val sessionToken = ++dialogueSessionToken
        dialogueOpeningJob?.cancel()
        dialogueOpeningJob = null
        dialogueTurnJob?.cancel()
        dialogueTurnJob = null
        player.stop()
        recorder.cancelRecording()
        _reviewTurn.value = null
        reviewAudio.clear()
        _reviewIds.value = emptySet()
        dialogueUserAudioMap.clear()
        clearPendingDialogueTurn()
        _recordedTurnIds.value = emptySet()
        _dialogueRecordingActive.value = false
        _dialogueError.value = null
        _activeScenario.value = scenario
        _dialogueSeedPhraseText.value = phrase.englishText
        _dialogueTurns.value = emptyList()
        _dialogueProcessing.value = true

        val settings = userSettings.value
        dialogueOpeningJob = viewModelScope.launch {
            try {
                val result = aiService.generateDialogueOpening(
                    scenario = scenario,
                    seedPhraseText = phrase.englishText,
                    accent = settings.accentEnum,
                    settings = settings
                )
                recordUsageAsync(result.usage)
                if (dialogueSessionToken != sessionToken) return@launch
                val openingTurnId = "opening_${scenario.id}_${UUID.randomUUID()}"
                val openingTurn = DialogueTurn(
                    id = openingTurnId,
                    speaker = "coach",
                    englishText = result.coachReplyEn,
                    chineseHint = result.coachReplyZh
                )
                _dialogueTurns.value = listOf(openingTurn)
                if (result.coachReplyEn.isNotBlank()) {
                    playSpeech(
                        audioKey = openingTurnId,
                        text = result.coachReplyEn,
                        label = scenario.titleZh
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: MonthlyCostCapExceededException) {
                if (dialogueSessionToken != sessionToken) return@launch
                _dialogueTurns.value = listOf(
                    DialogueTurn(
                        id = "opening_${scenario.id}",
                        speaker = "coach",
                        englishText = scenario.openingLineEn,
                        chineseHint = scenario.openingLineZh
                    )
                )
                _dialogueError.value = e.message
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Seeded dialogue opening timed out; falling back to default opening", e)
                if (dialogueSessionToken != sessionToken) return@launch
                _dialogueTurns.value = listOf(
                    DialogueTurn(
                        id = "opening_${scenario.id}",
                        speaker = "coach",
                        englishText = scenario.openingLineEn,
                        chineseHint = scenario.openingLineZh
                    )
                )
                _toastMessage.value = "主题开场生成超时，已切回默认开场"
            } catch (e: Exception) {
                Log.w(TAG, "Seeded dialogue opening failed; falling back to default opening", e)
                handleAiFailureSideEffects(e)
                if (dialogueSessionToken != sessionToken) return@launch
                _dialogueTurns.value = listOf(
                    DialogueTurn(
                        id = "opening_${scenario.id}",
                        speaker = "coach",
                        englishText = scenario.openingLineEn,
                        chineseHint = scenario.openingLineZh
                    )
                )
                _toastMessage.value = "主题开场生成失败，已切回默认开场"
            } finally {
                if (dialogueSessionToken == sessionToken) {
                    _dialogueProcessing.value = false
                }
            }
        }
    }

    fun exitScenario() {
        dialogueSessionToken += 1L
        dialogueOpeningJob?.cancel()
        dialogueOpeningJob = null
        dialogueTurnJob?.cancel()
        dialogueTurnJob = null
        player.stop()
        recorder.cancelRecording()
        _reviewTurn.value = null
        reviewAudio.clear()
        _reviewIds.value = emptySet()
        dialogueUserAudioMap.clear()
        clearPendingDialogueTurn()
        _recordedTurnIds.value = emptySet()
        _dialogueRecordingActive.value = false
        _dialogueProcessing.value = false
        _dialogueError.value = null
        _dialogueSeedPhraseText.value = null
        _activeScenario.value = null
        _dialogueTurns.value = emptyList()
    }

    fun toggleDialogueRecording(reviewId: String? = null) {
        val scenario = _activeScenario.value ?: return
        if (_dialogueProcessing.value || dialogueTurnJob?.isActive == true) return
        if (reviewId != null && _dialogueTurns.value.none { it.id == reviewId && it.speaker == "user" }) return
        if (_accentRecordingActive.value || _drillRecordingActive.value) {
            _toastMessage.value = "跟读录音进行中，麦克风已被占用，请先结束或取消跟读录音"
            return
        }
        if (_dialogueRecordingActive.value && _reviewTurn.value != reviewId) return
        onDialogueMicTap(recording = _dialogueRecordingActive.value, finish = { finishDialogueRecording(scenario) }) { onLimit ->
            player.stop()
            if (!_dialogueTurnRetryAvailable.value) _dialogueError.value = null
            val started = recorder.startRecording(
                scope = viewModelScope,
                maxDurationSeconds = DIALOGUE_MAX_RECORD_SECONDS,
                onMaxDurationReached = onLimit,
                onError = { msg ->
                    _reviewTurn.value = null
                    _dialogueRecordingActive.value = false
                    _dialogueError.value = msg
                }
            )
            if (started) {
                _reviewTurn.value = reviewId
            }
            _dialogueRecordingActive.value = started
        }
    }

    private fun finishDialogueRecording(scenario: DialogueScenario) {
        if (!_dialogueRecordingActive.value) return
        val reviewId = _reviewTurn.value
        _reviewTurn.value = null
        _dialogueRecordingActive.value = false
        val sessionToken = dialogueSessionToken
        dialogueTurnJob = viewModelScope.launch {
            val recorded = recorder.stopRecording()
            if (recorded == null) {
                if (dialogueSessionToken == sessionToken) {
                    _dialogueError.value = "录音太短，请再说一次。"
                }
                return@launch
            }
            if (dialogueSessionToken != sessionToken) return@launch
            dialogueSubmission.finish(reviewId, saveReview = { turnId ->
                if (reviewAudio.size >= 16 && turnId !in reviewAudio) reviewAudio.remove(reviewAudio.keys.first())
                reviewAudio[turnId] = recorded.wavBytes
                _reviewIds.value = reviewAudio.keys.toSet()
            }, makeTurn = {
                PendingDialogueTurn(
                    sessionToken = sessionToken,
                    scenario = scenario,
                    wavBytes = recorded.wavBytes,
                    durationSeconds = recorded.durationSeconds,
                    history = _dialogueTurns.value,
                    seedPhraseText = _dialogueSeedPhraseText.value
                )
            }, send = { pending ->
                _dialogueTurnRetryAvailable.value = false
                submitDialogueTurn(pending)
            })
        }
    }

    /** Resubmits the kept recording and context of the last failed dialogue turn. */
    fun retryDialogueTurn() {
        val pending = dialogueSubmission.pending ?: return
        if (_dialogueProcessing.value || _dialogueRecordingActive.value || dialogueTurnJob?.isActive == true) return
        if (pending.sessionToken != dialogueSessionToken) {
            clearPendingDialogueTurn()
            return
        }
        _dialogueTurnRetryAvailable.value = false
        dialogueTurnJob = viewModelScope.launch {
            submitDialogueTurn(pending)
        }
    }

    private fun clearPendingDialogueTurn() {
        dialogueSubmission.clear()
        _dialogueTurnRetryAvailable.value = false
    }

    private suspend fun submitDialogueTurn(pending: PendingDialogueTurn) {
        val sessionToken = pending.sessionToken
        val scenario = pending.scenario
        _dialogueProcessing.value = true
        _dialogueError.value = null
        val settings = userSettings.value
        var failureMessage: String? = null
        try {
            val result = aiService.evaluateDialogueTurn(
                audioWavBytes = pending.wavBytes,
                audioSeconds = pending.durationSeconds,
                scenario = scenario,
                history = pending.history,
                accent = settings.accentEnum,
                settings = settings,
                seedPhraseText = pending.seedPhraseText
            )
            recordUsageAsync(result.usage)
            if (dialogueSessionToken != sessionToken) return
            if (dialogueSubmission.pending === pending) {
                clearPendingDialogueTurn()
            }
            val userTurn = DialogueTurn(
                id = UUID.randomUUID().toString(),
                speaker = "user",
                englishText = result.userTranscript.ifBlank { "(未清晰识别语音)" },
                accentScore = result.accentScore,
                pronunciationTip = result.pronunciationTip,
                naturalAlternative = result.naturalAlternative,
                usageLabel = "${result.usage.totalTokens} tok · ${settings.formatCost(result.usage.costUsd)}"
            )
            val coachTurnId = UUID.randomUUID().toString()
            val coachTurn = DialogueTurn(
                id = coachTurnId,
                speaker = "coach",
                englishText = result.coachReplyEn,
                chineseHint = result.coachReplyZh
            )
            if (dialogueUserAudioMap.size >= 16) {
                val oldestKey = dialogueUserAudioMap.keys.firstOrNull()
                if (oldestKey != null) dialogueUserAudioMap.remove(oldestKey)
            }
            dialogueUserAudioMap[userTurn.id] = pending.wavBytes
            _recordedTurnIds.value = dialogueUserAudioMap.keys.toSet()
            _dialogueTurns.value = _dialogueTurns.value + userTurn + coachTurn
            // The reply is usable now; the cloud write below must never hold the processing state.
            _dialogueProcessing.value = false

            if (result.coachReplyEn.isNotBlank()) {
                playSpeech(
                    audioKey = coachTurnId,
                    text = result.coachReplyEn,
                    label = scenario.titleZh
                )
            }

            persistDialogueSessionAsync(
                accentCode = settings.accentEnum.code,
                scenarioTitle = scenario.titleZh,
                result = result
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Dialogue evaluation timed out", e)
            failureMessage = "对话响应超时，请稍后再试。"
        } catch (e: CancellationException) {
            throw e
        } catch (e: MonthlyCostCapExceededException) {
            failureMessage = e.message ?: "已达月度费用上限，AI 对话已暂停"
        } catch (e: Exception) {
            Log.e(TAG, "Dialogue evaluation failed", e)
            handleAiFailureSideEffects(e)
            failureMessage = e.localizedMessage ?: "对话处理失败，请重试。"
        } finally {
            if (dialogueSessionToken == sessionToken) {
                _dialogueProcessing.value = false
            }
        }
        if (failureMessage != null && dialogueSessionToken == sessionToken) {
            _dialogueError.value = failureMessage
            _dialogueTurnRetryAvailable.value = dialogueSubmission.pending === pending
        }
    }

    private fun persistDialogueSessionAsync(
        accentCode: String,
        scenarioTitle: String,
        result: DialogueEvaluationResult
    ) {
        val targetText = result.naturalAlternative.ifBlank { result.userTranscript }
        persistPractice(
            PendingSessionSave(
                mode = "DIALOGUE",
                accent = accentCode,
                title = scenarioTitle,
                targetText = targetText,
                transcript = result.userTranscript,
                overallScore = result.accentScore,
                accuracyScore = result.accuracyScore,
                fluencyScore = result.fluencyScore,
                intonationScore = result.intonationScore,
                rhythmScore = result.rhythmScore,
                summaryFeedback = result.pronunciationTip,
                weakWords = result.weakWords
            )
        )
    }
    // --- TTS Speech Playback (Persistent Cache + Streaming Gemini TTS + Local Slow Speed) ---

    private suspend fun synthesizeSpeechWithBilling(
        text: String,
        accent: AccentType,
        label: String,
        settings: UserSettings,
        onAudioChunk: (suspend (ByteArray, String) -> Unit)?
    ): SynthesizedSpeech {
        try {
            return aiService.synthesizeSpeech(
                text = text,
                accent = accent,
                label = label,
                settings = settings,
                onAudioChunk = onAudioChunk
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleAiFailureSideEffects(e)
            throw e
        }
    }

    private fun isRecordingSpeech(): Boolean =
        _accentRecordingActive.value || _drillRecordingActive.value || _dialogueRecordingActive.value ||
            _dailyShadowRecordingActive.value || _dailyRetellRecordingActive.value

    fun playSpeech(
        audioKey: String,
        text: String,
        label: String,
        slowOverride: Boolean? = null,
        accent: AccentType = userSettings.value.accentEnum
    ) {
        if (text.isBlank() || isRecordingSpeech()) return
        if (audioKey.startsWith("accent_demo_")) {
            initialPhraseInitialized = true
        }
        if (playingAudioKey.value == audioKey) {
            player.stop()
            return
        }
        val settings = userSettings.value
        val slow = slowOverride ?: _slowSpeechMode.value
        val chunks = _selectedPhrase.value.effectiveChunks

        if (settings.ttsEngineEnum == TtsEngineMode.DEVICE_TTS) {
            player.speakWithDeviceTts(
                scope = viewModelScope,
                key = audioKey,
                text = text,
                accent = accent,
                slowMode = slow,
                chunks = chunks,
                onError = { msg -> _toastMessage.value = msg }
            )
            return
        }

        // Key by engine + accent + text so both speeds reuse cached audio while isolating engines
        val engine = settings.ttsEngineEnum
        val cacheKey = ttsSpeechCacheKey(engine, accent.code, text)
        player.prepare(viewModelScope, audioKey, { _toastMessage.value = it }) prepare@{ current ->
            val cached = player.ttsCache.get(cacheKey)
            if (!current()) return@prepare
            if (cached != null) {
                player.playPcmOrWav(
                    scope = viewModelScope,
                    key = audioKey,
                    audioBytes = cached.bytes,
                    mimeType = cached.mimeType,
                    slowMode = slow,
                    text = text,
                    chunks = chunks,
                    onError = { msg -> _toastMessage.value = msg }
                )
                return@prepare
            }

            if (engine == TtsEngineMode.CF_RELAY || slow) {
                _ttsLoadingKey.value = audioKey
                player.playFetchedAudio(
                    scope = viewModelScope,
                    key = audioKey,
                    slowMode = { slowOverride ?: _slowSpeechMode.value },
                    text = text,
                    chunks = chunks,
                    onAudioReady = {
                        if (_ttsLoadingKey.value == audioKey) {
                            _ttsLoadingKey.value = null
                        }
                    },
                    onError = { msg -> _toastMessage.value = msg },
                    onFinally = {
                        if (_ttsLoadingKey.value == audioKey) {
                            _ttsLoadingKey.value = null
                        }
                    }
                ) {
                    // Slow playback needs the full waveform to locate quiet boundaries.
                    val clip = if (engine == TtsEngineMode.CF_RELAY) {
                        val audio = cfRelayTtsClient.synthesizeSpeech(text, accent)
                        audio.audioBytes to audio.mimeType
                    } else {
                        val audio = synthesizeSpeechWithBilling(text, accent, label, settings, null)
                        recordUsageAsync(audio.usage)
                        audio.audioBytes to audio.mimeType
                    }
                    player.ttsCache.put(cacheKey, clip.first, clip.second)
                    clip
                }
                return@prepare
            }

            _ttsLoadingKey.value = audioKey
            player.playPcmStream(
                scope = viewModelScope,
                key = audioKey,
                onFirstChunkPlaying = {
                    if (_ttsLoadingKey.value == audioKey) {
                        _ttsLoadingKey.value = null
                    }
                },
                onError = { msg -> _toastMessage.value = msg },
                onFinally = {
                    if (_ttsLoadingKey.value == audioKey) {
                        _ttsLoadingKey.value = null
                    }
                }
            ) { emitChunk ->
                try {
                    val synthesized = synthesizeSpeechWithBilling(
                        text = text,
                        accent = accent,
                        label = label,
                        settings = settings,
                        onAudioChunk = emitChunk
                    )
                    player.ttsCache.put(cacheKey, synthesized.audioBytes, synthesized.mimeType)
                    recordUsageAsync(synthesized.usage)
                } catch (e: MonthlyCostCapExceededException) {
                    if (monthlyCostCapGuard.activeViolation.value == null) {
                        _toastMessage.value = e.message ?: "已达月度费用上限，AI 朗读已暂停"
                    }
                    throw e
                }
            }
        }
    }

    // --- Settings & Persistence ---

    private fun persistPractice(item: PendingSessionSave, audio: ByteArray? = null) {
        viewModelScope.launch {
            practiceOutbox.submit(item) { saved ->
                if (audio != null) saveAccentSessionAudioQuietly(saved.id, audio)
                sendPractice(saved)
            }
            refreshSyncSaveError()
        }
    }

    private suspend fun sendPractice(item: PendingSessionSave): Boolean =
        repository.savePracticeSession(
            mode = item.mode,
            accent = item.accent,
            title = item.title,
            targetText = item.targetText,
            transcript = item.transcript,
            overallScore = item.overallScore,
            accuracyScore = item.accuracyScore,
            fluencyScore = item.fluencyScore,
            intonationScore = item.intonationScore,
            rhythmScore = item.rhythmScore,
            summaryFeedback = item.summaryFeedback,
            weakWords = item.weakWords,
            sessionId = item.id,
            ownerId = userId
        ).isSuccess

    private fun refreshSyncSaveError() {
        _syncSaveError.value = when {
            practiceOutbox.warning != null -> practiceOutbox.warning
            pendingSettingsSave != null -> "偏好设置云端保存失败"
            usageLogRecorder.failedCount.value > 0 -> "账单记录云端写入失败（已保留，待重试）"
            settingsStreamFailed -> "偏好设置云端同步失败"
            usageSyncError.value != null -> "额度账单同步失败"
            else -> null
        }
    }

    fun retryCloudSync() {
        if (_syncRetrying.value) return
        viewModelScope.launch {
            _syncRetrying.value = true
            try {
                val pendingSettings = pendingSettingsSave
                if (pendingSettings != null) {
                    repository.saveUserSettings(pendingSettings)
                        .onSuccess {
                            if (pendingSettingsSave === pendingSettings) {
                                pendingSettingsSave = null
                            }
                        }
                }

                practiceOutbox.retry(::sendPractice)
                usageLogRecorder.retryFailed()

                // Resubscribes every Firestore stream (settings, history, ledgers), e.g. after a
                // listener ended with an error, so none of them stays stuck in a failed state.
                if (allSessionsState.value is SyncState.Error ||
                    usageLogsState.value is SyncState.Error ||
                    monthUsageLogsState.value is SyncState.Error ||
                    settingsStreamFailed
                ) {
                    syncRetryTrigger.value += 1
                }

                refreshSyncSaveError()
            } finally {
                _syncRetrying.value = false
            }
        }
    }

    fun updateSettings(updated: UserSettings) {
        if (lastCloudSettings == null) {
            // Never write a copy of the local defaults over the cloud document.
            _toastMessage.value = "云端偏好设置尚未同步完成，暂不能修改，请稍后重试"
            if (settingsStreamFailed) {
                syncRetryTrigger.value += 1
            }
            return
        }
        viewModelScope.launch {
            repository.saveUserSettings(updated)
                .onSuccess {
                    pendingSettingsSave = null
                    refreshSyncSaveError()
                }
                .onFailure { e ->
                    pendingSettingsSave = updated
                    _syncSaveError.value = "偏好设置云端保存失败"
                    _toastMessage.value = "保存配置失败：${e.localizedMessage ?: "未知错误"}"
                }
        }
    }

    fun switchAccent(accent: AccentType) {
        val current = userSettings.value
        if (current.accentEnum == accent) return
        updateSettings(current.copy(targetAccent = accent.code))
    }

    fun switchTtsEngine(mode: TtsEngineMode) {
        val current = userSettings.value
        if (current.ttsEngineEnum == mode) return
        player.stop()
        updateSettings(current.copy(ttsEngine = mode.code))
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            repository.deletePracticeSession(sessionId)
                .onSuccess {
                    practiceOutbox.acknowledge(sessionId)
                    if (player.playingKey.value == sessionAudioPlaybackKey(sessionId)) {
                        player.stop()
                    }
                    try {
                        withContext(Dispatchers.IO) {
                            sessionAudioStore.delete(sessionId)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to delete local audio for session $sessionId", e)
                    }
                }
                .onFailure { e ->
                    _toastMessage.value = "删除记录失败：${e.localizedMessage ?: "未知错误"}"
                }
        }
    }

    fun deleteUsageLog(logId: String) {
        viewModelScope.launch {
            repository.deleteUsageLog(logId)
                .onFailure { e ->
                    _toastMessage.value = "删除账单条目失败：${e.localizedMessage ?: "未知错误"}"
                }
        }
    }

    // --- AI Studio API Key Quick-Binding ---

    fun resetApiKeyTestState() {
        _apiKeyTestState.value = ApiKeyTestState.Idle
    }

    fun selectAiRouteMode(mode: AiRouteMode) {
        val hasAnyDirectKey = serviceProfileStore.resolveProfile(ServiceProfileType.TEXT).hasApiKey ||
            serviceProfileStore.resolveProfile(ServiceProfileType.TTS).hasApiKey ||
            !apiKeyStore.getEffectiveApiKey().isNullOrBlank()
        if (mode == AiRouteMode.AI_STUDIO_KEY && !hasAnyDirectKey) {
            _toastMessage.value = "请先在下方输入或粘贴你的个人 AI Studio API Key"
            return
        }
        apiKeyStore.setRouteMode(mode)
        _toastMessage.value = "已切换至：${mode.badgeLabel}"
    }

    fun selectLiveEngine(engine: LiveEngine) {
        apiKeyStore.setLiveEngine(engine)
        _toastMessage.value = "实时对话引擎已切换至：${engine.labelZh}"
    }

    fun saveGptLiveConnection(baseUrl: String, apiKey: String) {
        apiKeyStore.saveGptLiveConnection(baseUrl, apiKey)
        _toastMessage.value = "GPT Live 连接已在本机保存"
    }

    fun clearGptLiveApiKey() {
        apiKeyStore.clearGptLiveApiKey()
        _toastMessage.value = "已清除本机保存的 CPA Key"
    }

    fun saveInAppApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        if (cleaned.length < 20) {
            _apiKeyTestState.value = ApiKeyTestState.Failed("密钥长度似乎不正确，请确认复制了完整的 AI Studio API Key。")
            return
        }
        apiKeyStore.saveInAppApiKey(cleaned)
        serviceProfileStore.updateTextApiKey(cleaned)
        _apiKeyTestState.value = ApiKeyTestState.Idle
        _textProfileTestState.value = ApiKeyTestState.Idle
        if (serviceProfileStore.currentConfig().linkTtsToText) {
            _ttsProfileTestState.value = ApiKeyTestState.Idle
        }
        _toastMessage.value = if (apiKeyStore.state.value.routeMode == AiRouteMode.AI_STUDIO_KEY) {
            "AI Studio Key 已在本机保存并生效"
        } else {
            "AI Studio Key 已在本机保存，如需直连请在上方手动切换"
        }
        verifyApiKey(cleaned)
    }

    fun clearInAppApiKey() {
        apiKeyStore.clearInAppApiKey()
        serviceProfileStore.updateTextApiKey("")
        _apiKeyTestState.value = ApiKeyTestState.Idle
        _textProfileTestState.value = ApiKeyTestState.Idle
        if (serviceProfileStore.currentConfig().linkTtsToText) {
            _ttsProfileTestState.value = ApiKeyTestState.Idle
        }
        _toastMessage.value = "已清除本机保存的 API Key"
    }

    fun saveTextRelayConfig(rawBaseUrl: String, rawRelayToken: String): RelayBaseUrlValidation {
        val result = serviceProfileStore.saveTextRelayConfig(rawBaseUrl, rawRelayToken)
        if (result is RelayBaseUrlValidation.Valid) {
            _apiKeyTestState.value = ApiKeyTestState.Idle
            _textProfileTestState.value = ApiKeyTestState.Idle
            if (serviceProfileStore.currentConfig().linkTtsToText) {
                _ttsProfileTestState.value = ApiKeyTestState.Idle
            }
            _toastMessage.value = if (result.normalizedBaseUrl.isNotEmpty()) {
                "自定义中转配置已保存并立即生效"
            } else {
                "已恢复官方端点直连"
            }
        }
        return result
    }

    fun saveTextProfile(
        rawBaseUrl: String,
        rawApiKey: String,
        rawModel: String,
        rawRelayToken: String?
    ): RelayBaseUrlValidation {
        val result = serviceProfileStore.saveTextProfile(
            rawBaseUrl = rawBaseUrl,
            rawApiKey = rawApiKey,
            rawModel = rawModel,
            rawRelayToken = rawRelayToken
        )
        if (result is RelayBaseUrlValidation.Valid) {
            val cleanedKey = rawApiKey.trim()
            if (cleanedKey.isNotEmpty()) {
                apiKeyStore.saveInAppApiKey(cleanedKey)
            } else if (apiKeyStore.state.value.hasInAppKey) {
                apiKeyStore.clearInAppApiKey()
            }
            _apiKeyTestState.value = ApiKeyTestState.Idle
            _textProfileTestState.value = ApiKeyTestState.Idle
            if (serviceProfileStore.currentConfig().linkTtsToText) {
                _ttsProfileTestState.value = ApiKeyTestState.Idle
            }
            _toastMessage.value = "文本模型配置已保存并立即生效"
        }
        return result
    }

    fun setLinkTtsToText(linked: Boolean) {
        serviceProfileStore.setLinkTtsToText(linked)
        _ttsProfileTestState.value = ApiKeyTestState.Idle
        _toastMessage.value = if (linked) {
            "朗读 TTS 已开启与文本配置共用"
        } else {
            "朗读 TTS 已切换为独立配置"
        }
    }

    fun saveTtsLinkedModel(rawModel: String) {
        serviceProfileStore.saveTtsLinkedModel(rawModel)
        _ttsProfileTestState.value = ApiKeyTestState.Idle
        _toastMessage.value = "朗读 TTS 模型配置已保存"
    }

    fun saveTtsProfile(
        rawBaseUrl: String,
        rawApiKey: String,
        rawModel: String,
        rawRelayToken: String?
    ): RelayBaseUrlValidation {
        val result = serviceProfileStore.saveTtsProfile(
            rawBaseUrl = rawBaseUrl,
            rawApiKey = rawApiKey,
            rawModel = rawModel,
            rawRelayToken = rawRelayToken
        )
        if (result is RelayBaseUrlValidation.Valid) {
            _ttsProfileTestState.value = ApiKeyTestState.Idle
            _toastMessage.value = "朗读 TTS 配置已保存并立即生效"
        }
        return result
    }

    fun testServiceProfileConnection(profileType: ServiceProfileType) {
        val targetState = when (profileType) {
            ServiceProfileType.TEXT -> _textProfileTestState
            ServiceProfileType.TTS -> _ttsProfileTestState
        }
        val effectiveProfile = serviceProfileStore.resolveProfile(profileType)
        if (!effectiveProfile.hasApiKey && !effectiveProfile.hasCustomRelayConfig) {
            targetState.value = ApiKeyTestState.Failed("尚未保存 API Key，请先填写并保存")
            return
        }
        viewModelScope.launch {
            targetState.value = ApiKeyTestState.Testing
            aiService.testServiceProfileConnection(profileType)
                .onSuccess { result ->
                    targetState.value = ApiKeyTestState.Success(result.latencyMs, result.message)
                }
                .onFailure { err ->
                    targetState.value = ApiKeyTestState.Failed(
                        err.localizedMessage ?: CONNECTION_TEST_NETWORK_ERROR_MESSAGE
                    )
                }
        }
    }

    fun verifyApiKey(candidateKey: String?) {
        val textProfile = serviceProfileStore.resolveProfile(ServiceProfileType.TEXT)
        val keyToTest = candidateKey?.trim()?.ifBlank { null }
            ?: textProfile.apiKey.ifBlank { null }
            ?: apiKeyStore.getEffectiveApiKey()
        if (keyToTest.isNullOrBlank() && !textProfile.hasCustomRelayConfig) {
            _apiKeyTestState.value = ApiKeyTestState.Failed("当前没有可验证的 API Key")
            return
        }
        viewModelScope.launch {
            _apiKeyTestState.value = ApiKeyTestState.Testing
            aiService.verifyDirectApiKey(keyToTest)
                .onSuccess { result ->
                    _apiKeyTestState.value = ApiKeyTestState.Success(result.latencyMs, result.message)
                }
                .onFailure { err ->
                    _apiKeyTestState.value = ApiKeyTestState.Failed(
                        err.localizedMessage ?: CONNECTION_TEST_NETWORK_ERROR_MESSAGE
                    )
                }
        }
    }

    /**
     * Counts the spend with the cost cap immediately; a failed or interrupted cloud write stays
     * queued in [usageLogRecorder] (still counted) until a retry or the synced ledger confirms it.
     */
    private fun recordUsageAsync(usage: TokenUsageResult) {
        val pending = usageLogRecorder.reserve(usage)
        viewModelScope.launch {
            if (!usageLogRecorder.persist(pending)) {
                Log.w(TAG, "Failed to save usage log to Firestore; kept for retry")
            }
        }
    }

    fun onAccountLinked() {
        _toastMessage.value = "已绑定 Google 账号，练习记录与账单已保留"
    }

    private fun List<UsageLog>.toCostEntries(): List<Pair<String, MonthlyCostEntry>> = map { log ->
        log.id to MonthlyCostEntry(
            timestampMillis = log.createdAt?.toDate()?.time,
            costUsd = log.costUsd
        )
    }

    /**
     * Month figures come from the unlimited month-range query merged with the recent ledger;
     * call count / average keep describing the recent ledger list shown on the ledger screen.
     */
    private fun computeUsageSummary(
        recentLogs: List<UsageLog>,
        monthLogs: List<UsageLog>
    ): UsageDashboardSummary {
        val seenIds = HashSet<String>()
        val logs = (monthLogs + recentLogs).filter { it.id.isBlank() || seenIds.add(it.id) }
        val nowMillis = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val todayYear = cal.get(Calendar.YEAR)
        val todayMonth = cal.get(Calendar.MONTH)
        val todayDay = cal.get(Calendar.DAY_OF_YEAR)

        var todayTokens = 0L
        var todayCost = 0.0
        var monthTokens = 0L
        val monthCost = computeLocalCalendarMonthCostUsd(
            entries = logs.map { log ->
                MonthlyCostEntry(
                    timestampMillis = log.createdAt?.toDate()?.time,
                    costUsd = log.costUsd
                )
            },
            nowMillis = nowMillis
        )
        var scoringCost = 0.0
        var dialogueCost = 0.0
        var ttsCost = 0.0

        // Prepare last 7 days buckets (oldest -> today)
        val dayBuckets = ArrayList<Triple<String, Int, Int>>(7)
        val bucketCosts = DoubleArray(7)
        val bucketTokens = LongArray(7)
        val weekdayNames = arrayOf("日", "一", "二", "三", "四", "五", "六")
        for (offset in 6 downTo 0) {
            val c = Calendar.getInstance().apply { timeInMillis = nowMillis }
            c.add(Calendar.DAY_OF_YEAR, -offset)
            val label = if (offset == 0) "今" else "周${weekdayNames[c.get(Calendar.DAY_OF_WEEK) - 1]}"
            dayBuckets.add(Triple(label, c.get(Calendar.YEAR), c.get(Calendar.DAY_OF_YEAR)))
        }

        val itemCal = Calendar.getInstance()
        for (log in logs) {
            val millis = log.createdAt?.toDate()?.time ?: nowMillis
            itemCal.timeInMillis = millis
            val y = itemCal.get(Calendar.YEAR)
            val m = itemCal.get(Calendar.MONTH)
            val d = itemCal.get(Calendar.DAY_OF_YEAR)

            if (y == todayYear && d == todayDay) {
                todayTokens += log.totalTokens
                todayCost += log.costUsd
            }
            if (y == todayYear && m == todayMonth) {
                monthTokens += log.totalTokens
                when (log.operationEnum) {
                    UsageOperation.ACCENT_SCORING -> scoringCost += log.costUsd
                    UsageOperation.DIALOGUE_TURN -> dialogueCost += log.costUsd
                    UsageOperation.GEMINI_TTS -> ttsCost += log.costUsd
                }
            }
            for (i in 0 until dayBuckets.size) {
                if (dayBuckets[i].second == y && dayBuckets[i].third == d) {
                    bucketCosts[i] += log.costUsd
                    bucketTokens[i] += log.totalTokens
                    break
                }
            }
        }

        val totalCalls = recentLogs.size
        val totalCostAll = recentLogs.sumOf { it.costUsd }
        val avgCost = if (totalCalls > 0) totalCostAll / totalCalls else 0.0

        val points = dayBuckets.mapIndexed { idx, bucket ->
            DailyUsagePoint(
                dayLabel = bucket.first,
                costUsd = bucketCosts[idx],
                tokens = bucketTokens[idx]
            )
        }

        return UsageDashboardSummary(
            todayTokens = todayTokens,
            todayCostUsd = todayCost,
            monthTokens = monthTokens,
            monthCostUsd = monthCost,
            totalCalls = totalCalls,
            avgCostPerCallUsd = avgCost,
            scoringCostUsd = scoringCost,
            dialogueCostUsd = dialogueCost,
            ttsCostUsd = ttsCost,
            lastSevenDays = points
        )
    }

    override fun onCleared() {
        dailyPassageCoordinator.stop()
        dailyShadowWavBytes = null
        dailyRetellWavBytes = null
        liveDialogueController.release()
        drillTempWavBytes = null
        fluencyEntryWavBytes = null
        fluencyEntrySessionId = null
        accuracyEntryWavBytes = null
        recorder.cancelRecording()
        player.release()
        super.onCleared()
    }
}

fun vocabularyAudioKey(word: String): String = "vocab_${normalizeVocabularyWordKey(word)}"
