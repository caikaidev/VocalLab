package im.kaiye.vocalab.data.audio

import java.util.Locale
import kotlin.math.roundToLong

/**
 * A displayable word token within a sentence, preserving exact character bounds
 * so TTS word-boundary callbacks (`UtteranceProgressListener.onRangeStart`) map
 * directly onto the rendered word.
 */
data class KaraokeWordToken(
    val index: Int,
    val displayText: String,
    val cleanWord: String,
    val startChar: Int,
    val endChar: Int
)

/**
 * Start/end timing window for [wordIndex] in 1.0x base media milliseconds.
 */
data class KaraokeWordTiming(
    val wordIndex: Int,
    val startMs: Long,
    val endMs: Long
)

private val WHITESPACE_RUN_REGEX = Regex("\\S+")
private val VOWEL_GROUP_REGEX = Regex("[aeiouyAEIOUY]+")
private val LETTER_DIGIT_REGEX = Regex("[A-Za-z0-9]")

/**
 * Splits a sentence into displayable word tokens while preserving exact character offsets.
 */
fun tokenizeSentenceWords(sentence: String): List<KaraokeWordToken> {
    if (sentence.isBlank()) return emptyList()
    return WHITESPACE_RUN_REGEX.findAll(sentence).mapIndexed { index, match ->
        val display = match.value
        val clean = display
            .trim { !it.isLetterOrDigit() && it != '\'' && it != '\u2019' && it != '-' }
            .lowercase(Locale.ROOT)
        KaraokeWordToken(
            index = index,
            displayText = display,
            cleanWord = clean,
            startChar = match.range.first,
            endChar = match.range.last + 1
        )
    }.toList()
}

/**
 * Estimates spoken weight for a word token combining syllable count, character length,
 * and trailing punctuation pause so short function words ("a", "to") move faster and
 * long content words / clause boundaries hold naturally.
 */
internal fun wordPhoneticWeight(token: KaraokeWordToken): Double {
    val lettersOnly = token.cleanWord.replace(Regex("[^a-z0-9]"), "")
    val charCount = lettersOnly.length.coerceAtLeast(1)
    var syllables = VOWEL_GROUP_REGEX.findAll(lettersOnly).count()
    if (lettersOnly.length > 3 && lettersOnly.endsWith("e") && !lettersOnly.endsWith("le")) {
        syllables -= 1
    }
    syllables = syllables.coerceAtLeast(1)

    val spokenWeight = (0.55 * syllables + 0.45 * (charCount / 3.2)).coerceIn(0.45, 3.8)
    val lastChar = token.displayText.lastOrNull()
    val pauseWeight = when (lastChar) {
        ',', ';', ':' -> 0.70
        '.', '!', '?' -> 1.05
        '\u2014', '-' -> 0.35
        else -> 0.0
    }
    return spokenWeight + pauseWeight
}

/**
 * Estimates natural English speech duration in milliseconds for [tokens] at [speed].
 * Uses ~155 WPM baseline calibrated against syllable/punctuation weights.
 */
fun estimateSentenceDurationMs(
    tokens: List<KaraokeWordToken>,
    speed: Float = 1.0f
): Long {
    if (tokens.isEmpty()) return 0L
    val safeSpeed = speed.coerceIn(SpeechSpeed.SLOW.rate, SpeechSpeed.NORMAL.rate)
    val totalWeight = tokens.sumOf(::wordPhoneticWeight)
    // Average English word weight is ~1.35 -> ~380ms per average word at 1.0x (~158 WPM).
    val baseMs = (totalWeight * 285.0).roundToLong().coerceAtLeast(650L)
    return (baseMs / safeSpeed).roundToLong().coerceAtLeast(450L)
}

/**
 * Distributes [totalDurationMs] (in 1.0x media time or scaled playback time) across [tokens]
 * proportionally to phonetic/punctuation weights so every millisecond maps to exactly one word.
 */
fun buildWordTimings(
    tokens: List<KaraokeWordToken>,
    totalDurationMs: Long
): List<KaraokeWordTiming> {
    if (tokens.isEmpty()) return emptyList()
    val safeDuration = totalDurationMs.coerceAtLeast(tokens.size.toLong())
    val weights = tokens.map(::wordPhoneticWeight)
    val weightSum = weights.sum().coerceAtLeast(0.001)

    var cumulativeWeight = 0.0
    var cursorMs = 0L
    return tokens.mapIndexed { idx, token ->
        cumulativeWeight += weights[idx]
        val endMs = if (idx == tokens.lastIndex) {
            safeDuration
        } else {
            ((cumulativeWeight / weightSum) * safeDuration).roundToLong()
                .coerceIn(cursorMs, safeDuration)
        }
        val timing = KaraokeWordTiming(
            wordIndex = token.index,
            startMs = cursorMs,
            endMs = endMs
        )
        cursorMs = endMs
        timing
    }
}

/**
 * Resolves the active word index for [positionMs] within [timings].
 * Returns `-1` when [timings] is empty or [positionMs] is negative.
 */
fun resolveActiveWordIndex(
    timings: List<KaraokeWordTiming>,
    positionMs: Long
): Int {
    if (timings.isEmpty() || positionMs < 0L) return -1
    var lo = 0
    var hi = timings.lastIndex
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val item = timings[mid]
        when {
            positionMs < item.startMs -> hi = mid - 1
            positionMs >= item.endMs && mid < timings.lastIndex -> lo = mid + 1
            else -> return item.wordIndex
        }
    }
    return timings.last().wordIndex
}

/**
 * Maps TTS `onRangeStart(start, end)` character offsets onto the matching word token index.
 */
fun resolveWordIndexForCharRange(
    tokens: List<KaraokeWordToken>,
    startChar: Int,
    endChar: Int
): Int? {
    if (tokens.isEmpty() || startChar < 0) return null
    val effectiveEnd = maxOf(endChar, startChar + 1)
    // Prefer direct range overlap.
    tokens.firstOrNull { token ->
        token.startChar < effectiveEnd && token.endChar > startChar
    }?.let { return it.index }
    // Fallback to nearest token starting at or before startChar.
    return tokens.lastOrNull { it.startChar <= startChar }?.index ?: tokens.first().index
}
