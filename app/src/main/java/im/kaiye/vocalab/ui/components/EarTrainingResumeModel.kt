package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.audio.EarTrainingCategory
import im.kaiye.vocalab.data.audio.EarTrainingCheckpoint
import im.kaiye.vocalab.data.audio.EarTrainingPhase
import im.kaiye.vocalab.data.audio.EarTrainingPlaybackStatus
import im.kaiye.vocalab.data.audio.EarTrainingState
import im.kaiye.vocalab.data.audio.buildEarTrainingPlaylist
import im.kaiye.vocalab.data.audio.earTrainingPlaylistFingerprint
import im.kaiye.vocalab.data.model.PracticePhrase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

enum class EarTrainingPlaybackCommand {
    PLAY,
    PAUSE,
    RESUME
}

enum class EarTrainingPrimaryAction {
    RESUME_CHECKPOINT,
    START_PLAYING,
    PAUSE,
    RESUME_PAUSED
}

fun resolveEarTrainingCommandForPrimaryAction(action: EarTrainingPrimaryAction): EarTrainingPlaybackCommand =
    when (action) {
        EarTrainingPrimaryAction.PAUSE -> EarTrainingPlaybackCommand.PAUSE
        EarTrainingPrimaryAction.RESUME_CHECKPOINT,
        EarTrainingPrimaryAction.RESUME_PAUSED -> EarTrainingPlaybackCommand.RESUME
        EarTrainingPrimaryAction.START_PLAYING -> EarTrainingPlaybackCommand.PLAY
    }

/**
 * Unified non-toggle command dispatcher used by ViewModel playback entry points
 * (quick resume, top primary button, bottom mini player, and async permission callbacks).
 * Guarantees PLAY/RESUME never accidentally pause an already-playing session and PAUSE
 * never starts playback.
 */
internal fun executeEarTrainingPlaybackCommand(
    command: EarTrainingPlaybackCommand,
    currentState: () -> EarTrainingState,
    ensurePlaylistLoaded: () -> Unit,
    restoreCheckpointIfIdle: () -> Unit,
    startPlayback: () -> Unit,
    pausePlayback: () -> Unit
) {
    when (command) {
        EarTrainingPlaybackCommand.PAUSE -> {
            pausePlayback()
        }
        EarTrainingPlaybackCommand.PLAY -> {
            if (currentState().isPlaying) return
            ensurePlaylistLoaded()
            if (currentState().playlist.isNotEmpty()) {
                startPlayback()
            }
        }
        EarTrainingPlaybackCommand.RESUME -> {
            if (currentState().isPlaying) return
            ensurePlaylistLoaded()
            val state = currentState()
            if (state.status == EarTrainingPlaybackStatus.IDLE &&
                !state.hasResumableCheckpoint &&
                state.currentIndex == 0
            ) {
                restoreCheckpointIfIdle()
            }
            if (currentState().playlist.isNotEmpty()) {
                startPlayback()
            }
        }
    }
}

/**
 * Minimal projection of [EarTrainingState] containing only the fields needed to render
 * AccentStudioScreen's quick-resume entry: playback status, playlist category, and progress.
 * Excludes high-frequency fields like [EarTrainingState.phase], status banners, and skip counts.
 */
internal data class EarTrainingQuickResumeSnapshot(
    val status: EarTrainingPlaybackStatus,
    val category: EarTrainingCategory,
    val currentIndex: Int,
    val totalCount: Int,
    val hasResumableCheckpoint: Boolean
) {
    val isPlaying: Boolean
        get() = status == EarTrainingPlaybackStatus.PLAYING

    val isPaused: Boolean
        get() = status == EarTrainingPlaybackStatus.PAUSED

    val displayIndex: Int
        get() = if (totalCount == 0) 0 else (currentIndex + 1).coerceIn(1, totalCount)
}

internal fun EarTrainingState.toQuickResumeSnapshot(): EarTrainingQuickResumeSnapshot =
    EarTrainingQuickResumeSnapshot(
        status = status,
        category = category,
        currentIndex = currentIndex,
        totalCount = totalCount,
        hasResumableCheckpoint = hasResumableCheckpoint
    )

data class EarTrainingCheckpointSummary(
    val category: EarTrainingCategory,
    val categoryLabel: String,
    val shuffleEnabled: Boolean,
    val currentIndex: Int,
    val displayIndex: Int,
    val totalCount: Int,
    val progressFraction: Float,
    val currentPhraseId: String?
)

data class EarTrainingPrimaryControlState(
    val action: EarTrainingPrimaryAction,
    /** Short action verb shown on the first line, e.g. "暂停播放". */
    val headline: String,
    /** Playlist context shown on its own line, e.g. "全部句集 · 第 1/25 句". */
    val detail: String?,
    val subtitle: String,
    val badgeText: String?,
    val progressFraction: Float,
    val showProgress: Boolean,
    val isPlaying: Boolean,
    val enabled: Boolean,
    val hasCheckpoint: Boolean,
    val needsCheckpointRestore: Boolean
) {
    val title: String
        get() = listOfNotNull(headline, detail).joinToString(" · ")
}

data class EarTrainingQuickResumeEntryState(
    val visible: Boolean,
    val label: String,
    val isPlaying: Boolean,
    val autoStartOnOpen: Boolean
)

fun earTrainingCategoryDisplayName(category: EarTrainingCategory): String = when (category) {
    EarTrainingCategory.ALL -> "全部句集"
    else -> category.labelZh
}

fun earTrainingCheckpointProgress(currentIndex: Int, totalCount: Int): Float {
    if (totalCount <= 0 || currentIndex < 0) return 0f
    val displayIndex = (currentIndex + 1).coerceIn(1, totalCount)
    return (displayIndex.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
}

/**
 * Pure, deterministic validation of a persisted [EarTrainingCheckpoint] against [allPhrases].
 * Applies the exact same validity rules as `resolveEarTrainingCheckpoint` without shuffling,
 * returning null whenever the checkpoint is absent, stale, out of bounds, or mismatched.
 */
fun resolveValidEarTrainingCheckpoint(
    checkpoint: EarTrainingCheckpoint?,
    allPhrases: List<PracticePhrase>
): EarTrainingCheckpointSummary? {
    if (checkpoint == null) return null
    if (checkpoint.playlistFingerprint.isBlank()) return null

    val canonicalPhrases = buildEarTrainingPlaylist(
        allPhrases = allPhrases,
        category = checkpoint.category,
        shuffle = false
    )
    if (canonicalPhrases.isEmpty()) return null

    val expectedFingerprint = earTrainingPlaylistFingerprint(canonicalPhrases)
    if (checkpoint.playlistFingerprint != expectedFingerprint) return null
    if (checkpoint.currentIndex !in canonicalPhrases.indices) return null

    val targetPhraseId = checkpoint.currentPhraseId
    if (targetPhraseId != null) {
        if (checkpoint.shuffleEnabled) {
            if (canonicalPhrases.none { it.id == targetPhraseId }) return null
        } else {
            if (canonicalPhrases[checkpoint.currentIndex].id != targetPhraseId) return null
        }
    }

    val totalCount = canonicalPhrases.size
    val displayIndex = (checkpoint.currentIndex + 1).coerceIn(1, totalCount)
    return EarTrainingCheckpointSummary(
        category = checkpoint.category,
        categoryLabel = earTrainingCategoryDisplayName(checkpoint.category),
        shuffleEnabled = checkpoint.shuffleEnabled,
        currentIndex = checkpoint.currentIndex,
        displayIndex = displayIndex,
        totalCount = totalCount,
        progressFraction = earTrainingCheckpointProgress(checkpoint.currentIndex, totalCount),
        currentPhraseId = targetPhraseId
    )
}

private fun playlistPositionDetail(categoryLabel: String, state: EarTrainingState): String =
    "$categoryLabel · 第 ${state.displayIndex}/${state.totalCount} 句"

private fun playingBadgeText(phase: EarTrainingPhase): String = when (phase) {
    EarTrainingPhase.LOADING_TTS -> "加载中"
    EarTrainingPhase.FOLLOW_PAUSE -> "跟读停顿"
    EarTrainingPhase.SLOW_PASS,
    EarTrainingPhase.NORMAL_PASS_1,
    EarTrainingPhase.NORMAL_PASS_2,
    EarTrainingPhase.IDLE -> "播放中"
}

private fun playingSubtitleText(phase: EarTrainingPhase): String = when (phase) {
    EarTrainingPhase.IDLE -> "准备播放 · 点击暂停"
    else -> "${phase.labelZh} · 点击暂停"
}

/**
 * Resolves the top primary control button state on EarTrainingScreen from live [EarTrainingState]
 * and persisted [EarTrainingCheckpoint], ensuring complete synchronization with playback controls.
 */
fun resolveEarTrainingPrimaryControlState(
    state: EarTrainingState,
    checkpoint: EarTrainingCheckpoint?,
    allPhrases: List<PracticePhrase>
): EarTrainingPrimaryControlState {
    val stateCategoryLabel = earTrainingCategoryDisplayName(state.category)

    if (state.isPlaying) {
        val hasPhrases = state.totalCount > 0
        return EarTrainingPrimaryControlState(
            action = EarTrainingPrimaryAction.PAUSE,
            headline = "暂停播放",
            detail = if (hasPhrases) playlistPositionDetail(stateCategoryLabel, state) else null,
            subtitle = playingSubtitleText(state.phase),
            badgeText = playingBadgeText(state.phase),
            progressFraction = earTrainingCheckpointProgress(state.currentIndex, state.totalCount),
            showProgress = hasPhrases,
            isPlaying = true,
            enabled = true,
            hasCheckpoint = hasPhrases,
            needsCheckpointRestore = false
        )
    }

    if (state.isPaused) {
        val hasPhrases = state.totalCount > 0
        return EarTrainingPrimaryControlState(
            action = EarTrainingPrimaryAction.RESUME_PAUSED,
            headline = "继续播放",
            detail = if (hasPhrases) playlistPositionDetail(stateCategoryLabel, state) else null,
            subtitle = "已暂停 · 点击继续当前句",
            badgeText = "已暂停",
            progressFraction = earTrainingCheckpointProgress(state.currentIndex, state.totalCount),
            showProgress = hasPhrases,
            isPlaying = false,
            enabled = hasPhrases,
            hasCheckpoint = hasPhrases,
            needsCheckpointRestore = false
        )
    }

    if (state.status == EarTrainingPlaybackStatus.IDLE) {
        if (state.hasResumableCheckpoint && state.totalCount > 0) {
            return EarTrainingPrimaryControlState(
                action = EarTrainingPrimaryAction.RESUME_CHECKPOINT,
                headline = "继续上次",
                detail = playlistPositionDetail(stateCategoryLabel, state),
                subtitle = if (state.shuffleEnabled) {
                    "随机听单 · 一键从上次断点开始播放"
                } else {
                    "一键从上次断点开始播放"
                },
                badgeText = "续播",
                progressFraction = earTrainingCheckpointProgress(state.currentIndex, state.totalCount),
                showProgress = true,
                isPlaying = false,
                enabled = true,
                hasCheckpoint = true,
                needsCheckpointRestore = false
            )
        }

        if (state.currentIndex == 0) {
            val summary = resolveValidEarTrainingCheckpoint(checkpoint, allPhrases)
            if (summary != null) {
                return EarTrainingPrimaryControlState(
                    action = EarTrainingPrimaryAction.RESUME_CHECKPOINT,
                    headline = "继续上次",
                    detail = "${summary.categoryLabel} · 第 ${summary.displayIndex}/${summary.totalCount} 句",
                    subtitle = if (summary.shuffleEnabled) {
                        "随机听单 · 一键从上次断点开始播放"
                    } else {
                        "一键从上次断点开始播放"
                    },
                    badgeText = "续播",
                    progressFraction = summary.progressFraction,
                    showProgress = true,
                    isPlaying = false,
                    enabled = true,
                    hasCheckpoint = true,
                    needsCheckpointRestore = true
                )
            }
        } else if (state.totalCount > 0) {
            return EarTrainingPrimaryControlState(
                action = EarTrainingPrimaryAction.RESUME_CHECKPOINT,
                headline = "继续上次",
                detail = playlistPositionDetail(stateCategoryLabel, state),
                subtitle = if (state.shuffleEnabled) {
                    "随机听单 · 一键从当前句开始播放"
                } else {
                    "一键从当前句开始播放"
                },
                badgeText = "续播",
                progressFraction = earTrainingCheckpointProgress(state.currentIndex, state.totalCount),
                showProgress = true,
                isPlaying = false,
                enabled = true,
                hasCheckpoint = true,
                needsCheckpointRestore = false
            )
        }
    }

    if (state.totalCount > 0) {
        val isCompleted = state.status == EarTrainingPlaybackStatus.COMPLETED
        return EarTrainingPrimaryControlState(
            action = EarTrainingPrimaryAction.START_PLAYING,
            headline = "开始磨耳朵",
            detail = "$stateCategoryLabel · 共 ${state.totalCount} 句",
            subtitle = if (isCompleted) "本轮已完成 · 点击重新开始" else "一键开始本单磨耳朵",
            badgeText = if (isCompleted) "再来一轮" else "开始",
            progressFraction = 0f,
            showProgress = false,
            isPlaying = false,
            enabled = true,
            hasCheckpoint = false,
            needsCheckpointRestore = false
        )
    }

    return EarTrainingPrimaryControlState(
        action = EarTrainingPrimaryAction.START_PLAYING,
        headline = "开始磨耳朵",
        detail = null,
        subtitle = "当前分类暂无可播放句子",
        badgeText = null,
        progressFraction = 0f,
        showProgress = false,
        isPlaying = false,
        enabled = false,
        hasCheckpoint = false,
        needsCheckpointRestore = false
    )
}

/**
 * Pure display state for the single-line "磨耳朵 · 继续上次" quick entry row on AccentStudioScreen.
 * Hidden automatically when there is no active session and no valid resumable checkpoint.
 */
fun resolveEarTrainingQuickResumeEntryState(
    state: EarTrainingState,
    checkpoint: EarTrainingCheckpoint?,
    allPhrases: List<PracticePhrase>
): EarTrainingQuickResumeEntryState = resolveEarTrainingQuickResumeEntryState(
    snapshot = state.toQuickResumeSnapshot(),
    checkpoint = checkpoint,
    allPhrases = allPhrases
)

internal fun resolveEarTrainingQuickResumeEntryState(
    snapshot: EarTrainingQuickResumeSnapshot,
    checkpoint: EarTrainingCheckpoint?,
    allPhrases: List<PracticePhrase>
): EarTrainingQuickResumeEntryState {
    val stateCategoryLabel = earTrainingCategoryDisplayName(snapshot.category)

    if (snapshot.isPlaying && snapshot.totalCount > 0) {
        return EarTrainingQuickResumeEntryState(
            visible = true,
            label = "磨耳朵 · 播放中 · $stateCategoryLabel · 第 ${snapshot.displayIndex}/${snapshot.totalCount} 句",
            isPlaying = true,
            autoStartOnOpen = false
        )
    }

    if (snapshot.isPaused && snapshot.totalCount > 0) {
        return EarTrainingQuickResumeEntryState(
            visible = true,
            label = "磨耳朵 · 继续上次 · $stateCategoryLabel · 第 ${snapshot.displayIndex}/${snapshot.totalCount} 句",
            isPlaying = false,
            autoStartOnOpen = true
        )
    }

    if (snapshot.status == EarTrainingPlaybackStatus.IDLE) {
        if (snapshot.hasResumableCheckpoint && snapshot.totalCount > 0) {
            return EarTrainingQuickResumeEntryState(
                visible = true,
                label = "磨耳朵 · 继续上次 · $stateCategoryLabel · 第 ${snapshot.displayIndex}/${snapshot.totalCount} 句",
                isPlaying = false,
                autoStartOnOpen = true
            )
        }
        if (snapshot.currentIndex == 0) {
            val summary = resolveValidEarTrainingCheckpoint(checkpoint, allPhrases)
            if (summary != null) {
                return EarTrainingQuickResumeEntryState(
                    visible = true,
                    label = "磨耳朵 · 继续上次 · ${summary.categoryLabel} · 第 ${summary.displayIndex}/${summary.totalCount} 句",
                    isPlaying = false,
                    autoStartOnOpen = true
                )
            }
        } else if (snapshot.totalCount > 0) {
            return EarTrainingQuickResumeEntryState(
                visible = true,
                label = "磨耳朵 · 继续上次 · $stateCategoryLabel · 第 ${snapshot.displayIndex}/${snapshot.totalCount} 句",
                isPlaying = false,
                autoStartOnOpen = true
            )
        }
    }

    return EarTrainingQuickResumeEntryState(
        visible = false,
        label = "",
        isPlaying = false,
        autoStartOnOpen = false
    )
}

/**
 * Derives AccentStudioScreen's quick-resume entry state inside the ViewModel layer,
 * filtering out high-frequency ear-training updates (such as phase transitions) via
 * projection + [distinctUntilChanged] so unrelated playback ticks do not recompose the screen.
 */
fun observeEarTrainingQuickResumeEntry(
    stateFlow: Flow<EarTrainingState>,
    checkpointFlow: Flow<EarTrainingCheckpoint?>,
    allPhrasesFlow: Flow<List<PracticePhrase>>
): Flow<EarTrainingQuickResumeEntryState> = combine(
    stateFlow.map { it.toQuickResumeSnapshot() }.distinctUntilChanged(),
    checkpointFlow.distinctUntilChanged(),
    allPhrasesFlow
) { snapshot, checkpoint, phrases ->
    resolveEarTrainingQuickResumeEntryState(
        snapshot = snapshot,
        checkpoint = checkpoint,
        allPhrases = phrases
    )
}.distinctUntilChanged()
