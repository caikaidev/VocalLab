package im.kaiye.vocalab.data.audio

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.TtsEngineMode
import java.security.MessageDigest
import java.util.Locale
import kotlin.random.Random

enum class EarTrainingCategory(val labelZh: String, val level: PhraseLevel?) {
    ALL("全部", null),
    ANCHOR("每日锚点", PhraseLevel.ANCHOR),
    WORK("工作表达", PhraseLevel.WORK),
    IELTS("雅思口语", PhraseLevel.IELTS),
    DAILY("日常用话", PhraseLevel.DAILY),
    IMPORTED("导入语料", PhraseLevel.IMPORTED)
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

data class EarTrainingCheckpoint(
    val category: EarTrainingCategory,
    val shuffleEnabled: Boolean,
    val currentIndex: Int,
    val playlistFingerprint: String,
    val currentPhraseId: String? = null
)

interface EarTrainingCheckpointStorage {
    fun loadCheckpoint(): EarTrainingCheckpoint?
    fun saveCheckpoint(checkpoint: EarTrainingCheckpoint)
    fun clearCheckpoint()
}

object NoOpEarTrainingCheckpointStorage : EarTrainingCheckpointStorage {
    override fun loadCheckpoint(): EarTrainingCheckpoint? = null
    override fun saveCheckpoint(checkpoint: EarTrainingCheckpoint) {}
    override fun clearCheckpoint() {}
}

sealed interface CheckpointRestoreResult {
    data class Valid(
        val category: EarTrainingCategory,
        val shuffleEnabled: Boolean,
        val playlist: List<PracticePhrase>,
        val currentIndex: Int
    ) : CheckpointRestoreResult

    data object Invalid : CheckpointRestoreResult
}

data class EarTrainingState(
    val category: EarTrainingCategory = EarTrainingCategory.ALL,
    val shuffleEnabled: Boolean = false,
    val playlist: List<PracticePhrase> = emptyList(),
    val currentIndex: Int = 0,
    val status: EarTrainingPlaybackStatus = EarTrainingPlaybackStatus.IDLE,
    val phase: EarTrainingPhase = EarTrainingPhase.IDLE,
    val skippedCount: Int = 0,
    val lastSkipMessage: String? = null,
    val statusMessage: String? = null,
    val hasResumableCheckpoint: Boolean = false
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

/**
 * Persistent disk cache key for Ear Training phrase audio:
 * `engine:<ENGINE>|phrase:<phraseId>|<ACCENT>|<sha256_16(trimmedEnglishText)>[|raw-v2]`
 *
 * Includes `engine`, `phraseId`, `accentCode`, and a content hash of `englishText` so
 * different TTS engines never cross-serve cached audio and curriculum copy edits
 * invalidate stale cached audio automatically.
 */
fun earTrainingPhraseCacheKey(
    phraseId: String,
    accentCode: String,
    englishText: String,
    engine: TtsEngineMode = TtsEngineMode.GEMINI_TTS
): String {
    val normalizedEngine = engine.code.trim().uppercase(Locale.US)
    val normalizedId = phraseId.trim()
    val normalizedAccent = accentCode.trim().uppercase(Locale.US)
    val normalizedText = englishText.trim()
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(normalizedText.toByteArray(Charsets.UTF_8))
    val textHash = digest.take(8).joinToString("") { "%02x".format(it) }
    val key = "engine:$normalizedEngine|phrase:$normalizedId|$normalizedAccent|$textHash"
    // Pre-#103 Gemini files may contain spoken accent instructions. Both playback
    // and offline preload must skip them, without invalidating CF Relay downloads.
    return if (engine == TtsEngineMode.GEMINI_TTS) "$key|raw-v2" else key
}

/**
 * Deterministic fingerprint for a category's canonical (unshuffled) phrase list.
 * Encodes count, boundary IDs, and an FNV-1a 64-bit hash over all ordered phrase IDs
 * so any curriculum addition, deletion, rename, or reorder invalidates stale checkpoints.
 */
fun earTrainingPlaylistFingerprint(phrases: List<PracticePhrase>): String {
    if (phrases.isEmpty()) return ""
    var hash = 0xcbf29ce484222325uL
    val prime = 0x100000001b3uL
    for (phrase in phrases) {
        for (byte in phrase.id.toByteArray(Charsets.UTF_8)) {
            hash = hash xor (byte.toInt() and 0xff).toULong()
            hash *= prime
        }
        // Delimiter byte between phrase IDs to prevent boundary collisions
        hash = hash xor 0xffuL
        hash *= prime
    }
    return "${phrases.size}:${phrases.first().id}:${phrases.last().id}:${hash.toString(16)}"
}

/**
 * Validates a persisted [EarTrainingCheckpoint] against the current curriculum [allPhrases].
 * Returns [CheckpointRestoreResult.Invalid] if the category is empty, the playlist content
 * fingerprint no longer matches, [EarTrainingCheckpoint.currentIndex] is out of bounds, or
 * [EarTrainingCheckpoint.currentPhraseId] is missing / mismatched.
 */
fun resolveEarTrainingCheckpoint(
    checkpoint: EarTrainingCheckpoint?,
    allPhrases: List<PracticePhrase>,
    random: Random = Random.Default
): CheckpointRestoreResult {
    if (checkpoint == null) return CheckpointRestoreResult.Invalid
    if (checkpoint.playlistFingerprint.isBlank()) return CheckpointRestoreResult.Invalid

    val canonicalPhrases = buildEarTrainingPlaylist(
        allPhrases = allPhrases,
        category = checkpoint.category,
        shuffle = false
    )
    if (canonicalPhrases.isEmpty()) return CheckpointRestoreResult.Invalid

    val expectedFingerprint = earTrainingPlaylistFingerprint(canonicalPhrases)
    if (checkpoint.playlistFingerprint != expectedFingerprint) {
        return CheckpointRestoreResult.Invalid
    }
    if (checkpoint.currentIndex !in canonicalPhrases.indices) {
        return CheckpointRestoreResult.Invalid
    }

    val restoredPlaylist = if (checkpoint.shuffleEnabled) {
        val shuffled = buildEarTrainingPlaylist(
            allPhrases = allPhrases,
            category = checkpoint.category,
            shuffle = true,
            random = random
        ).toMutableList()
        val targetPhraseId = checkpoint.currentPhraseId
        if (targetPhraseId != null) {
            val foundIdx = shuffled.indexOfFirst { it.id == targetPhraseId }
            if (foundIdx < 0) return CheckpointRestoreResult.Invalid
            if (foundIdx != checkpoint.currentIndex) {
                val tmp = shuffled[checkpoint.currentIndex]
                shuffled[checkpoint.currentIndex] = shuffled[foundIdx]
                shuffled[foundIdx] = tmp
            }
        }
        shuffled.toList()
    } else {
        val targetPhraseId = checkpoint.currentPhraseId
        if (targetPhraseId != null && canonicalPhrases[checkpoint.currentIndex].id != targetPhraseId) {
            return CheckpointRestoreResult.Invalid
        }
        canonicalPhrases
    }

    return CheckpointRestoreResult.Valid(
        category = checkpoint.category,
        shuffleEnabled = checkpoint.shuffleEnabled,
        playlist = restoredPlaylist,
        currentIndex = checkpoint.currentIndex
    )
}
