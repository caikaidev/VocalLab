package com.example.ui.components

import java.util.Locale

const val INTELLIGIBLE_THRESHOLD = 0.9f

data class IntelligibilityResult(
    val matchedWords: Int,
    val totalWords: Int,
    val ratio: Float
) {
    val isUnderstood: Boolean
        get() = totalWords > 0 && matchedWords * 10L >= totalWords * 9L
}

private val NON_WORD_CHAR_REGEX = Regex("[^\\p{L}\\p{N}]+")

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
    val matched = longestCommonSubsequenceLength(targetWords, transcriptWords)
    val total = targetWords.size
    val ratio = matched.toFloat() / total.toFloat()

    return IntelligibilityResult(
        matchedWords = matched,
        totalWords = total,
        ratio = ratio
    )
}

private fun longestCommonSubsequenceLength(
    target: List<String>,
    transcript: List<String>
): Int {
    if (target.isEmpty() || transcript.isEmpty()) return 0
    val cols = transcript.size
    var prev = IntArray(cols + 1)
    var curr = IntArray(cols + 1)

    for (i in target.indices) {
        val targetWord = target[i]
        curr[0] = 0
        for (j in transcript.indices) {
            curr[j + 1] = if (targetWord == transcript[j]) {
                prev[j] + 1
            } else {
                maxOf(prev[j + 1], curr[j])
            }
        }
        val tmp = prev
        prev = curr
        curr = tmp
    }
    return prev[cols]
}
