package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PracticeSession
import java.util.Locale
import kotlin.math.roundToInt

const val INTELLIGIBLE_THRESHOLD = 0.9f
const val CF_TRANSCRIBE_SESSION_MARKER = "【临时模式 · CF 识别】"
const val DAILY_PASSAGE_SESSION_MARKER = "【每日精听 · 打卡】"

fun PracticeSession.isCfTranscribeSession(): Boolean =
    mode == "ACCENT" && summaryFeedback.startsWith(CF_TRANSCRIBE_SESSION_MARKER)

fun PracticeSession.isLocalShadowing(): Boolean =
    mode == "ACCENT" && summaryFeedback == "【本地跟读 · 未评分】" && overallScore == 0 && transcript.isEmpty()

fun PracticeSession.isDailyPassageSession(): Boolean =
    mode == "ACCENT" && summaryFeedback.startsWith(DAILY_PASSAGE_SESSION_MARKER)

fun PracticeSession.isGeminiAccentSession(): Boolean =
    mode == "ACCENT" && !isCfTranscribeSession() && !isLocalShadowing() && !isDailyPassageSession()

data class IntelligibilityResult(
    val matchedWords: Int,
    val totalWords: Int,
    val ratio: Float
) {
    val isUnderstood: Boolean
        get() = totalWords > 0 && matchedWords * 10L >= totalWords * 9L

    val percent: Int
        get() = (ratio * 100f).roundToInt().coerceIn(0, 100)
}

data class WordDiffToken(
    val word: String,
    val matched: Boolean
)

data class IntelligibilityDiffResult(
    val intelligibility: IntelligibilityResult,
    val wordDiffs: List<WordDiffToken>
) {
    val percent: Int
        get() = intelligibility.percent

    val isUnderstood: Boolean
        get() = intelligibility.isUnderstood

    val unmatchedWords: List<String>
        get() = wordDiffs.filter { !it.matched }.map { it.word }
}

private val NON_WORD_CHAR_REGEX = Regex("[^\\p{L}\\p{N}]+")
private val SURFACE_WORD_TOKEN_REGEX = Regex("[\\p{L}\\p{N}'\\u2019\\u2018]+")

/**
 * Normalizes text into lowercase word tokens:
 * 1. Lowercases using [Locale.ROOT].
 * 2. Strips straight and curly apostrophes so contractions ("I'm", "doesn't") stay single tokens.
 * 3. Replaces remaining punctuation/symbols with spaces and collapses whitespace.
 */
fun normalizeWordsForMatching(text: String): List<String> {
    if (text.isBlank()) return emptyList()
    val lowered = text
        .lowercase(Locale.ROOT)
        .replace("'", "")
        .replace("\u2019", "")
        .replace("\u2018", "")
    val cleaned = NON_WORD_CHAR_REGEX.replace(lowered, " ").trim()
    if (cleaned.isEmpty()) return emptyList()
    return cleaned.split(' ')
}

private fun extractSurfaceAndNormalizedWords(text: String): List<Pair<String, String>> {
    if (text.isBlank()) return emptyList()
    val result = mutableListOf<Pair<String, String>>()
    for (match in SURFACE_WORD_TOKEN_REGEX.findAll(text)) {
        val surface = match.value.trim('\'', '\u2019', '\u2018')
        val normalized = normalizeWordsForMatching(surface).firstOrNull() ?: continue
        result.add(surface to normalized)
    }
    return result
}

/**
 * Computes word-level intelligibility between [targetText] and ASR [transcript].
 * Returns `null` when [transcript] is empty/blank or [targetText] has no matchable words.
 * Uses Longest Common Subsequence (LCS) over normalized words so omitted or extra words
 * do not shift-mismatch subsequent words.
 */
fun computeIntelligibility(
    targetText: String,
    transcript: String
): IntelligibilityResult? {
    if (transcript.isBlank()) return null

    val targetWords = normalizeWordsForMatching(targetText)
    if (targetWords.isEmpty()) return null

    val transcriptWords = normalizeWordsForMatching(transcript)
    val matchedMask = computeLcsMatchedTargetMask(targetWords, transcriptWords)
    val matched = matchedMask.count { it }
    val total = targetWords.size
    val ratio = matched.toFloat() / total.toFloat()

    return IntelligibilityResult(
        matchedWords = matched,
        totalWords = total,
        ratio = ratio
    )
}

/**
 * Computes intelligibility and per-word match status using the exact same LCS alignment
 * as [computeIntelligibility], so CF temporary scoring and Gemini intelligibility share
 * one single source of truth.
 */
fun computeIntelligibilityDiff(
    targetText: String,
    transcript: String
): IntelligibilityDiffResult? {
    if (transcript.isBlank()) return null

    val surfacePairs = extractSurfaceAndNormalizedWords(targetText)
    if (surfacePairs.isEmpty()) return null

    val targetWords = surfacePairs.map { it.second }
    val transcriptWords = normalizeWordsForMatching(transcript)
    val matchedMask = computeLcsMatchedTargetMask(targetWords, transcriptWords)
    val matchedCount = matchedMask.count { it }
    val total = targetWords.size
    val ratio = matchedCount.toFloat() / total.toFloat()

    val diffs = surfacePairs.mapIndexed { index, (surface, _) ->
        WordDiffToken(
            word = surface,
            matched = matchedMask[index]
        )
    }

    return IntelligibilityDiffResult(
        intelligibility = IntelligibilityResult(
            matchedWords = matchedCount,
            totalWords = total,
            ratio = ratio
        ),
        wordDiffs = diffs
    )
}

private fun computeLcsMatchedTargetMask(
    target: List<String>,
    transcript: List<String>
): BooleanArray {
    val n = target.size
    val m = transcript.size
    val matched = BooleanArray(n)
    if (n == 0 || m == 0) return matched

    val dp = Array(n + 1) { IntArray(m + 1) }
    for (i in 1..n) {
        val targetWord = target[i - 1]
        for (j in 1..m) {
            dp[i][j] = if (targetWord == transcript[j - 1]) {
                dp[i - 1][j - 1] + 1
            } else {
                maxOf(dp[i - 1][j], dp[i][j - 1])
            }
        }
    }

    var i = n
    var j = m
    while (i > 0 && j > 0) {
        if (target[i - 1] == transcript[j - 1]) {
            matched[i - 1] = true
            i -= 1
            j -= 1
        } else if (dp[i - 1][j] >= dp[i][j - 1]) {
            i -= 1
        } else {
            j -= 1
        }
    }
    return matched
}
