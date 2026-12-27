package im.kaiye.vocalab.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import im.kaiye.vocalab.core.MonthlyCostCapExceededException
import im.kaiye.vocalab.data.ai.ApiKeyRequiredException
import im.kaiye.vocalab.data.ai.BilledAiResponseException
import im.kaiye.vocalab.data.ai.CfRelayTtsClient
import im.kaiye.vocalab.data.ai.CfRelayTtsException
import im.kaiye.vocalab.data.ai.GeminiAiService
import im.kaiye.vocalab.data.firestore.UsageLogRecorder
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.DailyPassage
import im.kaiye.vocalab.data.model.PassageSentence
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.TtsEngineMode
import im.kaiye.vocalab.data.model.UserSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong

private const val TAG = "DailyPassageController"
private const val KARAOKE_POLL_INTERVAL_MS = 16L

enum class DailyPassageLoopMode(val labelZh: String) {
    PASSAGE_ONCE("单次"),
    PASSAGE_LOOP("整段循环"),
    SENTENCE_LOOP("逐句循环")
}

enum class IntensiveListeningStep(
    val stepNumber: Int,
    val labelZh: String,
    val subtitleZh: String
) {
    BLIND_LISTEN(1, "盲听", "先隐藏文本，专注听大意与重音节奏"),
    TEXT_COMPARE(2, "对照", "逐词卡拉OK跟听，核对关键词组与译文"),
    SHADOW_READ(3, "跟读", "逐句或整段跟读录音，打磨语音语调"),
    RETELL_CHECKIN(4, "复述验收", "隐藏原文复述大意，完成后打卡记录");

    fun next(): IntensiveListeningStep? = entries.getOrNull(ordinal + 1)
    fun previous(): IntensiveListeningStep? = entries.getOrNull(ordinal - 1)
}

enum class DailyPassagePlaybackStatus {
    IDLE,
    LOADING,
    PLAYING,
    PAUSED,
    COMPLETED
}

data class DailyPassageUiState(
    val passage: DailyPassage? = null,
    val recommendedPassageId: String? = null,
    val step: IntensiveListeningStep = IntensiveListeningStep.BLIND_LISTEN,
    val status: DailyPassagePlaybackStatus = DailyPassagePlaybackStatus.IDLE,
    val speed: SpeechSpeed = SpeechSpeed.NORMAL,
    val loopMode: DailyPassageLoopMode = DailyPassageLoopMode.PASSAGE_LOOP,
    val currentSentenceIndex: Int = 0,
    val currentWordIndex: Int = -1,
    val sentenceProgress: Float = 0f,
    val passageProgress: Float = 0f,
    val completedPasses: Int = 0,
    val sessionPasses: Int = 0,
    val speedsUsed: Set<SpeechSpeed> = emptySet(),
    val showChineseTranslation: Boolean = true,
    val blindPeekText: Boolean = false,
    val retellPeekText: Boolean = false,
    val shadowSentenceOnly: Boolean = false,
    val comprehensionPercent: Int = 80,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val isPlaying: Boolean
        get() = status == DailyPassagePlaybackStatus.PLAYING || status == DailyPassagePlaybackStatus.LOADING

    val isPaused: Boolean
        get() = status == DailyPassagePlaybackStatus.PAUSED

    val totalSentences: Int
        get() = passage?.sentences?.size ?: 0

    val currentSentence: PassageSentence?
        get() = passage?.sentences?.getOrNull(currentSentenceIndex)

    val hasPreviousSentence: Boolean
        get() = totalSentences > 0 && currentSentenceIndex > 0

    val hasNextSentence: Boolean
        get() = totalSentences > 0 && currentSentenceIndex < totalSentences - 1
}

sealed interface ResolvedSentenceAudio {
    data class Pcm(
        val bytes: ByteArray,
        val mimeType: String
    ) : ResolvedSentenceAudio

    data class DeviceSpeech(
        val text: String,
        val accent: AccentType,
        val fallbackNotice: String? = null
    ) : ResolvedSentenceAudio

    data class TimedVisual(
        val text: String,
        val notice: String
    ) : ResolvedSentenceAudio
}

interface DailyPassageSpeechBackend {
    suspend fun resolveSentenceAudio(
        passageId: String,
        sentence: PassageSentence
    ): ResolvedSentenceAudio

    suspend fun playSentenceAudio(
        audio: ResolvedSentenceAudio,
        tokens: List<KaraokeWordToken>,
        speed: SpeechSpeed,
        onWordProgress: (wordIndex: Int, sentenceProgress: Float) -> Unit
    )

    fun stopActiveAudio()
}

fun dailyPassageSentenceCacheKey(
    passageId: String,
    sentenceIndex: Int,
    accentCode: String,
    englishText: String,
    engine: TtsEngineMode
): String {
    val normalizedEngine = engine.code.trim().uppercase(Locale.US)
    val normalizedAccent = accentCode.trim().uppercase(Locale.US)
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(englishText.trim().toByteArray(Charsets.UTF_8))
    val textHash = digest.take(8).joinToString("") { "%02x".format(it) }
    return "engine:$normalizedEngine|daily:$passageId:s$sentenceIndex|$normalizedAccent|$textHash"
}

class DailyPassagePlaybackCoordinator(
    private val scope: CoroutineScope,
    private val backend: DailyPassageSpeechBackend,
    private val onListeningSecondsElapsed: (Long) -> Unit = {},
    private val onPassagePassCompleted: (passageId: String, speed: SpeechSpeed) -> Unit = { _, _ -> },
    private val onSentenceChanged: (passageId: String, sentenceIndex: Int) -> Unit = { _, _ -> },
    private val sentenceGapMs: Long = 320L,
    private val loopGapMs: Long = 600L,
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() }
) {
    internal var focus: SpeechPlaybackFocus? = null
    private var focusToken: Any? = null

    private val _state = MutableStateFlow(DailyPassageUiState())
    val state: StateFlow<DailyPassageUiState> = _state.asStateFlow()

    private var playbackJob: Job? = null
    private var playSessionStartedAtMs: Long? = null

    fun selectPassage(
        passage: DailyPassage,
        recommendedPassageId: String? = _state.value.recommendedPassageId,
        persistedPasses: Int = 0,
        persistedSentenceIndex: Int = 0,
        persistedSpeeds: Set<SpeechSpeed> = emptySet(),
        resetStep: Boolean = true
    ) {
        val current = _state.value
        val samePassage = current.passage?.id == passage.id
        if (!samePassage) {
            stopInternal(clearStatus = true)
        }
        val safeSentence = persistedSentenceIndex.coerceIn(0, (passage.sentences.size - 1).coerceAtLeast(0))
        val initialProgress = if (passage.sentences.isEmpty()) {
            0f
        } else {
            safeSentence.toFloat() / passage.sentences.size.toFloat()
        }
        _state.update {
            it.copy(
                passage = passage,
                recommendedPassageId = recommendedPassageId ?: it.recommendedPassageId,
                step = if (resetStep && !samePassage) IntensiveListeningStep.BLIND_LISTEN else it.step,
                status = if (samePassage) it.status else DailyPassagePlaybackStatus.IDLE,
                currentSentenceIndex = if (samePassage) it.currentSentenceIndex else safeSentence,
                currentWordIndex = if (samePassage) it.currentWordIndex else -1,
                sentenceProgress = if (samePassage) it.sentenceProgress else 0f,
                passageProgress = if (samePassage) it.passageProgress else initialProgress,
                completedPasses = persistedPasses.coerceAtLeast(0),
                sessionPasses = if (samePassage) it.sessionPasses else 0,
                speedsUsed = persistedSpeeds,
                blindPeekText = if (samePassage) it.blindPeekText else false,
                retellPeekText = if (samePassage) it.retellPeekText else false,
                statusMessage = if (samePassage) it.statusMessage else null,
                errorMessage = null
            )
        }
    }

    fun setStep(step: IntensiveListeningStep) {
        _state.update {
            it.copy(
                step = step,
                blindPeekText = if (step == IntensiveListeningStep.BLIND_LISTEN) it.blindPeekText else false,
                retellPeekText = if (step == IntensiveListeningStep.RETELL_CHECKIN) it.retellPeekText else false,
                errorMessage = null
            )
        }
    }

    fun nextStep() {
        val next = _state.value.step.next() ?: return
        setStep(next)
    }

    fun toggleChineseTranslation() {
        _state.update { it.copy(showChineseTranslation = !it.showChineseTranslation) }
    }

    fun toggleBlindPeekText() {
        _state.update { it.copy(blindPeekText = !it.blindPeekText) }
    }

    fun toggleRetellPeekText() {
        _state.update { it.copy(retellPeekText = !it.retellPeekText) }
    }

    fun setShadowSentenceOnly(sentenceOnly: Boolean) {
        _state.update { it.copy(shadowSentenceOnly = sentenceOnly) }
        if (sentenceOnly) {
            setLoopMode(DailyPassageLoopMode.SENTENCE_LOOP)
        }
    }

    fun setComprehensionPercent(percent: Int) {
        _state.update { it.copy(comprehensionPercent = percent.coerceIn(0, 100)) }
    }

    fun setSpeed(speed: SpeechSpeed) {
        val prev = _state.value
        if (prev.speed == speed) return
        _state.update {
            it.copy(
                speed = speed,
                speedsUsed = it.speedsUsed + speed
            )
        }
        // A new pause plan needs a new timeline. Loading already reads the latest speed.
        if (prev.status == DailyPassagePlaybackStatus.PLAYING) {
            seekToSentence(prev.currentSentenceIndex, autoPlay = true)
        }
    }

    fun setLoopMode(mode: DailyPassageLoopMode) {
        _state.update { it.copy(loopMode = mode) }
    }

    fun toggleSentenceLoop() {
        val next = if (_state.value.loopMode == DailyPassageLoopMode.SENTENCE_LOOP) {
            DailyPassageLoopMode.PASSAGE_LOOP
        } else {
            DailyPassageLoopMode.SENTENCE_LOOP
        }
        setLoopMode(next)
    }

    fun togglePassageLoop() {
        val next = if (_state.value.loopMode == DailyPassageLoopMode.PASSAGE_LOOP) {
            DailyPassageLoopMode.PASSAGE_ONCE
        } else {
            DailyPassageLoopMode.PASSAGE_LOOP
        }
        setLoopMode(next)
    }

    fun play() {
        val current = _state.value
        val passage = current.passage ?: return
        if (passage.sentences.isEmpty()) return
        if (current.isPlaying && playbackJob?.isActive == true) return

        focus?.let { playbackFocus ->
            focusToken = playbackFocus.acquire(::pause)
            if (focusToken == null) {
                _state.update { it.copy(errorMessage = "无法获得音频焦点，请稍后重试。") }
                return
            }
        }

        val startIndex = if (current.status == DailyPassagePlaybackStatus.COMPLETED) {
            0
        } else {
            current.currentSentenceIndex.coerceIn(0, passage.sentences.lastIndex)
        }
        _state.update {
            it.copy(
                currentSentenceIndex = startIndex,
                status = DailyPassagePlaybackStatus.PLAYING,
                speedsUsed = it.speedsUsed + it.speed,
                statusMessage = null,
                errorMessage = null
            )
        }
        markListeningClockStart()
        launchPlaybackLoop()
    }

    fun pause() {
        val current = _state.value
        if (!current.isPlaying) return
        releaseFocus()
        flushListeningClock()
        cancelPlaybackJobOnly()
        _state.update {
            it.copy(status = DailyPassagePlaybackStatus.PAUSED)
        }
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else play()
    }

    fun stop() {
        stopInternal(clearStatus = false)
    }

    fun seekToSentence(index: Int, autoPlay: Boolean = true) {
        val current = _state.value
        val passage = current.passage ?: return
        if (passage.sentences.isEmpty()) return
        val target = index.coerceIn(0, passage.sentences.lastIndex)
        val shouldPlay = autoPlay || current.isPlaying
        cancelPlaybackJobOnly()
        _state.update {
            it.copy(
                currentSentenceIndex = target,
                currentWordIndex = 0,
                sentenceProgress = 0f,
                passageProgress = target.toFloat() / passage.sentences.size.toFloat(),
                status = if (shouldPlay) DailyPassagePlaybackStatus.PLAYING else DailyPassagePlaybackStatus.PAUSED,
                errorMessage = null
            )
        }
        onSentenceChanged(passage.id, target)
        if (shouldPlay) {
            if (focusToken == null) {
                focus?.let { playbackFocus ->
                    focusToken = playbackFocus.acquire(::pause)
                    if (focusToken == null) {
                        _state.update {
                            it.copy(
                                status = DailyPassagePlaybackStatus.PAUSED,
                                errorMessage = "无法获得音频焦点，请稍后重试。"
                            )
                        }
                        return
                    }
                }
            }
            markListeningClockStart()
            launchPlaybackLoop()
        }
    }

    fun nextSentence() {
        val current = _state.value
        if (!current.hasNextSentence) return
        seekToSentence(current.currentSentenceIndex + 1, autoPlay = current.isPlaying)
    }

    fun previousSentence() {
        val current = _state.value
        val target = (current.currentSentenceIndex - 1).coerceAtLeast(0)
        seekToSentence(target, autoPlay = current.isPlaying)
    }

    fun restartPassage(autoPlay: Boolean = true) {
        seekToSentence(0, autoPlay = autoPlay)
    }

    private fun launchPlaybackLoop() {
        playbackJob?.cancel()
        playbackJob = scope.launch {
            try {
                while (isActive) {
                    val snapshot = _state.value
                    val passage = snapshot.passage ?: break
                    if (!snapshot.isPlaying) break
                    val sentenceIndex = snapshot.currentSentenceIndex.coerceIn(0, passage.sentences.lastIndex)
                    val sentence = passage.sentences[sentenceIndex]
                    val tokens = tokenizeSentenceWords(sentence.english.trim())

                    _state.update {
                        it.copy(
                            status = DailyPassagePlaybackStatus.LOADING,
                            currentSentenceIndex = sentenceIndex,
                            currentWordIndex = if (tokens.isNotEmpty()) 0 else -1,
                            sentenceProgress = 0f,
                            passageProgress = computePassageProgress(
                                sentenceIndex = sentenceIndex,
                                sentenceProgress = 0f,
                                totalSentences = passage.sentences.size
                            )
                        )
                    }
                    onSentenceChanged(passage.id, sentenceIndex)

                    val resolved = try {
                        backend.resolveSentenceAudio(passage.id, sentence)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: MonthlyCostCapExceededException) {
                        pauseWithMessage(e.message ?: "本月额度已达上限，请调整后继续。")
                        return@launch
                    } catch (e: Exception) {
                        Log.w(TAG, "Sentence TTS resolve failed for ${passage.id}#${sentence.index}", e)
                        pauseWithMessage(e.localizedMessage?.takeIf { it.isNotBlank() } ?: "语音加载失败，请重试。")
                        return@launch
                    }

                    if (!isActive) break
                    val fallbackNotice = when (resolved) {
                        is ResolvedSentenceAudio.DeviceSpeech -> resolved.fallbackNotice
                        is ResolvedSentenceAudio.TimedVisual -> resolved.notice
                        is ResolvedSentenceAudio.Pcm -> null
                    }
                    _state.update {
                        it.copy(
                            status = DailyPassagePlaybackStatus.PLAYING,
                            statusMessage = fallbackNotice ?: it.statusMessage
                        )
                    }

                    val playback = currentCoroutineContext()
                    try {
                        backend.playSentenceAudio(
                            audio = resolved,
                            tokens = tokens,
                            speed = _state.value.speed,
                            onWordProgress = { wordIndex, sentProg ->
                                val clampedProg = sentProg.coerceIn(0f, 1f)
                                _state.update { cur ->
                                    if (!playback.isActive || cur.passage?.id != passage.id || cur.currentSentenceIndex != sentenceIndex) {
                                        cur
                                    } else {
                                        cur.copy(
                                            currentWordIndex = wordIndex,
                                            sentenceProgress = clampedProg,
                                            passageProgress = computePassageProgress(
                                                sentenceIndex = sentenceIndex,
                                                sentenceProgress = clampedProg,
                                                totalSentences = passage.sentences.size
                                            )
                                        )
                                    }
                                }
                            }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (!isActive) break
                        Log.w(TAG, "Sentence playback error", e)
                        pauseWithMessage("播放失败：${e.localizedMessage ?: "请稍后重试"}")
                        return@launch
                    }

                    if (!isActive) break
                    flushListeningClock(keepRunning = true)

                    val latestState = _state.value
                    when (latestState.loopMode) {
                        DailyPassageLoopMode.SENTENCE_LOOP -> {
                            if (loopGapMs > 0L) delayFn(loopGapMs)
                            // Stay on same sentenceIndex
                        }

                        DailyPassageLoopMode.PASSAGE_LOOP,
                        DailyPassageLoopMode.PASSAGE_ONCE -> {
                            if (sentenceIndex < passage.sentences.lastIndex) {
                                val gap = if (latestState.speed == SpeechSpeed.SLOW) SPEECH_GAP_MS else sentenceGapMs
                                if (gap > 0L) delayFn(gap)
                                if (!isActive) break
                                _state.update {
                                    it.copy(
                                        currentSentenceIndex = sentenceIndex + 1,
                                        currentWordIndex = 0,
                                        sentenceProgress = 0f,
                                        passageProgress = computePassageProgress(
                                            sentenceIndex = sentenceIndex + 1,
                                            sentenceProgress = 0f,
                                            totalSentences = passage.sentences.size
                                        )
                                    )
                                }
                            } else {
                                // Completed a full passage pass!
                                val completedSpeed = _state.value.speed
                                val newPasses = _state.value.completedPasses + 1
                                val newSessionPasses = _state.value.sessionPasses + 1
                                onPassagePassCompleted(passage.id, completedSpeed)
                                if (_state.value.loopMode == DailyPassageLoopMode.PASSAGE_LOOP) {
                                    _state.update {
                                        it.copy(
                                            completedPasses = newPasses,
                                            sessionPasses = newSessionPasses,
                                            speedsUsed = it.speedsUsed + completedSpeed,
                                            statusMessage = "已完成第 $newPasses 遍精听（${completedSpeed.label}），继续循环"
                                        )
                                    }
                                    if (loopGapMs > 0L) delayFn(loopGapMs)
                                    _state.update {
                                        it.copy(
                                            currentSentenceIndex = 0,
                                            currentWordIndex = 0,
                                            sentenceProgress = 0f,
                                            passageProgress = 0f
                                        )
                                    }
                                } else {
                                    flushListeningClock()
                                    releaseFocus()
                                    _state.update {
                                        it.copy(
                                            completedPasses = newPasses,
                                            sessionPasses = newSessionPasses,
                                            speedsUsed = it.speedsUsed + completedSpeed,
                                            status = DailyPassagePlaybackStatus.COMPLETED,
                                            sentenceProgress = 1f,
                                            passageProgress = 1f,
                                            statusMessage = "已完成第 $newPasses 遍精听（${completedSpeed.label}）"
                                        )
                                    }
                                    return@launch
                                }
                            }
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Expected on pause / seek / stop
            }
        }
    }

    private fun pauseWithMessage(message: String) {
        flushListeningClock()
        releaseFocus()
        backend.stopActiveAudio()
        _state.update {
            it.copy(
                status = DailyPassagePlaybackStatus.PAUSED,
                errorMessage = message
            )
        }
    }

    private fun stopInternal(clearStatus: Boolean) {
        flushListeningClock()
        releaseFocus()
        cancelPlaybackJobOnly()
        _state.update {
            it.copy(
                status = DailyPassagePlaybackStatus.IDLE,
                currentWordIndex = -1,
                sentenceProgress = 0f,
                statusMessage = if (clearStatus) null else it.statusMessage,
                errorMessage = null
            )
        }
    }

    private fun cancelPlaybackJobOnly() {
        playbackJob?.cancel()
        playbackJob = null
        backend.stopActiveAudio()
    }

    private fun releaseFocus() {
        focusToken?.let { focus?.release(it) }
        focusToken = null
    }

    private fun markListeningClockStart() {
        if (playSessionStartedAtMs == null) {
            playSessionStartedAtMs = elapsedRealtimeMs()
        }
    }

    private fun flushListeningClock(keepRunning: Boolean = false) {
        val started = playSessionStartedAtMs ?: return
        val now = elapsedRealtimeMs()
        val deltaSec = ((now - started) / 1000L).coerceAtLeast(0L)
        if (deltaSec > 0L) {
            onListeningSecondsElapsed(deltaSec)
            playSessionStartedAtMs = if (keepRunning) started + deltaSec * 1000L else null
        } else if (!keepRunning) {
            playSessionStartedAtMs = null
        }
    }

    private fun computePassageProgress(
        sentenceIndex: Int,
        sentenceProgress: Float,
        totalSentences: Int
    ): Float {
        if (totalSentences <= 0) return 0f
        return ((sentenceIndex + sentenceProgress.coerceIn(0f, 1f)) / totalSentences.toFloat())
            .coerceIn(0f, 1f)
    }
}

class AndroidDailyPassageSpeechBackend(
    context: Context,
    private val ttsCache: TtsAudioCache,
    private val aiService: GeminiAiService,
    private val usageLogRecorder: UsageLogRecorder,
    private val usageScope: CoroutineScope,
    private val cfRelayTtsClient: CfRelayTtsClient = CfRelayTtsClient()
) : DailyPassageSpeechBackend {

    private val appContext = context.applicationContext

    @Volatile
    private var currentSettings: UserSettings = UserSettings()

    private val pcmPlayer = PcmSpeechPlayer()

    @Volatile
    private var activeMediaPlayer: MediaPlayer? = null

    @Volatile
    private var activeMediaPlayerCompletion: CompletableDeferred<Boolean>? = null

    private var deviceTts: TextToSpeech? = null

    @Volatile
    private var deviceTtsReady = false

    @Volatile
    private var deviceTtsInitStarted = false

    @Volatile
    private var deviceTtsInitCompleted = false

    private val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val startedUtterances = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val rangeListeners = ConcurrentHashMap<String, (Int, Int) -> Unit>()

    fun updateSettings(settings: UserSettings) {
        currentSettings = settings
    }

    override suspend fun resolveSentenceAudio(
        passageId: String,
        sentence: PassageSentence
    ): ResolvedSentenceAudio {
        val settings = currentSettings
        val accent = settings.accentEnum
        val engine = settings.ttsEngineEnum
        val text = sentence.english.trim()

        if (engine == TtsEngineMode.DEVICE_TTS) {
            return resolveDeviceOrVisual(text, accent, fallbackNotice = null)
        }

        val cacheKey = dailyPassageSentenceCacheKey(
            passageId = passageId,
            sentenceIndex = sentence.index,
            accentCode = accent.code,
            englishText = text,
            engine = engine
        )
        ttsCache.get(cacheKey)?.let { cached ->
            return ResolvedSentenceAudio.Pcm(cached.bytes, cached.mimeType)
        }

        if (engine == TtsEngineMode.CF_RELAY) {
            return try {
                val audio = cfRelayTtsClient.synthesizeSpeech(text, accent)
                if (audio.audioBytes.isEmpty()) {
                    throw CfRelayTtsException("CF 中转 TTS 返回空音频")
                }
                ttsCache.put(cacheKey, audio.audioBytes, audio.mimeType)
                ResolvedSentenceAudio.Pcm(audio.audioBytes, audio.mimeType)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "CF Relay TTS unavailable for daily passage, falling back to device TTS", e)
                resolveDeviceOrVisual(
                    text = text,
                    accent = accent,
                    fallbackNotice = "云端语音暂不可用，已自动切换本地朗读"
                )
            }
        }

        return try {
            val synthesized = try {
                aiService.synthesizeSpeech(
                    text = text,
                    accent = accent,
                    label = "每日精听 · $passageId",
                    settings = settings,
                    onAudioChunk = null
                )
            } catch (e: BilledAiResponseException) {
                recordUsage(e.usage)
                throw e
            }
            if (synthesized.audioBytes.isEmpty()) {
                throw IllegalStateException("TTS 返回空音频")
            }
            ttsCache.put(cacheKey, synthesized.audioBytes, synthesized.mimeType)
            recordUsage(synthesized.usage)
            ResolvedSentenceAudio.Pcm(synthesized.audioBytes, synthesized.mimeType)
        } catch (e: CancellationException) {
            throw e
        } catch (e: MonthlyCostCapExceededException) {
            throw e
        } catch (e: ApiKeyRequiredException) {
            resolveDeviceOrVisual(
                text = text,
                accent = accent,
                fallbackNotice = "未配置云端 API Key，已使用本地朗读"
            )
        } catch (e: Exception) {
            Log.w(TAG, "Gemini TTS failed for daily passage, falling back to device TTS", e)
            resolveDeviceOrVisual(
                text = text,
                accent = accent,
                fallbackNotice = "云端语音暂不可用，已切换本地朗读"
            )
        }
    }

    private suspend fun resolveDeviceOrVisual(
        text: String,
        accent: AccentType,
        fallbackNotice: String?
    ): ResolvedSentenceAudio {
        val ready = ensureDeviceTtsReady()
        return if (ready) {
            ResolvedSentenceAudio.DeviceSpeech(
                text = text,
                accent = accent,
                fallbackNotice = fallbackNotice
            )
        } else {
            ResolvedSentenceAudio.TimedVisual(
                text = text,
                notice = "当前设备暂无可用语音包，已启用同步卡拉OK默读节奏"
            )
        }
    }

    override suspend fun playSentenceAudio(
        audio: ResolvedSentenceAudio,
        tokens: List<KaraokeWordToken>,
        speed: SpeechSpeed,
        onWordProgress: (wordIndex: Int, sentenceProgress: Float) -> Unit
    ) {
        when (audio) {
            is ResolvedSentenceAudio.Pcm -> {
                if (speed == SpeechSpeed.NORMAL && isCompressedAudio(audio.bytes, audio.mimeType)) {
                    playCompressedWithKaraoke(audio.bytes, tokens, onWordProgress)
                } else {
                    pcmPlayer.play(audio.bytes, audio.mimeType, tokens, speed, onWordProgress = onWordProgress)
                }
            }
            is ResolvedSentenceAudio.DeviceSpeech ->
                playSpeechGroups(audio.text, speed, onProgress = onWordProgress) { part, words, report ->
                    playDeviceTtsWithKaraoke(part, audio.accent, words, speed, report)
                }
            is ResolvedSentenceAudio.TimedVisual ->
                playSpeechGroups(audio.text, speed, onProgress = onWordProgress) { _, words, report ->
                    playTimedVisualKaraoke(words, speed, report)
                }
        }
    }

    override fun stopActiveAudio() {
        pcmPlayer.stop()
        try {
            activeMediaPlayerCompletion?.complete(false)
            activeMediaPlayerCompletion = null
            activeMediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            activeMediaPlayer?.release()
        } catch (_: Exception) {
        }
        activeMediaPlayer = null
        try {
            deviceTts?.stop()
        } catch (_: Exception) {
        }
        for ((_, deferred) in pendingUtterances) {
            deferred.complete(false)
        }
        pendingUtterances.clear()
        for ((_, started) in startedUtterances) {
            started.complete(false)
        }
        startedUtterances.clear()
        rangeListeners.clear()
    }

    private suspend fun playCompressedWithKaraoke(
        audioBytes: ByteArray,
        tokens: List<KaraokeWordToken>,
        onWordProgress: (wordIndex: Int, sentenceProgress: Float) -> Unit
    ) = withContext(Dispatchers.IO) {
        val completion = CompletableDeferred<Boolean>()
        var mediaPlayer: MediaPlayer? = null
        var tempFile: File? = null
        var progressJob: Job? = null
        try {
            // Seekable temp file prevents MediaPlayer.prepare() "Prepare failed.: status=0x1".
            val cacheFile = File.createTempFile("vocalab_daily_", ".audio", appContext.cacheDir)
            cacheFile.writeBytes(audioBytes)
            tempFile = cacheFile

            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(cacheFile.absolutePath)
                setOnCompletionListener { completion.complete(true) }
                setOnErrorListener { _, what, extra ->
                    Log.w(TAG, "DailyPassage MediaPlayer error what=$what extra=$extra")
                    completion.complete(false)
                    true
                }
                prepare()
            }
            mediaPlayer = mp
            val baseDurationMs = mp.duration.toLong()
                .takeIf { it > 0L }
                ?: estimateSentenceDurationMs(tokens, 1.0f)
            val timings = buildWordTimings(tokens, baseDurationMs)

            withContext(Dispatchers.Main.immediate) {
                activeMediaPlayer = mp
                activeMediaPlayerCompletion = completion

                if (!mp.isPlaying) {
                    mp.start()
                }
            }

            progressJob = launch {
                while (isActive && !completion.isCompleted) {
                    val posMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                        .coerceIn(0L, baseDurationMs)
                    val wordIdx = resolveActiveWordIndex(timings, posMs)
                    val progress = (posMs.toFloat() / baseDurationMs.toFloat()).coerceIn(0f, 1f)
                    onWordProgress(wordIdx, progress)
                    delay(KARAOKE_POLL_INTERVAL_MS)
                }
            }

            val ok = completion.await()
            if (!ok && currentCoroutineContext().isActive) {
                throw IllegalStateException("音频解码异常")
            }
            if (currentCoroutineContext().isActive) {
                onWordProgress(tokens.lastIndex, 1f)
            }
        } finally {
            progressJob?.cancel()
            if (activeMediaPlayerCompletion === completion) {
                activeMediaPlayerCompletion = null
            }
            try {
                mediaPlayer?.stop()
            } catch (_: Exception) {
            }
            try {
                mediaPlayer?.release()
            } catch (_: Exception) {
            }
            if (activeMediaPlayer === mediaPlayer) {
                activeMediaPlayer = null
            }
            runCatching { tempFile?.delete() }
        }
    }

    private suspend fun playDeviceTtsWithKaraoke(
        text: String,
        accent: AccentType,
        tokens: List<KaraokeWordToken>,
        speed: SpeechSpeed,
        onWordProgress: (wordIndex: Int, sentenceProgress: Float) -> Unit
    ) {
        val engine = deviceTts
        val locale = if (accent == AccentType.UK) Locale.UK else Locale.US
        val langAvailable = if (engine != null && deviceTtsReady) {
            runCatching { engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE }
                .getOrDefault(false)
        } else {
            false
        }
        if (engine == null || !deviceTtsReady || !langAvailable) {
            playTimedVisualKaraoke(tokens, speed, onWordProgress)
            return
        }

        val utteranceId = "daily_${UUID.randomUUID()}"
        val deferred = CompletableDeferred<Boolean>()
        val started = CompletableDeferred<Boolean>()
        pendingUtterances[utteranceId] = deferred
        startedUtterances[utteranceId] = started

        val baseDurationMs = estimateSentenceDurationMs(tokens, 1.0f).coerceAtLeast(500L)
        val timings = buildWordTimings(tokens, baseDurationMs)
        val receivedEngineRange = java.util.concurrent.atomic.AtomicBoolean()

        rangeListeners[utteranceId] = { startChar, endChar ->
            val mappedIdx = resolveWordIndexForCharRange(tokens, startChar, endChar)
            if (mappedIdx != null) {
                receivedEngineRange.set(true)
                val prog = mappedIdx.toFloat() / tokens.size
                onWordProgress(mappedIdx, prog)
            }
        }

        val initialSpeed = speed.rate
        engine.language = locale
        engine.setSpeechRate(initialSpeed)
        val speakResult = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (speakResult == TextToSpeech.ERROR) {
            pendingUtterances.remove(utteranceId)
            startedUtterances.remove(utteranceId)
            rangeListeners.remove(utteranceId)
            playTimedVisualKaraoke(tokens, speed, onWordProgress)
            return
        }

        try {
            val didStart = withTimeoutOrNull(1_500L) { started.await() } == true
            if (!didStart) {
                // Device TTS engine accepted speak() but never started audio output; switch cleanly to timed karaoke.
                runCatching { engine.stop() }
                pendingUtterances.remove(utteranceId)
                startedUtterances.remove(utteranceId)
                rangeListeners.remove(utteranceId)
                playTimedVisualKaraoke(tokens, speed, onWordProgress)
                return
            }

            val maxUtteranceWaitMs = ((baseDurationMs / initialSpeed) * 2.4f).roundToLong()
                .coerceIn(5_000L, 30_000L)
            val completed = kotlinx.coroutines.coroutineScope {
                val fallbackJob = launch(Dispatchers.Default) {
                    var lastWallMs = SystemClock.elapsedRealtime()
                    var mediaMs = 0.0
                    while (isActive && !deferred.isCompleted) {
                        val now = SystemClock.elapsedRealtime()
                        val dt = (now - lastWallMs).coerceIn(0L, 120L)
                        lastWallMs = now
                        mediaMs += dt * speed.rate
                        if (!receivedEngineRange.get()) {
                            val clamped = mediaMs.roundToLong().coerceIn(0L, baseDurationMs)
                            val wordIdx = resolveActiveWordIndex(timings, clamped)
                            val prog = (clamped.toFloat() / baseDurationMs.toFloat()).coerceIn(0f, 1f)
                            onWordProgress(wordIdx, prog)
                        }
                        delay(KARAOKE_POLL_INTERVAL_MS)
                    }
                }
                try {
                    withTimeoutOrNull(maxUtteranceWaitMs) { deferred.await() } ?: false
                } finally {
                    fallbackJob.cancel()
                }
            }
            if (!completed && currentCoroutineContext().isActive) runCatching { engine.stop() }
            if (currentCoroutineContext().isActive) onWordProgress(tokens.lastIndex, 1f)
        } finally {
            pendingUtterances.remove(utteranceId)
            startedUtterances.remove(utteranceId)
            rangeListeners.remove(utteranceId)
        }
    }

    private suspend fun playTimedVisualKaraoke(
        tokens: List<KaraokeWordToken>,
        speed: SpeechSpeed,
        onWordProgress: (wordIndex: Int, sentenceProgress: Float) -> Unit
    ) {
        if (tokens.isEmpty()) return
        val baseDurationMs = estimateSentenceDurationMs(tokens, 1.0f).coerceAtLeast(600L)
        val timings = buildWordTimings(tokens, baseDurationMs)
        var lastWallMs = SystemClock.elapsedRealtime()
        var mediaMs = 0.0
        while (currentCoroutineContext().isActive && mediaMs < baseDurationMs) {
            val now = SystemClock.elapsedRealtime()
            val dt = (now - lastWallMs).coerceIn(0L, 120L)
            lastWallMs = now
            mediaMs += dt * speed.rate
            val clamped = mediaMs.roundToLong().coerceIn(0L, baseDurationMs)
            val wordIdx = resolveActiveWordIndex(timings, clamped)
            val prog = (clamped.toFloat() / baseDurationMs.toFloat()).coerceIn(0f, 1f)
            onWordProgress(wordIdx, prog)
            delay(KARAOKE_POLL_INTERVAL_MS)
        }
        if (currentCoroutineContext().isActive) {
            onWordProgress(tokens.lastIndex, 1f)
        }
    }

    private suspend fun ensureDeviceTtsReady(): Boolean {
        if (!deviceTtsInitStarted) {
            synchronized(this) {
                if (!deviceTtsInitStarted) {
                    deviceTtsInitStarted = true
                    deviceTts = TextToSpeech(appContext) { status ->
                        deviceTtsReady = status == TextToSpeech.SUCCESS
                        deviceTtsInitCompleted = true
                        deviceTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                utteranceId?.let { startedUtterances.remove(it)?.complete(true) }
                            }
                            override fun onDone(utteranceId: String?) {
                                utteranceId?.let {
                                    startedUtterances.remove(it)?.complete(true)
                                    pendingUtterances.remove(it)?.complete(true)
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                utteranceId?.let {
                                    startedUtterances.remove(it)?.complete(false)
                                    pendingUtterances.remove(it)?.complete(false)
                                }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                utteranceId?.let {
                                    startedUtterances.remove(it)?.complete(false)
                                    pendingUtterances.remove(it)?.complete(false)
                                }
                            }

                            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                                utteranceId?.let {
                                    startedUtterances.remove(it)?.complete(false)
                                    pendingUtterances.remove(it)?.complete(false)
                                }
                            }

                            override fun onRangeStart(
                                utteranceId: String?,
                                start: Int,
                                end: Int,
                                frame: Int
                            ) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && utteranceId != null) {
                                    rangeListeners[utteranceId]?.invoke(start, end)
                                }
                            }
                        })
                    }
                }
            }
        }
        var waitMs = 0L
        while (!deviceTtsInitCompleted && waitMs < 1_200L) {
            delay(50L)
            waitMs += 50L
        }
        return deviceTtsReady && deviceTts != null
    }

    private fun recordUsage(usage: TokenUsageResult) {
        val pending = usageLogRecorder.reserve(usage)
        usageScope.launch {
            if (!usageLogRecorder.persist(pending)) {
                Log.w(TAG, "Failed saving Daily Passage TTS usage log; kept for retry")
            }
        }
    }


}
