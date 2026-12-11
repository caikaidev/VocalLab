package im.kaiye.vocalab.data.audio

import im.kaiye.vocalab.core.MonthlyCostCapExceededException
import im.kaiye.vocalab.data.ai.CfRelayTtsException
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.TtsEngineMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class EarTrainingPreloadStatus {
    IDLE,
    DOWNLOADING,
    COMPLETED,
    CANCELLED,
    PARTIAL_FAILED,
    PAUSED_BY_COST_CAP
}

data class EarTrainingPreloadState(
    val category: EarTrainingCategory = EarTrainingCategory.ALL,
    val accentCode: String = AccentType.US.code,
    val engineCode: String = TtsEngineMode.GEMINI_TTS.code,
    val totalCount: Int = 0,
    val cachedCount: Int = 0,
    val failedPhraseIds: List<String> = emptyList(),
    val status: EarTrainingPreloadStatus = EarTrainingPreloadStatus.IDLE,
    val lastErrorMessage: String? = null
) {
    val isDownloading: Boolean
        get() = status == EarTrainingPreloadStatus.DOWNLOADING

    val isAllCached: Boolean
        get() = totalCount > 0 && cachedCount >= totalCount && failedPhraseIds.isEmpty()

    val isPausedByCostCap: Boolean
        get() = status == EarTrainingPreloadStatus.PAUSED_BY_COST_CAP

    val hasFailures: Boolean
        get() = failedPhraseIds.isNotEmpty()

    val progressFraction: Float
        get() = if (totalCount > 0) {
            (cachedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Pure helper counting how many distinct phrases in [phrases] already hit the disk cache.
 */
fun countCachedPhrases(
    phrases: List<PracticePhrase>,
    accentCode: String,
    engine: TtsEngineMode = TtsEngineMode.GEMINI_TTS,
    isKeyCached: (String) -> Boolean
): Int {
    if (phrases.isEmpty()) return 0
    return phrases.distinctBy { it.id }.count { phrase ->
        isKeyCached(earTrainingPhraseCacheKey(phrase.id, accentCode, phrase.englishText, engine))
    }
}

/**
 * Pure helper returning distinct phrases in [phrases] that are not yet present in disk cache.
 */
fun filterUncachedPhrases(
    phrases: List<PracticePhrase>,
    accentCode: String,
    engine: TtsEngineMode = TtsEngineMode.GEMINI_TTS,
    isKeyCached: (String) -> Boolean
): List<PracticePhrase> {
    if (phrases.isEmpty()) return emptyList()
    return phrases.distinctBy { it.id }.filter { phrase ->
        !isKeyCached(earTrainingPhraseCacheKey(phrase.id, accentCode, phrase.englishText, engine))
    }
}

/**
 * Serial (concurrency = 1) offline pre-downloader for Ear Training playlists.
 * Synthesizes only uncached phrases, persists them into the unified [TtsAudioCache],
 * tolerates per-phrase failures without aborting the batch, and supports cancel + retry-failed.
 */
class EarTrainingPreloader(
    private val scope: CoroutineScope,
    private val ttsCache: TtsAudioCache,
    private val synthesizePhrase: suspend (phrase: PracticePhrase, accent: AccentType) -> CachedAudioEntry
) {
    private val _state = MutableStateFlow(EarTrainingPreloadState())
    val state: StateFlow<EarTrainingPreloadState> = _state.asStateFlow()

    private var downloadJob: Job? = null
    private var refreshJob: Job? = null

    fun refreshStatus(
        category: EarTrainingCategory,
        accent: AccentType,
        phrases: List<PracticePhrase>,
        engine: TtsEngineMode = TtsEngineMode.GEMINI_TTS
    ) {
        val current = _state.value
        val scopeChanged = current.category != category ||
            current.accentCode != accent.code ||
            current.engineCode != engine.code
        if (downloadJob?.isActive == true) {
            if (!scopeChanged) return
            downloadJob?.cancel()
            downloadJob = null
        }

        val uniquePhrases = phrases.distinctBy { it.id }
        refreshJob?.cancel()
        refreshJob = scope.launch {
            val keyById = uniquePhrases.associate { phrase ->
                phrase.id to earTrainingPhraseCacheKey(phrase.id, accent.code, phrase.englishText, engine)
            }
            val cachedSet = ttsCache.cachedKeys(keyById.values)
            val cachedCount = keyById.values.count { it in cachedSet }
            val preservedFailed = if (!scopeChanged) {
                current.failedPhraseIds.filter { id ->
                    val key = keyById[id]
                    key != null && key !in cachedSet
                }
            } else {
                emptyList()
            }
            val nextStatus = when {
                uniquePhrases.isNotEmpty() && cachedCount >= uniquePhrases.size && preservedFailed.isEmpty() ->
                    EarTrainingPreloadStatus.COMPLETED
                preservedFailed.isNotEmpty() ->
                    EarTrainingPreloadStatus.PARTIAL_FAILED
                !scopeChanged && current.status == EarTrainingPreloadStatus.PAUSED_BY_COST_CAP && cachedCount < uniquePhrases.size ->
                    EarTrainingPreloadStatus.PAUSED_BY_COST_CAP
                !scopeChanged && current.status == EarTrainingPreloadStatus.CANCELLED && cachedCount < uniquePhrases.size ->
                    EarTrainingPreloadStatus.CANCELLED
                else ->
                    EarTrainingPreloadStatus.IDLE
            }
            _state.value = EarTrainingPreloadState(
                category = category,
                accentCode = accent.code,
                engineCode = engine.code,
                totalCount = uniquePhrases.size,
                cachedCount = cachedCount,
                failedPhraseIds = preservedFailed,
                status = nextStatus,
                lastErrorMessage = if (preservedFailed.isNotEmpty() || nextStatus == EarTrainingPreloadStatus.PAUSED_BY_COST_CAP) {
                    current.lastErrorMessage
                } else {
                    null
                }
            )
        }
    }

    fun startPreload(
        category: EarTrainingCategory,
        accent: AccentType,
        phrases: List<PracticePhrase>,
        onlyFailed: Boolean = false,
        engine: TtsEngineMode = TtsEngineMode.GEMINI_TTS
    ) {
        val uniquePhrases = phrases.distinctBy { it.id }
        refreshJob?.cancel()
        refreshJob = null
        downloadJob?.cancel()
        downloadJob = null

        if (uniquePhrases.isEmpty()) {
            _state.value = EarTrainingPreloadState(
                category = category,
                accentCode = accent.code,
                engineCode = engine.code,
                totalCount = 0,
                cachedCount = 0,
                status = EarTrainingPreloadStatus.IDLE
            )
            return
        }

        val previousFailedSet = if (
            onlyFailed &&
            _state.value.category == category &&
            _state.value.accentCode == accent.code &&
            _state.value.engineCode == engine.code
        ) {
            _state.value.failedPhraseIds.toSet()
        } else {
            emptySet()
        }

        downloadJob = scope.launch {
            val keyById = uniquePhrases.associate { phrase ->
                phrase.id to earTrainingPhraseCacheKey(phrase.id, accent.code, phrase.englishText, engine)
            }
            val initialCachedSet = ttsCache.cachedKeys(keyById.values)
            var cachedCount = keyById.values.count { it in initialCachedSet }

            val targetPhrases = uniquePhrases.filter { phrase ->
                val key = keyById.getValue(phrase.id)
                val notCached = key !in initialCachedSet
                if (onlyFailed) notCached && phrase.id in previousFailedSet else notCached
            }

            if (targetPhrases.isEmpty()) {
                val allCached = cachedCount >= uniquePhrases.size
                _state.value = EarTrainingPreloadState(
                    category = category,
                    accentCode = accent.code,
                    engineCode = engine.code,
                    totalCount = uniquePhrases.size,
                    cachedCount = cachedCount,
                    failedPhraseIds = emptyList(),
                    status = if (allCached) EarTrainingPreloadStatus.COMPLETED else EarTrainingPreloadStatus.IDLE,
                    lastErrorMessage = null
                )
                return@launch
            }

            val failedIds = mutableListOf<String>()
            var lastError: String? = null

            _state.value = EarTrainingPreloadState(
                category = category,
                accentCode = accent.code,
                engineCode = engine.code,
                totalCount = uniquePhrases.size,
                cachedCount = cachedCount,
                failedPhraseIds = emptyList(),
                status = EarTrainingPreloadStatus.DOWNLOADING,
                lastErrorMessage = null
            )

            var stoppedByCostCap = false
            try {
                for (phrase in targetPhrases) {
                    ensureActive()
                    val key = keyById.getValue(phrase.id)
                    if (ttsCache.contains(key)) {
                        cachedCount = (cachedCount + 1).coerceAtMost(uniquePhrases.size)
                        _state.update {
                            it.copy(
                                cachedCount = cachedCount,
                                failedPhraseIds = failedIds.toList(),
                                lastErrorMessage = lastError
                            )
                        }
                        continue
                    }

                    try {
                        val audio = synthesizePhrase(phrase, accent)
                        ensureActive()
                        if (audio.bytes.isEmpty()) {
                            throw IllegalStateException("TTS 返回空音频")
                        }
                        ttsCache.put(key, audio.bytes, audio.mimeType)
                        cachedCount = (cachedCount + 1).coerceAtMost(uniquePhrases.size)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: MonthlyCostCapExceededException) {
                        stoppedByCostCap = true
                        lastError = e.message
                        break
                    } catch (e: CfRelayTtsException) {
                        failedIds.add(phrase.id)
                        lastError = e.message
                        if (e.isConfigurationError) {
                            break
                        }
                    } catch (e: Exception) {
                        failedIds.add(phrase.id)
                        lastError = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "语音合成失败"
                    }

                    _state.update {
                        it.copy(
                            cachedCount = cachedCount,
                            failedPhraseIds = failedIds.toList(),
                            lastErrorMessage = lastError
                        )
                    }
                }

                val finalCachedSet = ttsCache.cachedKeys(keyById.values)
                val finalCachedCount = keyById.values.count { it in finalCachedSet }
                val finalStatus = when {
                    stoppedByCostCap -> EarTrainingPreloadStatus.PAUSED_BY_COST_CAP
                    failedIds.isNotEmpty() -> EarTrainingPreloadStatus.PARTIAL_FAILED
                    finalCachedCount >= uniquePhrases.size -> EarTrainingPreloadStatus.COMPLETED
                    else -> EarTrainingPreloadStatus.IDLE
                }
                _state.value = EarTrainingPreloadState(
                    category = category,
                    accentCode = accent.code,
                    engineCode = engine.code,
                    totalCount = uniquePhrases.size,
                    cachedCount = finalCachedCount,
                    failedPhraseIds = failedIds.toList(),
                    status = finalStatus,
                    lastErrorMessage = if (stoppedByCostCap || failedIds.isNotEmpty()) lastError else null
                )
            } catch (_: CancellationException) {
                _state.update {
                    if (it.status == EarTrainingPreloadStatus.DOWNLOADING) {
                        it.copy(status = EarTrainingPreloadStatus.CANCELLED)
                    } else {
                        it
                    }
                }
            }
        }
    }

    fun retryFailed(
        category: EarTrainingCategory,
        accent: AccentType,
        phrases: List<PracticePhrase>,
        engine: TtsEngineMode = TtsEngineMode.GEMINI_TTS
    ) {
        startPreload(
            category = category,
            accent = accent,
            phrases = phrases,
            onlyFailed = true,
            engine = engine
        )
    }

    fun clearCostCapPause() {
        _state.update {
            if (it.status == EarTrainingPreloadStatus.PAUSED_BY_COST_CAP) {
                it.copy(
                    status = if (it.isAllCached) EarTrainingPreloadStatus.COMPLETED else EarTrainingPreloadStatus.IDLE,
                    lastErrorMessage = null
                )
            } else {
                it
            }
        }
    }

    fun cancel() {
        downloadJob?.cancel()
        downloadJob = null
        _state.update {
            if (it.status == EarTrainingPreloadStatus.DOWNLOADING) {
                it.copy(status = EarTrainingPreloadStatus.CANCELLED)
            } else {
                it
            }
        }
    }
}
