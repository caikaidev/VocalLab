package im.kaiye.vocalab.ui

import android.annotation.SuppressLint
import android.util.Log
import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.core.LiveEngine
import im.kaiye.vocalab.core.MonthlyCostCapExceededException
import im.kaiye.vocalab.core.MonthlyCostCapGuard
import im.kaiye.vocalab.data.ai.GPT_LIVE_MODEL
import im.kaiye.vocalab.data.ai.LIVE_FALLBACK_MODEL
import im.kaiye.vocalab.data.ai.LIVE_FIREBASE_ONLY_MESSAGE
import im.kaiye.vocalab.data.ai.LIVE_MAX_DURATION_SECONDS
import im.kaiye.vocalab.data.ai.LIVE_MODEL
import im.kaiye.vocalab.data.ai.LiveDialogueReviewResult
import im.kaiye.vocalab.data.ai.LiveReviewItem
import im.kaiye.vocalab.data.ai.LiveSpeaker
import im.kaiye.vocalab.data.ai.LiveTranscriptAccumulator
import im.kaiye.vocalab.data.ai.LiveTranscriptEntry
import im.kaiye.vocalab.data.ai.buildLiveSystemInstruction
import im.kaiye.vocalab.data.ai.clampLiveDurationSeconds
import im.kaiye.vocalab.data.ai.estimateLiveSessionUsage
import im.kaiye.vocalab.data.ai.formatLiveConnectionFailureMessage
import im.kaiye.vocalab.data.ai.gptLiveVoiceNameForAccent
import im.kaiye.vocalab.data.ai.hasReviewableUserTranscript
import im.kaiye.vocalab.data.ai.isLiveDurationCapReached
import im.kaiye.vocalab.data.ai.isLiveRouteSupported
import im.kaiye.vocalab.data.ai.liveVoiceNameForAccent
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.CurriculumCatalog
import im.kaiye.vocalab.data.model.DialogueScenario
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.ui.components.formatCompactTokens
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val TAG = "LiveDialogueController"
private const val LIVE_CONNECT_TIMEOUT_MS = 20_000L

enum class LiveSessionStatus {
    IDLE,
    CONNECTING,
    ACTIVE,
    ENDED,
    ERROR
}

sealed interface LiveReviewState {
    data object Idle : LiveReviewState
    data object Loading : LiveReviewState
    data class Ready(
        val summaryZh: String,
        val items: List<LiveReviewItem>
    ) : LiveReviewState
    data class Skipped(val reasonZh: String) : LiveReviewState
    data class Error(val messageZh: String) : LiveReviewState
}

data class LiveDialogueUiState(
    val selectedScenario: DialogueScenario = CurriculumCatalog.scenarios.first(),
    val status: LiveSessionStatus = LiveSessionStatus.IDLE,
    val statusDetailZh: String? = null,
    val connectedModelName: String? = null,
    val elapsedSeconds: Int = 0,
    val maxDurationSeconds: Int = LIVE_MAX_DURATION_SECONDS,
    val endedByDurationCap: Boolean = false,
    val transcript: List<LiveTranscriptEntry> = emptyList(),
    val errorMessage: String? = null,
    val lastUsageSummaryZh: String? = null,
    val reviewState: LiveReviewState = LiveReviewState.Idle
) {
    val isBusy: Boolean
        get() = status == LiveSessionStatus.CONNECTING || status == LiveSessionStatus.ACTIVE
}

interface LiveSessionHandle {
    val transportClosed: Boolean get() = false
    suspend fun close()
}

interface LiveSessionConnector {
    suspend fun connectAndStart(
        modelName: String,
        systemInstruction: String,
        voiceName: String,
        onTranscript: (inputText: String?, outputText: String?) -> Unit
    ): LiveSessionHandle
}

@OptIn(PublicPreviewAPI::class)
private class FirebaseLiveSessionHandle(
    private val session: LiveSession
) : LiveSessionHandle {
    override val transportClosed: Boolean get() = session.isClosed()

    @SuppressLint("MissingPermission")
    override suspend fun close() {
        runCatching { session.stopAudioConversation() }
        runCatching { session.close() }
    }
}

@OptIn(PublicPreviewAPI::class)
class FirebaseLiveSessionConnector : LiveSessionConnector {
    @SuppressLint("MissingPermission")
    override suspend fun connectAndStart(
        modelName: String,
        systemInstruction: String,
        voiceName: String,
        onTranscript: (inputText: String?, outputText: String?) -> Unit
    ): LiveSessionHandle {
        val liveModel = Firebase.ai(backend = GenerativeBackend.googleAI()).liveModel(
            modelName = modelName,
            generationConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                speechConfig = SpeechConfig(voice = Voice(voiceName))
                inputAudioTranscription = AudioTranscriptionConfig()
                outputAudioTranscription = AudioTranscriptionConfig()
            },
            systemInstruction = content {
                text(systemInstruction)
            }
        )
        val session = liveModel.connect()
        try {
            session.startAudioConversation(
                functionCallHandler = null,
                transcriptHandler = { inputTranscription, outputTranscription ->
                    onTranscript(inputTranscription?.text, outputTranscription?.text)
                },
                enableInterruptions = true
            )
            return FirebaseLiveSessionHandle(session)
        } catch (e: Throwable) {
            withContext(NonCancellable) {
                runCatching { session.stopAudioConversation() }
                runCatching { session.close() }
            }
            throw e
        }
    }
}

class LiveDialogueController(
    private val scope: CoroutineScope,
    private val costCapGuard: MonthlyCostCapGuard,
    private val routeModeProvider: () -> AiRouteMode,
    private val reviewTranscript: suspend (DialogueScenario, List<LiveTranscriptEntry>, AccentType, UserSettings) -> LiveDialogueReviewResult,
    private val recordUsage: (TokenUsageResult) -> Unit,
    private val onAiFailureSideEffects: (Throwable) -> Unit,
    private val connector: LiveSessionConnector = FirebaseLiveSessionConnector(),
    private val liveEngineProvider: () -> LiveEngine = { LiveEngine.GEMINI },
    private val gptConnector: LiveSessionConnector? = null,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val maxDurationSeconds: Int = LIVE_MAX_DURATION_SECONDS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    initialScenario: DialogueScenario = CurriculumCatalog.scenarios.first()
) {
    private val lock = Any()
    private val transcriptAccumulator = LiveTranscriptAccumulator()

    private var sessionGeneration: Long = 0L
    private var activeHandle: LiveSessionHandle? = null
    private var activeEngine: LiveEngine = LiveEngine.GEMINI
    private var activeSettings: UserSettings? = null
    private var sessionStartedAtMillis: Long = -1L
    private var connectJob: Job? = null
    private var timerJob: Job? = null
    private var reviewJob: Job? = null

    private val _state = MutableStateFlow(
        LiveDialogueUiState(
            selectedScenario = initialScenario,
            maxDurationSeconds = maxDurationSeconds
        )
    )
    val state: StateFlow<LiveDialogueUiState> = _state.asStateFlow()

    fun selectScenario(scenario: DialogueScenario) {
        synchronized(lock) {
            if (_state.value.isBusy) return
            reviewJob?.cancel()
            reviewJob = null
            transcriptAccumulator.clear()
            _state.value = LiveDialogueUiState(
                selectedScenario = scenario,
                status = LiveSessionStatus.IDLE,
                maxDurationSeconds = maxDurationSeconds
            )
        }
    }

    fun start(settings: UserSettings) {
        val generation: Long
        val scenario: DialogueScenario
        val engine = liveEngineProvider()
        synchronized(lock) {
            if (_state.value.isBusy || connectJob?.isActive == true) {
                return
            }
            // GPT Live 走订阅额度：不查 Firebase 路线，也不走月度费用守卫。
            if (engine == LiveEngine.GEMINI) {
                if (!isLiveRouteSupported(routeModeProvider())) {
                    _state.value = _state.value.copy(
                        status = LiveSessionStatus.ERROR,
                        statusDetailZh = "路线不可用",
                        errorMessage = LIVE_FIREBASE_ONLY_MESSAGE
                    )
                    return
                }
                try {
                    costCapGuard.requireWithinCap()
                } catch (e: MonthlyCostCapExceededException) {
                    _state.value = _state.value.copy(
                        status = LiveSessionStatus.ERROR,
                        statusDetailZh = "月度费用已达上限",
                        errorMessage = e.message ?: "本月已达费用上限，无法开启实时对话"
                    )
                    return
                }
            }

            reviewJob?.cancel()
            reviewJob = null
            timerJob?.cancel()
            timerJob = null
            transcriptAccumulator.clear()

            generation = ++sessionGeneration
            scenario = _state.value.selectedScenario
            activeEngine = engine
            activeSettings = settings
            sessionStartedAtMillis = -1L

            _state.value = _state.value.copy(
                status = LiveSessionStatus.CONNECTING,
                statusDetailZh = "正在连接 ${if (engine == LiveEngine.GPT) GPT_LIVE_MODEL else LIVE_MODEL}…",
                connectedModelName = null,
                elapsedSeconds = 0,
                endedByDurationCap = false,
                transcript = emptyList(),
                errorMessage = null,
                lastUsageSummaryZh = null,
                reviewState = LiveReviewState.Idle
            )
        }

        val voiceName = if (engine == LiveEngine.GPT) {
            gptLiveVoiceNameForAccent(settings.accentEnum)
        } else {
            liveVoiceNameForAccent(settings.accentEnum)
        }
        val systemInstruction = buildLiveSystemInstruction(scenario, settings.accentEnum)

        val job = scope.launch {
            val result = if (engine == LiveEngine.GPT) {
                connectGptLive(
                    generation = generation,
                    systemInstruction = systemInstruction,
                    voiceName = voiceName
                )
            } else {
                connectWithFailover(
                    generation = generation,
                    systemInstruction = systemInstruction,
                    voiceName = voiceName
                )
            }
            if (result == null) return@launch

            val (handle, connectedModel) = result
            val shouldStartTimer = synchronized(lock) {
                if (sessionGeneration != generation || _state.value.status != LiveSessionStatus.CONNECTING) {
                    false
                } else {
                    activeHandle = handle
                    sessionStartedAtMillis = clockMillis()
                    _state.value = _state.value.copy(
                        status = LiveSessionStatus.ACTIVE,
                        statusDetailZh = "已连接 · 直接开口对话即可",
                        connectedModelName = connectedModel,
                        transcript = transcriptAccumulator.snapshot(),
                        elapsedSeconds = 0,
                        errorMessage = null
                    )
                    true
                }
            }

            if (!shouldStartTimer) {
                withContext(NonCancellable + ioDispatcher) {
                    handle.close()
                }
                return@launch
            }

            Log.i(TAG, "Live dialogue active: model=$connectedModel voice=$voiceName scenario=${scenario.id}")
            startDurationTimer(generation)
        }

        synchronized(lock) {
            if (sessionGeneration == generation) {
                connectJob = job
            } else {
                job.cancel()
            }
        }
    }

    // Callbacks may arrive on the transport thread before connectAndStart returns.
    // Give each model attempt its own identity so a failed primary cannot update its fallback.
    private var connectionAttempt = 0L

    private suspend fun openAttempt(
        generation: Long,
        transport: LiveSessionConnector,
        model: String,
        instruction: String,
        voice: String
    ): LiveSessionHandle {
        val attempt = synchronized(lock) {
            if (sessionGeneration != generation) throw CancellationException("Session ended")
            transcriptAccumulator.clear()
            ++connectionAttempt
        }
        val ready = kotlinx.coroutines.CompletableDeferred<LiveSessionHandle>()
        val owner = scope.launch(ioDispatcher) {
            var handle: LiveSessionHandle? = null
            try {
                handle = transport.connectAndStart(model, instruction, voice) { input, output ->
                    handleTranscriptChunk(generation, attempt, input, output)
                }
                // SDK audio jobs can be children of this coroutine for the entire call.
                ready.complete(handle)
                kotlinx.coroutines.awaitCancellation()
            } catch (e: Throwable) {
                ready.completeExceptionally(e)
                if (e is CancellationException) throw e
            } finally {
                withContext(NonCancellable) { handle?.close() }
            }
        }
        owner.invokeOnCompletion { cause ->
            if (cause != null) ready.completeExceptionally(cause)
        }
        val started = try {
            withTimeout(LIVE_CONNECT_TIMEOUT_MS) { ready.await() }
        } catch (e: Throwable) {
            owner.cancel()
            if (e is kotlinx.coroutines.TimeoutCancellationException) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                throw java.io.IOException("Live 握手或音频启动超时", e)
            }
            throw e
        }
        return object : LiveSessionHandle {
            override val transportClosed: Boolean get() = started.transportClosed
            override suspend fun close() { owner.cancelAndJoin() }
        }
    }

    private suspend fun connectGptLive(
        generation: Long,
        systemInstruction: String,
        voiceName: String
    ): Pair<LiveSessionHandle, String>? {
        val activeConnector = gptConnector
        if (activeConnector == null) {
            synchronized(lock) {
                if (sessionGeneration == generation) {
                    connectJob = null
                    _state.value = _state.value.copy(
                        status = LiveSessionStatus.ERROR,
                        statusDetailZh = "连接失败",
                        connectedModelName = null,
                        errorMessage = "GPT Live 连接器未初始化。"
                    )
                }
            }
            return null
        }
        return try {
            val handle = openAttempt(generation, activeConnector, GPT_LIVE_MODEL, systemInstruction, voiceName)
            handle to GPT_LIVE_MODEL
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "GPT Live connect failed", e)
            synchronized(lock) {
                if (sessionGeneration == generation) {
                    connectJob = null
                    val reason = e.localizedMessage?.trim().orEmpty()
                        .ifBlank { e.javaClass.simpleName }
                    _state.value = _state.value.copy(
                        status = LiveSessionStatus.ERROR,
                        statusDetailZh = "连接失败",
                        connectedModelName = null,
                        errorMessage = "GPT Live 连接失败：$reason"
                    )
                }
            }
            null
        }
    }

    private suspend fun connectWithFailover(
        generation: Long,
        systemInstruction: String,
        voiceName: String
    ): Pair<LiveSessionHandle, String>? {

        val primaryError: Throwable = try {
            val handle = openAttempt(generation, connector, LIVE_MODEL, systemInstruction, voiceName)
            return handle to LIVE_MODEL
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Primary live model $LIVE_MODEL failed; retrying with $LIVE_FALLBACK_MODEL", e)
            e
        }

        val stillCurrent = synchronized(lock) {
            if (sessionGeneration != generation || _state.value.status != LiveSessionStatus.CONNECTING) {
                false
            } else {
                _state.value = _state.value.copy(
                    statusDetailZh = "$LIVE_MODEL 连接失败，正在重试 $LIVE_FALLBACK_MODEL…"
                )
                true
            }
        }
        if (!stillCurrent) return null

        return try {
            val fallbackHandle = openAttempt(generation, connector, LIVE_FALLBACK_MODEL, systemInstruction, voiceName)
            fallbackHandle to LIVE_FALLBACK_MODEL
        } catch (e: CancellationException) {
            throw e
        } catch (fallbackError: Throwable) {
            Log.e(TAG, "Fallback live model $LIVE_FALLBACK_MODEL also failed", fallbackError)
            synchronized(lock) {
                if (sessionGeneration == generation) {
                    connectJob = null
                    _state.value = _state.value.copy(
                        status = LiveSessionStatus.ERROR,
                        statusDetailZh = "连接失败",
                        connectedModelName = null,
                        errorMessage = formatLiveConnectionFailureMessage(
                            primaryModel = LIVE_MODEL,
                            primaryError = primaryError,
                            fallbackModel = LIVE_FALLBACK_MODEL,
                            fallbackError = fallbackError
                        )
                    )
                }
            }
            null
        }
    }

    private fun handleTranscriptChunk(
        generation: Long,
        attempt: Long,
        inputText: String?,
        outputText: String?
    ) {
        synchronized(lock) {
            if (sessionGeneration != generation || connectionAttempt != attempt || !_state.value.isBusy) {
                return
            }
            var updated = _state.value.transcript
            if (!inputText.isNullOrBlank()) {
                updated = transcriptAccumulator.append(LiveSpeaker.USER, inputText)
            }
            if (!outputText.isNullOrBlank()) {
                updated = transcriptAccumulator.append(LiveSpeaker.MODEL, outputText)
            }
            if (_state.value.status == LiveSessionStatus.ACTIVE && updated !== _state.value.transcript) {
                _state.value = _state.value.copy(transcript = updated)
            }
        }
    }

    private fun startDurationTimer(generation: Long) {
        val job = scope.launch {
            while (isActive) {
                delay(1_000L)
                val disconnected = synchronized(lock) { sessionGeneration == generation && activeHandle?.transportClosed == true }
                if (disconnected) {
                    endSession(triggerReview = false, transportFailure = true)
                    return@launch
                }
                val reachedCap = synchronized(lock) {
                    if (sessionGeneration != generation || _state.value.status != LiveSessionStatus.ACTIVE) {
                        return@launch
                    }
                    val elapsed = computeElapsedSecondsLocked()
                    _state.value = _state.value.copy(
                        elapsedSeconds = clampLiveDurationSeconds(elapsed, maxDurationSeconds)
                    )
                    isLiveDurationCapReached(elapsed, maxDurationSeconds)
                }
                if (reachedCap) {
                    endSession(reachedDurationCap = true, triggerReview = true)
                    break
                }
            }
        }
        synchronized(lock) {
            if (sessionGeneration == generation) {
                timerJob = job
            } else {
                job.cancel()
            }
        }
    }

    private fun computeElapsedSecondsLocked(): Int {
        if (sessionStartedAtMillis < 0L) return _state.value.elapsedSeconds
        val deltaSec = ((clockMillis() - sessionStartedAtMillis) / 1_000L).toInt().coerceAtLeast(0)
        return maxOf(_state.value.elapsedSeconds, deltaSec)
    }

    fun endSession(
        reachedDurationCap: Boolean = false,
        triggerReview: Boolean = true,
        transportFailure: Boolean = false
    ) {
        val handleToClose: LiveSessionHandle?
        val wasActive: Boolean
        val scenario: DialogueScenario
        val settingsSnapshot: UserSettings
        val finalTranscript: List<LiveTranscriptEntry>
        val usageToRecord: TokenUsageResult?

        synchronized(lock) {
            val current = _state.value
            if (!current.isBusy) return

            wasActive = current.status == LiveSessionStatus.ACTIVE
            handleToClose = activeHandle
            activeHandle = null
            scenario = current.selectedScenario
            val modelUsed = current.connectedModelName ?: LIVE_MODEL
            settingsSnapshot = activeSettings ?: UserSettings()
            val finalElapsedSeconds = if (wasActive) {
                clampLiveDurationSeconds(
                    computeElapsedSecondsLocked().coerceAtLeast(1),
                    maxDurationSeconds
                )
            } else {
                0
            }
            finalTranscript = transcriptAccumulator.snapshot()

            sessionGeneration += 1L
            connectJob?.cancel()
            connectJob = null
            timerJob?.cancel()
            timerJob = null
            sessionStartedAtMillis = -1L

            if (!wasActive) {
                usageToRecord = null
                _state.value = current.copy(
                    status = LiveSessionStatus.IDLE,
                    statusDetailZh = null,
                    connectedModelName = null,
                    elapsedSeconds = 0,
                    endedByDurationCap = false,
                    errorMessage = null
                )
            } else {
                val usage = estimateLiveSessionUsage(
                    durationSeconds = finalElapsedSeconds,
                    modelName = modelUsed,
                    scenarioTitleZh = scenario.titleZh,
                    settings = settingsSnapshot,
                    labelPrefixZh = if (activeEngine == LiveEngine.GPT) "GPT Live 实时对话" else "实时对话",
                    zeroCost = activeEngine == LiveEngine.GPT
                )
                usageToRecord = usage
                val usageSummaryZh =
                    "估算用量：约 ${formatCompactTokens(usage.totalTokens)} tokens · ${settingsSnapshot.formatCost(usage.costUsd)}"
                val statusDetail = if (reachedDurationCap) {
                    "已达到 10 分钟单次时长上限，会话已自动结束"
                } else {
                    "会话已结束"
                }
                _state.value = current.copy(
                    status = if (transportFailure) LiveSessionStatus.ERROR else LiveSessionStatus.ENDED,
                    errorMessage = if (transportFailure) "实时连接已断开，可重新开始。" else null,
                    statusDetailZh = if (transportFailure) "连接中断" else statusDetail,
                    elapsedSeconds = finalElapsedSeconds,
                    endedByDurationCap = reachedDurationCap,
                    transcript = finalTranscript,
                    lastUsageSummaryZh = usageSummaryZh,
                    reviewState = LiveReviewState.Idle
                )
            }
        }

        if (handleToClose != null) {
            scope.launch(ioDispatcher + NonCancellable) {
                handleToClose.close()
            }
        }

        if (!wasActive) return

        usageToRecord?.let(recordUsage)

        if (triggerReview && activeEngine == LiveEngine.GPT) {
            synchronized(lock) {
                if (_state.value.status == LiveSessionStatus.ENDED) {
                    _state.value = _state.value.copy(
                        reviewState = LiveReviewState.Skipped("GPT Live 仅保留本次页面转写，未发送给 Gemini 复盘。")
                    )
                }
            }
        } else if (triggerReview) {
            launchPostSessionReview(
                scenario = scenario,
                transcript = finalTranscript,
                settings = settingsSnapshot
            )
        }
    }

    fun retryReview(settings: UserSettings) {
        val current = _state.value
        if (current.status != LiveSessionStatus.ENDED) return
        if (activeEngine != LiveEngine.GEMINI || current.reviewState !is LiveReviewState.Error) return
        launchPostSessionReview(
            scenario = current.selectedScenario,
            transcript = current.transcript,
            settings = settings
        )
    }

    private fun launchPostSessionReview(
        scenario: DialogueScenario,
        transcript: List<LiveTranscriptEntry>,
        settings: UserSettings
    ) {
        if (!hasReviewableUserTranscript(transcript)) {
            synchronized(lock) {
                _state.value = _state.value.copy(
                    reviewState = LiveReviewState.Skipped(
                        "本次会话未获取到你的语音转写，已跳过逐句复盘（通话与用量已正常记录）。"
                    )
                )
            }
            return
        }

        val reviewGeneration = synchronized(lock) {
            reviewJob?.cancel()
            _state.value = _state.value.copy(reviewState = LiveReviewState.Loading)
            sessionGeneration
        }

        val job = scope.launch {
            try {
                costCapGuard.requireWithinCap()
                val result = reviewTranscript(
                    scenario,
                    transcript,
                    settings.accentEnum,
                    settings
                )
                recordUsage(result.usage)
                synchronized(lock) {
                    if (sessionGeneration == reviewGeneration && _state.value.status == LiveSessionStatus.ENDED) {
                        _state.value = _state.value.copy(
                            reviewState = LiveReviewState.Ready(
                                summaryZh = result.summaryZh,
                                items = result.items
                            )
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                synchronized(lock) {
                    if (sessionGeneration == reviewGeneration && _state.value.status == LiveSessionStatus.ENDED) {
                        _state.value = _state.value.copy(
                            reviewState = LiveReviewState.Error("复盘超时，转写已保留，可重试复盘。")
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: MonthlyCostCapExceededException) {
                synchronized(lock) {
                    if (sessionGeneration == reviewGeneration && _state.value.status == LiveSessionStatus.ENDED) {
                        _state.value = _state.value.copy(
                            reviewState = LiveReviewState.Error(
                                "复盘未执行：${e.message ?: "月度费用已达上限"}（本次实时对话记录不受影响）"
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Live dialogue post-session review failed", e)
                onAiFailureSideEffects(e)
                synchronized(lock) {
                    if (sessionGeneration == reviewGeneration && _state.value.status == LiveSessionStatus.ENDED) {
                        val reason = e.localizedMessage?.trim().orEmpty().ifBlank { e.javaClass.simpleName }
                        _state.value = _state.value.copy(
                            reviewState = LiveReviewState.Error(
                                "复盘生成失败：$reason（本次实时对话记录不受影响）"
                            )
                        )
                    }
                }
            }
        }

        synchronized(lock) {
            if (sessionGeneration == reviewGeneration) {
                reviewJob = job
            } else {
                job.cancel()
            }
        }
    }

    fun stopIfActive(triggerReview: Boolean = false) {
        if (_state.value.isBusy) {
            endSession(reachedDurationCap = false, triggerReview = triggerReview)
        }
    }

    /** Called from ViewModel.onCleared() where viewModelScope is being cancelled. */
    fun release() {
        val handleToClose: LiveSessionHandle?
        val usageToRecord: TokenUsageResult?
        synchronized(lock) {
            val current = _state.value
            val wasActive = current.status == LiveSessionStatus.ACTIVE
            handleToClose = activeHandle
            activeHandle = null
            usageToRecord = if (wasActive) {
                val elapsed = clampLiveDurationSeconds(
                    computeElapsedSecondsLocked().coerceAtLeast(1),
                    maxDurationSeconds
                )
                estimateLiveSessionUsage(
                    durationSeconds = elapsed,
                    modelName = current.connectedModelName
                        ?: if (activeEngine == LiveEngine.GPT) GPT_LIVE_MODEL else LIVE_MODEL,
                    scenarioTitleZh = current.selectedScenario.titleZh,
                    settings = activeSettings ?: UserSettings(),
                    labelPrefixZh = if (activeEngine == LiveEngine.GPT) "GPT Live 实时对话" else "实时对话",
                    zeroCost = activeEngine == LiveEngine.GPT
                )
            } else {
                null
            }
            sessionGeneration += 1L
            connectJob?.cancel()
            connectJob = null
            timerJob?.cancel()
            timerJob = null
            reviewJob?.cancel()
            reviewJob = null
            sessionStartedAtMillis = -1L
        }

        usageToRecord?.let(recordUsage)
        if (handleToClose != null) {
            CoroutineScope(SupervisorJob() + ioDispatcher).launch {
                runCatching { handleToClose.close() }
            }
        }
    }
}
