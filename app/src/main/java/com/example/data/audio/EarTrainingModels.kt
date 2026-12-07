package com.example.data.audio

import com.example.data.model.PhraseLevel
import com.example.data.model.PracticePhrase
import kotlin.random.Random

enum class EarTrainingCategory(val labelZh: String, val level: PhraseLevel?) {
    ALL("全部", null),
    ANCHOR("每日锚点", PhraseLevel.ANCHOR),
    WORK("工作表达", PhraseLevel.WORK),
    IELTS("雅思口语", PhraseLevel.IELTS),
    DAILY("日常用话", PhraseLevel.DAILY)
}

enum class EarTrainingPhase(val labelZh: String) {
    IDLE("准备就绪"),
    LOADING_TTS("正在加载语音…"),
    SLOW_PASS("慢速 0.8x · 第 1 遍"),
    FOLLOW_PAUSE("跟读停顿（3 秒）"),
    NORMAL_PASS_1("常速 1.0x · 第 1 遍"),
    NORMAL_PASS_2("常速 1.0x · 第 2 遍")
}

enum class EarTrainingPlaybackStatus {
    IDLE,
    PLAYING,
    PAUSED,
    COMPLETED
}

/**
 * Rhythm timing constants for each phrase in Ear Training mode:
 * 1) 0.8x slow pass (1 time)
 * 2) Fixed 3.0s follow-along pause (FOLLOW_ALONG_PAUSE_MS) so learners have a clear, perceptible
 *    window to shadow aloud without looking at the screen
 * 3) 1.0x normal pass (2 times), separated by a brief 0.6s gap (REPEAT_GAP_MS)
 * 4) Brief 0.8s transition gap (NEXT_PHRASE_GAP_MS) before advancing to the next phrase
 */
data class EarTrainingRhythmConfig(
    val slowSpeed: Float = 0.8f,
    val normalSpeed: Float = 1.0f,
    val followAlongPauseMs: Long = 3_000L,
    val repeatGapMs: Long = 600L,
    val nextPhraseGapMs: Long = 800L
)

data class EarTrainingState(
    val category: EarTrainingCategory = EarTrainingCategory.ALL,
    val shuffleEnabled: Boolean = false,
    val playlist: List<PracticePhrase> = emptyList(),
    val currentIndex: Int = 0,
    val status: EarTrainingPlaybackStatus = EarTrainingPlaybackStatus.IDLE,
    val phase: EarTrainingPhase = EarTrainingPhase.IDLE,
    val skippedCount: Int = 0,
    val lastSkipMessage: String? = null,
    val statusMessage: String? = null
) {
    val totalCount: Int
        get() = playlist.size

    val currentPhrase: PracticePhrase?
        get() = playlist.getOrNull(currentIndex)

    val displayIndex: Int
        get() = if (playlist.isEmpty()) 0 else (currentIndex + 1).coerceIn(1, playlist.size)

    val isPlaying: Boolean
        get() = status == EarTrainingPlaybackStatus.PLAYING

    val isPaused: Boolean
        get() = status == EarTrainingPlaybackStatus.PAUSED

    val isActive: Boolean
        get() = status == EarTrainingPlaybackStatus.PLAYING || status == EarTrainingPlaybackStatus.PAUSED

    val hasPrevious: Boolean
        get() = playlist.isNotEmpty() && currentIndex > 0

    val hasNext: Boolean
        get() = playlist.isNotEmpty() && currentIndex < playlist.lastIndex
}

fun buildEarTrainingPlaylist(
    allPhrases: List<PracticePhrase>,
    category: EarTrainingCategory,
    shuffle: Boolean,
    random: Random = Random.Default
): List<PracticePhrase> {
    val filtered = if (category.level == null) {
        allPhrases
    } else {
        allPhrases.filter { it.level == category.level }
    }
    return if (shuffle && filtered.size > 1) {
        filtered.shuffled(random)
    } else {
        filtered
    }
}

fun earTrainingTtsCacheKey(accentCode: String, englishText: String): String =
    "$accentCode|${englishText.trim()}"
