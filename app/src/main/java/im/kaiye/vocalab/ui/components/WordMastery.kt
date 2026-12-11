package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PracticeSession
import java.util.Locale

const val WORD_GRADUATION_SENTENCE_THRESHOLD = 3

data class WeakWordEntry(
    val word: String,
    val occurrenceCount: Int,
    val weakSentences: Set<String>,
    val correctSentences: Set<String>
)

data class WordMasterySummary(
    val activeWeakWords: List<WeakWordEntry> = emptyList(),
    val graduatedWords: Set<String> = emptySet()
) {
    val graduatedCount: Int get() = graduatedWords.size
    val activeWeakCount: Int get() = activeWeakWords.size
    val hasData: Boolean get() = graduatedCount > 0 || activeWeakCount > 0
}

private val MULTISPACE_REGEX = Regex("\\s+")

private data class NormalizedAccentSession(
    val targetText: String,
    val weakWordsList: List<String>,
    val weakWordSet: Set<String>,
    val weakWordMatchKeys: Set<List<String>>,
    val transcriptTokens: List<String>,
    val transcriptTokenSet: Set<String>
)

/**
 * Normalizes a weak word entry to lowercase while keeping internal apostrophes/hyphens
 * so displayed chips and TTS remain natural, while stripping surrounding whitespace/punctuation.
 */
fun normalizeWeakWord(raw: String): String {
    val normalized = raw
        .trim()
        .lowercase(Locale.ROOT)
        .replace('\u2019', '\'')
        .replace('\u2018', '\'')
        .trim { !it.isLetterOrDigit() }
        .replace(MULTISPACE_REGEX, " ")
    return if (normalized.any { it.isLetterOrDigit() }) normalized else ""
}

/**
 * Aggregates weak words across all ACCENT [PracticeSession] records and determines cross-sentence
 * graduation:
 * - Each weak word is normalized to lowercase and linked to the set of distinct `targetText`
 *   sentences where it appeared in `weakWords`.
 * - A session counts as correct evidence for a word when `targetText` is non-blank, the word does
 *   not appear in that session's `weakWords`, and that session's `transcript` contains the word
 *   (whole-word / token match).
 * - A word graduates once it has correct evidence in at least [graduationThreshold] distinct
 *   `targetText` sentences (default 3).
 */
fun computeWordMastery(
    sessions: List<PracticeSession>,
    graduationThreshold: Int = WORD_GRADUATION_SENTENCE_THRESHOLD
): WordMasterySummary {
    val threshold = graduationThreshold.coerceAtLeast(1)
    val accentSessions = sessions.filter { it.isGeminiAccentSession() }
    if (accentSessions.isEmpty()) return WordMasterySummary()

    val normalizedSessions = accentSessions.map { session ->
        val weakList = session.weakWords
            .map(::normalizeWeakWord)
            .filter { it.isNotEmpty() }
        val weakSet = weakList.toHashSet()
        val weakKeys = weakSet
            .map(::normalizeWordsForMatching)
            .filter { it.isNotEmpty() }
            .toHashSet()
        val transcriptTokens = normalizeWordsForMatching(session.transcript)
        NormalizedAccentSession(
            targetText = session.targetText.trim(),
            weakWordsList = weakList,
            weakWordSet = weakSet,
            weakWordMatchKeys = weakKeys,
            transcriptTokens = transcriptTokens,
            transcriptTokenSet = transcriptTokens.toHashSet()
        )
    }

    val occurrenceCounts = LinkedHashMap<String, Int>()
    val weakSentencesByWord = LinkedHashMap<String, MutableSet<String>>()

    for (session in normalizedSessions) {
        for (word in session.weakWordsList) {
            occurrenceCounts[word] = (occurrenceCounts[word] ?: 0) + 1
            val sentences = weakSentencesByWord.getOrPut(word) { linkedSetOf() }
            if (session.targetText.isNotEmpty()) {
                sentences.add(session.targetText)
            }
        }
    }

    if (occurrenceCounts.isEmpty()) return WordMasterySummary()

    val graduatedWords = linkedSetOf<String>()
    val activeWeak = mutableListOf<WeakWordEntry>()

    for ((word, count) in occurrenceCounts) {
        val matchTokens = normalizeWordsForMatching(word)
        val correctSentences = linkedSetOf<String>()

        if (matchTokens.isNotEmpty()) {
            for (session in normalizedSessions) {
                if (session.targetText.isEmpty()) continue
                if (word in session.weakWordSet || matchTokens in session.weakWordMatchKeys) continue

                val transcriptContainsWord = if (matchTokens.size == 1) {
                    matchTokens[0] in session.transcriptTokenSet
                } else {
                    containsTokenSubsequence(session.transcriptTokens, matchTokens)
                }
                if (transcriptContainsWord) {
                    correctSentences.add(session.targetText)
                }
            }
        }

        if (correctSentences.size >= threshold) {
            graduatedWords.add(word)
        } else {
            activeWeak.add(
                WeakWordEntry(
                    word = word,
                    occurrenceCount = count,
                    weakSentences = weakSentencesByWord[word].orEmpty().toSet(),
                    correctSentences = correctSentences.toSet()
                )
            )
        }
    }

    val sortedActive = activeWeak.sortedWith(
        compareByDescending<WeakWordEntry> { it.occurrenceCount }.thenBy { it.word }
    )

    return WordMasterySummary(
        activeWeakWords = sortedActive,
        graduatedWords = graduatedWords.toSet()
    )
}

private fun containsTokenSubsequence(haystack: List<String>, needle: List<String>): Boolean {
    if (needle.isEmpty() || needle.size > haystack.size) return false
    val lastStart = haystack.size - needle.size
    for (start in 0..lastStart) {
        var matched = true
        for (offset in needle.indices) {
            if (haystack[start + offset] != needle[offset]) {
                matched = false
                break
            }
        }
        if (matched) return true
    }
    return false
}
