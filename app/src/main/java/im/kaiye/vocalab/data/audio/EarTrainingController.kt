package im.kaiye.vocalab.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import im.kaiye.vocalab.core.ApiKeyStoreRuntime
import im.kaiye.vocalab.core.EarTrainingStore
import im.kaiye.vocalab.core.ImportedPhraseRuntime
import im.kaiye.vocalab.core.MonthlyCostCapExceededException
import im.kaiye.vocalab.core.MonthlyCostCapRuntime
import im.kaiye.vocalab.core.ServiceProfileRuntime
import im.kaiye.vocalab.core.ServiceProfileType
import im.kaiye.vocalab.core.mergePhrases
import im.kaiye.vocalab.data.ai.BilledAiResponseException
import im.kaiye.vocalab.data.ai.CfRelayTtsClient
import im.kaiye.vocalab.data.ai.CfRelayTtsException
import im.kaiye.vocalab.data.ai.DirectGeminiRestClient
import im.kaiye.vocalab.data.ai.GeminiAiService
import im.kaiye.vocalab.data.firestore.UsageLogRecorder
import im.kaiye.vocalab.data.firestore.UsageLogRuntime
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.CurriculumCatalog
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.TtsEngineMode
import im.kaiye.vocalab.data.model.UserSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

private const val TAG = "EarTrainingController"
internal const val DEFAULT_CHECKPOINT_THROTTLE_MS = 1_500L

sealed interface ResolvedPhraseAudio {
    data class Pcm(val bytes: ByteArray, val mimeType: String) : ResolvedPhraseAudio
    data class DeviceSpeech(val text: String, val accent: AccentType) : ResolvedPhraseAudio
}

interface EarTrainingSpeechBackend {
    suspend fun resolvePhraseAudio(phrase: PracticePhrase): ResolvedPhraseAudio
    suspend fun playResolvedAudio(audio: ResolvedPhraseAudio, speed: Float)
    fun stopActiveAudio()
    fun clearSessionCache()
}

class EarTrainingPlaybackCoordinator(
    private val scope: CoroutineScope,
    private val backend: EarTrainingSpeechBackend,
    private val phraseProvider: () -> List<PracticePhrase>,
    private val onListeningSecondsElapsed: (Long) -> Unit,
    private val rhythm: EarTrainingRhythmConfig = EarTrainingRhythmConfig(),
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val random: Random = Random.Default,
    private val checkpointStorage: EarTrainingCheckpointStorage = NoOpEarTrainingCheckpointStorage,
    private val checkpointThrottleMs: Long = DEFAULT_CHECKPOINT_THROTTLE_MS,
    private val checkpointDelayFn: suspend (Long) -> Unit = { delay(it) }
) {
    internal var focus: SpeechPlaybackFocus? = null
    private var focusToken: Any? = null
    private fun releaseFocus() {
        focusToken?.let { focus?.release(it) }
        focusToken = null
    }
    private val _state = MutableStateFlow(EarTrainingState())
    val state: StateFlow<EarTrainingState> = _state.asStateFlow()

    @Volatile
    var onSessionEnded: (() -> Unit)? = null

    private var playbackJob: Job? = null
    private var playSessionStartedAtMs: Long? = null
    private var checkpointFlushJob: Job? = null
    private var pendingCheckpoint: EarTrainingCheckpoint? = null
    private var lastPersistedCheckpoint: EarTrainingCheckpoint? = null
    private var lastCheckpointPersistAtMs: Long? = null

    fun ensurePlaylistLoaded() {
        val current = _state.value
        val available = phraseProvider()
        if (current.playlist.isEmpty() && available.isNotEmpty()) {
            val saved = checkpointStorage.loadCheckpoint()
            if (saved != null) {
                when (val restored = resolveEarTrainingCheckpoint(saved, available, random)) {
                    is CheckpointRestoreResult.Valid -> {
                        lastPersistedCheckpoint = saved
                        _state.value = current.copy(
                            category = restored.category,
                            shuffleEnabled = restored.shuffleEnabled,
                            playlist = restored.playlist,
                            currentIndex = restored.currentIndex,
                            hasResumableCheckpoint = true
                        )
                        return
                    }
                    CheckpointRestoreResult.Invalid -> {
                        clearCheckpointInternal()
                    }
                }
            }
            val playlist = buildEarTrainingPlaylist(
                allPhrases = available,
                category = current.category,
                shuffle = current.shuffleEnabled,
                random = random
            )
            _state.value = current.copy(
                playlist = playlist,
                currentIndex = 0,
                hasResumableCheckpoint = false
            )
        }
    }

    /**
     * Restores a valid persisted checkpoint when entering the Ear Training tab while idle
     * (e.g., after a previous stop or process restart). Never interrupts active playback or pause.
     */
    fun restoreCheckpointIfIdle() {
        val current = _state.value
        if (current.isActive || current.hasResumableCheckpoint || pendingCheckpoint != null) return
        val available = phraseProvider()
        if (available.isEmpty()) return
        val saved = checkpointStorage.loadCheckpoint() ?: return
        when (val restored = resolveEarTrainingCheckpoint(saved, available, random)) {
            is CheckpointRestoreResult.Valid -> {
                lastPersistedCheckpoint = saved
                _state.value = current.copy(
                    category = restored.category,
                    shuffleEnabled = restored.shuffleEnabled,
                    playlist = restored.playlist,
                    currentIndex = restored.currentIndex,
                    status = EarTrainingPlaybackStatus.IDLE,
                    phase = EarTrainingPhase.IDLE,
                    statusMessage = null,
                    hasResumableCheckpoint = true
                )
            }
            CheckpointRestoreResult.Invalid -> {
                clearCheckpointInternal()
                val fallback = buildEarTrainingPlaylist(
                    allPhrases = available,
                    category = current.category,
                    shuffle = current.shuffleEnabled,
                    random = random
                )
                _state.value = current.copy(
                    playlist = fallback,
                    currentIndex = 0,
                    status = EarTrainingPlaybackStatus.IDLE,
                    phase = EarTrainingPhase.IDLE,
                    hasResumableCheckpoint = false
                )
            }
        }
    }

    /**
     * Reconciles playlist and persisted checkpoint when the merged phrase catalog changes
     * (e.g. after importing or deleting user phrases). Preserves valid checkpoints and
     * active playback when the current phrase still exists.
     */
    fun onPhraseCatalogChanged() {
        val current = _state.value
        val available = phraseProvider()
        if (current.isActive) {
            val activeId = current.currentPhrase?.id
            val stillPresent = activeId != null && available.any { it.id == activeId }
            if (!stillPresent) {
                flushListeningClock()
                cancelActivePlaybackOnly()
                clearCheckpointInternal()
                val rebuilt = buildEarTrainingPlaylist(
                    allPhrases = available,
                    category = current.category,
                    shuffle = current.shuffleEnabled,
                    random = random
                )
                _state.value = current.copy(
                    playlist = rebuilt,
                    currentIndex = 0,
                    status = EarTrainingPlaybackStatus.IDLE,
                    phase = EarTrainingPhase.IDLE,
                    statusMessage = null,
                    hasResumableCheckpoint = false
                )
                releaseFocus()
                onSessionEnded?.invoke()
            }
            return
        }

        val saved = checkpointStorage.loadCheckpoint()
        if (saved != null) {
            when (val restored = resolveEarTrainingCheckpoint(saved, available, random)) {
                is CheckpointRestoreResult.Valid -> {
                    lastPersistedCheckpoint = saved
                    _state.value = current.copy(
                        category = restored.category,
                        shuffleEnabled = restored.shuffleEnabled,
                        playlist = restored.playlist,
                        currentIndex = restored.currentIndex,
                        hasResumableCheckpoint = true
                    )
                    return
                }
                CheckpointRestoreResult.Invalid -> {
                    clearCheckpointInternal()
                }
            }
        }

        val rebuilt = buildEarTrainingPlaylist(
            allPhrases = available,
            category = current.category,
            shuffle = current.shuffleEnabled,
            random = random
        )
        _state.value = current.copy(
            playlist = rebuilt,
            currentIndex = 0,
            status = EarTrainingPlaybackStatus.IDLE,
            phase = EarTrainingPhase.IDLE,
            hasResumableCheckpoint = false
        )
    }

    fun selectCategory(category: EarTrainingCategory) {
        val current = _state.value
        if (current.category == category && current.playlist.isNotEmpty()) return
        val wasPlaying = current.isPlaying
        val rebuilt = buildEarTrainingPlaylist(
            allPhrases = phraseProvider(),
            category = category,
            shuffle = current.shuffleEnabled,
            random = random
        )
        cancelActivePlaybackOnly()
        val updated = current.copy(
            category = category,
            playlist = rebuilt,
            currentIndex = 0,
            status = if (wasPlaying && rebuilt.isNotEmpty()) {
                EarTrainingPlaybackStatus.PLAYING
            } else if (current.isPaused && rebuilt.isNotEmpty()) {
                EarTrainingPlaybackStatus.PAUSED
            } else {
                EarTrainingPlaybackStatus.IDLE
            },
            phase = EarTrainingPhase.IDLE,
            skippedCount = 0,
            lastSkipMessage = null,
            statusMessage = null,
            hasResumableCheckpoint = false
        )
        _state.value = updated
        if (wasPlaying && rebuilt.isNotEmpty()) {
            persistCheckpointFromState(updated, immediate = false)
            launchPlaybackLoop()
        } else {
            clearCheckpointInternal()
            if (rebuilt.isEmpty() && current.isActive) {
                finishSession(EarTrainingPlaybackStatus.IDLE, null)
            }
        }
    }

    fun setShuffleEnabled(enabled: Boolean) {
        val current = _state.value
        if (current.shuffleEnabled == enabled) return
        val wasPlaying = current.isPlaying
        val currentPhraseId = current.currentPhrase?.id
        var rebuilt = buildEarTrainingPlaylist(
            allPhrases = phraseProvider(),
            category = current.category,
            shuffle = enabled,
            random = random
        )
        var nextIndex = 0
        if ((current.isActive || current.hasResumableCheckpoint) && currentPhraseId != null) {
            val foundIdx = rebuilt.indexOfFirst { it.id == currentPhraseId }
            if (foundIdx >= 0) {
                if (enabled && foundIdx > 0) {
                    val mutable = rebuilt.toMutableList()
                    val active = mutable.removeAt(foundIdx)
                    mutable.add(0, active)
                    rebuilt = mutable
                    nextIndex = 0
                } else {
                    nextIndex = foundIdx
                }
            }
        }
        cancelActivePlaybackOnly()
        val updated = current.copy(
            shuffleEnabled = enabled,
            playlist = rebuilt,
            currentIndex = nextIndex,
            phase = EarTrainingPhase.IDLE,
            statusMessage = null,
            hasResumableCheckpoint = false
        )
        _state.value = updated
        if (wasPlaying || current.isPaused || current.hasResumableCheckpoint) {
            persistCheckpointFromState(updated, immediate = false)
        }
        if (wasPlaying && rebuilt.isNotEmpty()) {
            launchPlaybackLoop()
        }
    }

    fun play() {
        ensurePlaylistLoaded()
        val current = _state.value
        if (current.playlist.isEmpty()) return
        if (current.isPlaying && playbackJob?.isActive == true) return

        focus?.let {
            focusToken = it.acquire(::pause)
            if (focusToken == null) {
                _state.value = current.copy(statusMessage = "无法获得音频焦点，请稍后重试。")
                return
            }
        }
        val startIndex = if (current.status == EarTrainingPlaybackStatus.COMPLETED) {
            0
        } else {
            current.currentIndex.coerceIn(0, current.playlist.lastIndex)
        }
        val resetCounters = current.status == EarTrainingPlaybackStatus.IDLE ||
            current.status == EarTrainingPlaybackStatus.COMPLETED

        val updated = current.copy(
            currentIndex = startIndex,
            status = EarTrainingPlaybackStatus.PLAYING,
            phase = EarTrainingPhase.IDLE,
            skippedCount = if (resetCounters) 0 else current.skippedCount,
            lastSkipMessage = if (resetCounters) null else current.lastSkipMessage,
            statusMessage = null,
            hasResumableCheckpoint = false
        )
        _state.value = updated
        persistCheckpointFromState(updated, immediate = false)
        markListeningClockStart()
        launchPlaybackLoop()
    }

    fun pause() {
        val current = _state.value
        if (!current.isPlaying) return
        releaseFocus()
        flushListeningClock()
        cancelActivePlaybackOnly()
        val updated = current.copy(
            status = EarTrainingPlaybackStatus.PAUSED,
            phase = EarTrainingPhase.IDLE,
            hasResumableCheckpoint = false
        )
        _state.value = updated
        persistCheckpointFromState(updated, immediate = true)
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    fun next() {
        ensurePlaylistLoaded()
        val current = _state.value
        if (current.playlist.isEmpty()) return
        if (current.currentIndex >= current.playlist.lastIndex) return

        val wasPlaying = current.isPlaying
        cancelActivePlaybackOnly()
        val updated = current.copy(
            currentIndex = current.currentIndex + 1,
            phase = EarTrainingPhase.IDLE,
            statusMessage = null,
            hasResumableCheckpoint = false
        )
        _state.value = updated
        persistCheckpointFromState(updated, immediate = false)
        if (wasPlaying) {
            launchPlaybackLoop()
        }
    }

    fun previous() {
        ensurePlaylistLoaded()
        val current = _state.value
        if (current.playlist.isEmpty()) return

        val wasPlaying = current.isPlaying
        val targetIndex = (current.currentIndex - 1).coerceAtLeast(0)
        cancelActivePlaybackOnly()
        val updated = current.copy(
            currentIndex = targetIndex,
            phase = EarTrainingPhase.IDLE,
            statusMessage = null,
            hasResumableCheckpoint = false
        )
        _state.value = updated
        persistCheckpointFromState(updated, immediate = false)
        if (wasPlaying) {
            launchPlaybackLoop()
        }
    }

    fun stop() {
        flushListeningClock()
        flushPendingCheckpoint()
        cancelActivePlaybackOnly()
        backend.clearSessionCache()
        _state.update { current ->
            current.copy(
                currentIndex = 0,
                status = EarTrainingPlaybackStatus.IDLE,
                phase = EarTrainingPhase.IDLE,
                skippedCount = 0,
                lastSkipMessage = null,
                statusMessage = null,
                hasResumableCheckpoint = false
            )
        }
        releaseFocus()
        onSessionEnded?.invoke()
    }

    private fun launchPlaybackLoop() {
        playbackJob?.cancel()
        playbackJob = scope.launch {
            try {
                while (isActive) {
                    val snapshot = _state.value
                    if (!snapshot.isPlaying) break
                    val phrase = snapshot.currentPhrase ?: break

                    _state.update { it.copy(phase = EarTrainingPhase.LOADING_TTS) }

                    val audioResult = runCatching {
                        backend.resolvePhraseAudio(phrase)
                    }
                    if (!isActive) break

                    val resolvedAudio = audioResult.getOrElse { err ->
                        if (err is CancellationException) throw err
                        if (err is MonthlyCostCapExceededException) {
                            Log.i(TAG, "Ear training synthesis paused by monthly cost cap: ${err.message}")
                            flushListeningClock()
                            backend.stopActiveAudio()
                            val paused = _state.value.copy(
                                status = EarTrainingPlaybackStatus.PAUSED,
                                phase = EarTrainingPhase.IDLE,
                                statusMessage = err.message,
                                hasResumableCheckpoint = false
                            )
                            _state.value = paused
                            persistCheckpointFromState(paused, immediate = true)
                            releaseFocus()
                            onSessionEnded?.invoke()
                            return@launch
                        }
                        if (err is CfRelayTtsException && err.isConfigurationError) {
                            Log.w(TAG, "Ear training CF relay TTS configuration missing: ${err.message}")
                            flushListeningClock()
                            backend.stopActiveAudio()
                            val paused = _state.value.copy(
                                status = EarTrainingPlaybackStatus.PAUSED,
                                phase = EarTrainingPhase.IDLE,
                                statusMessage = err.message,
                                hasResumableCheckpoint = false
                            )
                            _state.value = paused
                            persistCheckpointFromState(paused, immediate = true)
                            releaseFocus()
                            onSessionEnded?.invoke()
                            return@launch
                        }
                        Log.w(TAG, "TTS failed for phrase ${phrase.id}, skipping", err)
                        val newSkipped = _state.value.skippedCount + 1
                        val failureReason = if (err is CfRelayTtsException) {
                            err.message
                        } else {
                            "语音加载失败"
                        }
                        val skipMsg = "已跳过 $newSkipped 句（$failureReason）"
                        val hasMore = snapshot.currentIndex < snapshot.playlist.lastIndex
                        if (hasMore) {
                            _state.update {
                                it.copy(
                                    currentIndex = snapshot.currentIndex + 1,
                                    phase = EarTrainingPhase.IDLE,
                                    skippedCount = newSkipped,
                                    lastSkipMessage = skipMsg
                                )
                            }
                            persistCheckpointFromState(_state.value, immediate = false)
                            continue
                        } else {
                            _state.update {
                                it.copy(
                                    skippedCount = newSkipped,
                                    lastSkipMessage = skipMsg
                                )
                            }
                            val endMsg = if (newSkipped >= snapshot.playlist.size) {
                                "${failureReason}，本轮已结束（共跳过 $newSkipped 句）"
                            } else {
                                "本轮磨耳朵已完成（已跳过 $newSkipped 句）"
                            }
                            finishSession(EarTrainingPlaybackStatus.COMPLETED, endMsg)
                            return@launch
                        }
                    }

                    // 1) Slow 0.8x pass (1 time)
                    _state.update { it.copy(phase = EarTrainingPhase.SLOW_PASS) }
                    val slowOk = runCatching {
                        backend.playResolvedAudio(resolvedAudio, rhythm.slowSpeed)
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                    }.isSuccess
                    if (!isActive) break
                    if (!slowOk) {
                        if (!skipCurrentAfterPlaybackError(snapshot)) return@launch
                        continue
                    }

                    // 2) Follow-along pause (3s fixed perceptible window)
                    _state.update { it.copy(phase = EarTrainingPhase.FOLLOW_PAUSE) }
                    if (rhythm.followAlongPauseMs > 0L) {
                        delayFn(rhythm.followAlongPauseMs)
                    }
                    if (!isActive) break

                    // 3) Normal 1.0x pass #1
                    _state.update { it.copy(phase = EarTrainingPhase.NORMAL_PASS_1) }
                    val normal1Ok = runCatching {
                        backend.playResolvedAudio(resolvedAudio, rhythm.normalSpeed)
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                    }.isSuccess
                    if (!isActive) break
                    if (!normal1Ok) {
                        if (!skipCurrentAfterPlaybackError(snapshot)) return@launch
                        continue
                    }

                    if (rhythm.repeatGapMs > 0L) {
                        delayFn(rhythm.repeatGapMs)
                    }
                    if (!isActive) break

                    // 4) Normal 1.0x pass #2
                    _state.update { it.copy(phase = EarTrainingPhase.NORMAL_PASS_2) }
                    val normal2Ok = runCatching {
                        backend.playResolvedAudio(resolvedAudio, rhythm.normalSpeed)
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                    }.isSuccess
                    if (!isActive) break
                    if (!normal2Ok) {
                        if (!skipCurrentAfterPlaybackError(snapshot)) return@launch
                        continue
                    }

                    // Persist elapsed listening time incrementally after each completed phrase
                    flushListeningClock(keepRunning = true)

                    // Advance to next phrase or complete the round
                    if (snapshot.currentIndex < snapshot.playlist.lastIndex) {
                        if (rhythm.nextPhraseGapMs > 0L) {
                            delayFn(rhythm.nextPhraseGapMs)
                        }
                        if (!isActive) break
                        _state.update {
                            it.copy(
                                currentIndex = snapshot.currentIndex + 1,
                                phase = EarTrainingPhase.IDLE
                            )
                        }
                        persistCheckpointFromState(_state.value, immediate = false)
                    } else {
                        val skipped = _state.value.skippedCount
                        val doneMsg = if (skipped > 0) {
                            "本轮磨耳朵已完成（共 ${snapshot.playlist.size} 句，跳过 $skipped 句）"
                        } else {
                            "本轮磨耳朵已完成（共 ${snapshot.playlist.size} 句）"
                        }
                        finishSession(EarTrainingPlaybackStatus.COMPLETED, doneMsg)
                        return@launch
                    }
                }
            } catch (_: CancellationException) {
                // Expected on pause / next / previous / stop
            }
        }
    }

    private fun skipCurrentAfterPlaybackError(snapshot: EarTrainingState): Boolean {
        val newSkipped = _state.value.skippedCount + 1
        val skipMsg = "已跳过 $newSkipped 句（语音播放失败）"
        val hasMore = snapshot.currentIndex < snapshot.playlist.lastIndex
        return if (hasMore) {
            _state.update {
                it.copy(
                    currentIndex = snapshot.currentIndex + 1,
                    phase = EarTrainingPhase.IDLE,
                    skippedCount = newSkipped,
                    lastSkipMessage = skipMsg
                )
            }
            persistCheckpointFromState(_state.value, immediate = false)
            true
        } else {
            _state.update {
                it.copy(
                    skippedCount = newSkipped,
                    lastSkipMessage = skipMsg
                )
            }
            finishSession(
                EarTrainingPlaybackStatus.COMPLETED,
                "本轮磨耳朵已完成（已跳过 $newSkipped 句）"
            )
            false
        }
    }

    private fun finishSession(finalStatus: EarTrainingPlaybackStatus, message: String?) {
        flushListeningClock()
        if (finalStatus == EarTrainingPlaybackStatus.COMPLETED) {
            clearCheckpointInternal()
        } else {
            flushPendingCheckpoint()
        }
        backend.stopActiveAudio()
        backend.clearSessionCache()
        _state.update {
            it.copy(
                status = finalStatus,
                phase = EarTrainingPhase.IDLE,
                statusMessage = message,
                hasResumableCheckpoint = false
            )
        }
        releaseFocus()
        onSessionEnded?.invoke()
    }

    private fun buildCheckpointForState(state: EarTrainingState): EarTrainingCheckpoint? {
        if (state.playlist.isEmpty()) return null
        val canonical = buildEarTrainingPlaylist(
            allPhrases = phraseProvider(),
            category = state.category,
            shuffle = false
        )
        val fingerprint = earTrainingPlaylistFingerprint(canonical)
        if (fingerprint.isBlank()) return null
        val idx = state.currentIndex.coerceIn(0, state.playlist.lastIndex)
        return EarTrainingCheckpoint(
            category = state.category,
            shuffleEnabled = state.shuffleEnabled,
            currentIndex = idx,
            playlistFingerprint = fingerprint,
            currentPhraseId = state.playlist.getOrNull(idx)?.id
        )
    }

    private fun persistCheckpointFromState(state: EarTrainingState, immediate: Boolean) {
        val checkpoint = buildCheckpointForState(state) ?: return
        if (!immediate && checkpoint == lastPersistedCheckpoint && pendingCheckpoint == null) {
            return
        }
        val now = elapsedRealtimeMs()
        val lastAt = lastCheckpointPersistAtMs
        val elapsed = if (lastAt == null) Long.MAX_VALUE else (now - lastAt).coerceAtLeast(0L)
        if (immediate || checkpointThrottleMs <= 0L || elapsed >= checkpointThrottleMs) {
            checkpointFlushJob?.cancel()
            checkpointFlushJob = null
            pendingCheckpoint = null
            if (checkpoint != lastPersistedCheckpoint) {
                checkpointStorage.saveCheckpoint(checkpoint)
                lastPersistedCheckpoint = checkpoint
                lastCheckpointPersistAtMs = now
            }
            return
        }

        pendingCheckpoint = checkpoint
        if (checkpointFlushJob?.isActive != true) {
            val remainingMs = (checkpointThrottleMs - elapsed).coerceAtLeast(1L)
            checkpointFlushJob = scope.launch {
                checkpointDelayFn(remainingMs)
                val toWrite = pendingCheckpoint
                pendingCheckpoint = null
                checkpointFlushJob = null
                if (toWrite != null && toWrite != lastPersistedCheckpoint) {
                    checkpointStorage.saveCheckpoint(toWrite)
                    lastPersistedCheckpoint = toWrite
                    lastCheckpointPersistAtMs = elapsedRealtimeMs()
                }
            }
        }
    }

    private fun flushPendingCheckpoint() {
        checkpointFlushJob?.cancel()
        checkpointFlushJob = null
        val toWrite = pendingCheckpoint
        pendingCheckpoint = null
        if (toWrite != null && toWrite != lastPersistedCheckpoint) {
            checkpointStorage.saveCheckpoint(toWrite)
            lastPersistedCheckpoint = toWrite
            lastCheckpointPersistAtMs = elapsedRealtimeMs()
        }
    }

    private fun clearCheckpointInternal() {
        checkpointFlushJob?.cancel()
        checkpointFlushJob = null
        pendingCheckpoint = null
        lastPersistedCheckpoint = null
        lastCheckpointPersistAtMs = null
        checkpointStorage.clearCheckpoint()
    }

    private fun cancelActivePlaybackOnly() {
        playbackJob?.cancel()
        playbackJob = null
        backend.stopActiveAudio()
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
}

class AndroidEarTrainingSpeechBackend(
    context: Context,
    private val ttsCache: TtsAudioCache,
    private val aiService: GeminiAiService,
    private val usageLogRecorder: UsageLogRecorder,
    private val usageScope: CoroutineScope,
    private val cfRelayTtsClient: CfRelayTtsClient = CfRelayTtsClient()
) : EarTrainingSpeechBackend {

    private val appContext = context.applicationContext

    @Volatile
    private var currentSettings: UserSettings = UserSettings()

    @Volatile
    private var activeTrack: AudioTrack? = null
    @Volatile
    private var activeMediaPlayer: MediaPlayer? = null
    @Volatile
    private var activeMediaPlayerCompletion: CompletableDeferred<Boolean>? = null

    private var deviceTts: TextToSpeech? = null
    @Volatile
    private var deviceTtsReady = false
    @Volatile
    private var deviceTtsInitStarted = false
    private val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    fun updateSettings(settings: UserSettings) {
        currentSettings = settings
    }

    override suspend fun resolvePhraseAudio(phrase: PracticePhrase): ResolvedPhraseAudio {
        val settings = currentSettings
        val accent = settings.accentEnum
        val engine = settings.ttsEngineEnum
        if (engine == TtsEngineMode.DEVICE_TTS) {
            ensureDeviceTtsInitialized()
            return ResolvedPhraseAudio.DeviceSpeech(
                text = phrase.englishText,
                accent = accent
            )
        }

        val cacheKey = earTrainingPhraseCacheKey(phrase.id, accent.code, phrase.englishText, engine)
        ttsCache.get(cacheKey)?.let { cached ->
            return ResolvedPhraseAudio.Pcm(cached.bytes, cached.mimeType)
        }

        if (engine == TtsEngineMode.CF_RELAY) {
            val audio = cfRelayTtsClient.synthesizeSpeech(phrase.englishText, accent)
            if (audio.audioBytes.isEmpty()) {
                throw CfRelayTtsException("CF 中转 TTS 返回空音频")
            }
            ttsCache.put(cacheKey, audio.audioBytes, audio.mimeType)
            return ResolvedPhraseAudio.Pcm(audio.audioBytes, audio.mimeType)
        }

        val synthesized = try {
            aiService.synthesizeSpeech(
                text = phrase.englishText,
                accent = accent,
                label = "磨耳朵 · ${phrase.titleZh}",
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

        // Record API token usage only; never writes PracticeSession
        recordUsage(synthesized.usage)

        return ResolvedPhraseAudio.Pcm(synthesized.audioBytes, synthesized.mimeType)
    }

    private fun recordUsage(usage: TokenUsageResult) {
        val pending = usageLogRecorder.reserve(usage)
        usageScope.launch {
            if (!usageLogRecorder.persist(pending)) {
                Log.w(TAG, "Failed saving Ear Training TTS usage log; kept for retry")
            }
        }
    }

    override suspend fun playResolvedAudio(audio: ResolvedPhraseAudio, speed: Float) {
        when (audio) {
            is ResolvedPhraseAudio.Pcm -> playPcmBlocking(audio.bytes, audio.mimeType, speed)
            is ResolvedPhraseAudio.DeviceSpeech -> speakDeviceTtsBlocking(audio.text, audio.accent, speed)
        }
    }

    override fun stopActiveAudio() {
        try {
            activeTrack?.pause()
            activeTrack?.flush()
            activeTrack?.stop()
        } catch (_: Exception) {
        }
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
    }

    override fun clearSessionCache() {
        // Upgraded to single-layer persistent disk cache (TtsAudioCache); do not wipe offline audio on stop.
    }

    private suspend fun playPcmBlocking(
        audioBytes: ByteArray,
        mimeType: String,
        speed: Float
    ) = withContext(Dispatchers.IO) {
        if (isCompressedAudio(audioBytes, mimeType)) {
            playCompressedBlocking(audioBytes, speed)
            return@withContext
        }
        var track: AudioTrack? = null
        try {
            val parsed = extractPcmPayload(audioBytes, mimeType)
            val channelMask = if (parsed.channels >= 2) {
                AudioFormat.CHANNEL_OUT_STEREO
            } else {
                AudioFormat.CHANNEL_OUT_MONO
            }
            val minBuf = AudioTrack.getMinBufferSize(
                parsed.sampleRate,
                channelMask,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val built = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(parsed.sampleRate)
                        .setChannelMask(channelMask)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(minBuf * 2)
                .build()

            if (speed != 1.0f) {
                runCatching {
                    built.playbackParams = PlaybackParams()
                        .setSpeed(speed)
                        .setPitch(1.0f)
                }.onFailure { err ->
                    Log.w(TAG, "PlaybackParams speed=$speed unavailable; falling back to playbackRate", err)
                    runCatching {
                        built.playbackRate = (parsed.sampleRate * speed).toInt().coerceAtLeast(8000)
                    }
                }
            }

            track = built
            withContext(Dispatchers.Main.immediate) {
                activeTrack = built
                built.play()
            }

            val pcm = parsed.pcmBytes
            var offset = 0
            while (offset < pcm.size && currentCoroutineContext().isActive) {
                val toWrite = minOf(minBuf, pcm.size - offset)
                val written = built.write(pcm, offset, toWrite)
                if (written <= 0) break
                offset += written
            }
            if (currentCoroutineContext().isActive) {
                delay(200L)
            }
        } finally {
            try {
                track?.stop()
            } catch (_: Exception) {
            }
            try {
                track?.release()
            } catch (_: Exception) {
            }
            if (activeTrack === track) {
                activeTrack = null
            }
        }
    }

    private suspend fun playCompressedBlocking(
        audioBytes: ByteArray,
        speed: Float
    ) {
        val completion = CompletableDeferred<Boolean>()
        var mediaPlayer: MediaPlayer? = null
        var tempFile: java.io.File? = null
        try {
            val cacheFile = java.io.File.createTempFile("vocalab_ear_", ".audio", appContext.cacheDir)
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
                    Log.w(TAG, "MediaPlayer error what=$what extra=$extra")
                    completion.complete(false)
                    true
                }
                prepare()
            }
            mediaPlayer = mp
            withContext(Dispatchers.Main.immediate) {
                activeMediaPlayer = mp
                activeMediaPlayerCompletion = completion

                if (speed != 1.0f) {
                    runCatching {
                        mp.playbackParams = PlaybackParams()
                            .setSpeed(speed)
                            .setPitch(1.0f)
                    }.onFailure { err ->
                        Log.w(TAG, "MediaPlayer PlaybackParams speed=$speed unavailable", err)
                    }
                }
                if (!mp.isPlaying) {
                    mp.start()
                }
            }
            val ok = completion.await()
            if (!ok && currentCoroutineContext().isActive) {
                throw IllegalStateException("音频解码异常")
            }
        } finally {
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

    private fun ensureDeviceTtsInitialized() {
        if (deviceTtsInitStarted) return
        synchronized(this) {
            if (deviceTtsInitStarted) return
            deviceTtsInitStarted = true
            deviceTts = TextToSpeech(appContext) { status ->
                deviceTtsReady = status == TextToSpeech.SUCCESS
                deviceTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(true) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(false) }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(false) }
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(false) }
                    }
                })
            }
        }
    }

    private suspend fun speakDeviceTtsBlocking(
        text: String,
        accent: AccentType,
        speed: Float
    ) {
        ensureDeviceTtsInitialized()
        var waitMs = 0L
        while (!deviceTtsReady && waitMs < 2000L) {
            delay(100L)
            waitMs += 100L
        }
        val engine = deviceTts
        if (engine == null || !deviceTtsReady) {
            throw IllegalStateException("系统本地语音引擎尚未就绪")
        }
        val utteranceId = "ear_${UUID.randomUUID()}"
        val deferred = CompletableDeferred<Boolean>()
        pendingUtterances[utteranceId] = deferred

        engine.language = if (accent == AccentType.UK) Locale.UK else Locale.US
        engine.setSpeechRate(speed)
        val speakResult = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (speakResult == TextToSpeech.ERROR) {
            pendingUtterances.remove(utteranceId)
            throw IllegalStateException("系统本地朗读启动失败")
        }

        try {
            val completed = withTimeoutOrNull(30_000L) { deferred.await() } ?: false
            if (!completed) {
                throw IllegalStateException("系统本地朗读失败")
            }
        } catch (e: CancellationException) {
            pendingUtterances.remove(utteranceId)
            throw e
        }
    }

    private data class ParsedPcm(
        val pcmBytes: ByteArray,
        val sampleRate: Int,
        val channels: Int
    )

    private fun extractPcmPayload(bytes: ByteArray, mimeType: String): ParsedPcm {
        if (bytes.size > 44 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        ) {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val channels = buf.getShort(22).toInt().coerceIn(1, 2)
            val sampleRate = buf.getInt(24).coerceIn(8000, 48000)
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4, Charsets.US_ASCII)
                val size = buf.getInt(pos + 4)
                pos += 8
                if (id == "data") {
                    val end = (pos + size).coerceAtMost(bytes.size)
                    return ParsedPcm(bytes.copyOfRange(pos, end), sampleRate, channels)
                }
                if (size < 0) break
                pos += size
            }
            return ParsedPcm(bytes.copyOfRange(44, bytes.size), sampleRate, channels)
        }

        val rateRegex = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE)
        val rate = rateRegex.find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.coerceIn(8000, 48000) ?: 24_000
        return ParsedPcm(bytes, rate, 1)
    }
}

/**
 * Process-scoped holder bridging VocaLabViewModel UI and EarTrainingPlaybackService
 * so both always observe the exact same StateFlow and share the app-wide TtsAudioCache.
 */
object EarTrainingRuntime {
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var sharedTtsCache: TtsAudioCache? = null

    @Volatile
    private var sharedStore: EarTrainingStore? = null

    @Volatile
    private var sharedBackend: AndroidEarTrainingSpeechBackend? = null

    @Volatile
    private var sharedCoordinator: EarTrainingPlaybackCoordinator? = null

    fun ttsCache(context: Context): TtsAudioCache {
        return sharedTtsCache ?: synchronized(this) {
            sharedTtsCache ?: TtsAudioCache(context.applicationContext).also { sharedTtsCache = it }
        }
    }

    fun store(context: Context): EarTrainingStore {
        return sharedStore ?: synchronized(this) {
            sharedStore ?: EarTrainingStore(context.applicationContext).also { sharedStore = it }
        }
    }

    fun coordinator(context: Context): EarTrainingPlaybackCoordinator {
        return sharedCoordinator ?: synchronized(this) {
            sharedCoordinator ?: run {
                val appContext = context.applicationContext
                CurriculumCatalog.load(appContext)
                val importedStore = ImportedPhraseRuntime.store(appContext)
                val cache = ttsCache(appContext)
                val earStore = store(appContext)
                val apiKeyStore = ApiKeyStoreRuntime.store(appContext)
                val serviceProfileStore = ServiceProfileRuntime.store(appContext)
                val costCapGuard = MonthlyCostCapRuntime.guard(appContext)
                val backend = AndroidEarTrainingSpeechBackend(
                    context = appContext,
                    ttsCache = cache,
                    aiService = GeminiAiService(
                        apiKeyStore = apiKeyStore,
                        directClient = DirectGeminiRestClient(
                            profileProvider = { type -> serviceProfileStore.resolveProfile(type) }
                        ),
                        costCapGuard = costCapGuard
                    ),
                    usageLogRecorder = UsageLogRuntime.recorder(appContext),
                    usageScope = runtimeScope,
                    cfRelayTtsClient = CfRelayTtsClient(
                        ttsProfileProvider = { serviceProfileStore.resolveProfile(ServiceProfileType.TTS) }
                    )
                ).also { sharedBackend = it }
                EarTrainingPlaybackCoordinator(
                    scope = runtimeScope,
                    backend = backend,
                    phraseProvider = {
                        mergePhrases(CurriculumCatalog.phrases, importedStore.phrases.value)
                    },
                    onListeningSecondsElapsed = { deltaSec ->
                        earStore.addListeningSeconds(deltaSec)
                    },
                    checkpointStorage = earStore
                ).also {
                    it.focus = SpeechPlaybackFocus.process(appContext)
                    it.ensurePlaylistLoaded()
                    sharedCoordinator = it
                }
            }
        }
    }

    fun updateSpeechConfig(context: Context, settings: UserSettings) {
        coordinator(context)
        sharedBackend?.updateSettings(settings)
    }
}
