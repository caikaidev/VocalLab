package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PracticeSession
import java.util.Locale
import kotlin.random.Random

const val TYPING_MODE = "TYPING"
const val TYPING_ASSEMBLY_SCORE = 60
const val TYPING_BLANK_SCORE = 40

enum class StudioPracticeMode(val labelZh: String) {
    ACCENT("跟读"),
    TYPING("打字")
}

enum class TypingStep {
    ASSEMBLY,
    FILL_BLANK,
    COMPLETED
}

data class WordBlockTile(
    val id: Int,
    val text: String,
    val isDistractor: Boolean
)

data class BlankSelection(
    val word: String,
    val tokenIndex: Int,
    val range: IntRange,
    val maskedSentence: String,
    val isFromWeakWord: Boolean
)

data class AssemblyGrade(
    val isCorrect: Boolean,
    val firstMismatchIndex: Int? = null,
    val expectedWordAtMismatch: String? = null,
    val actualWordAtMismatch: String? = null,
    val wrongWords: List<String> = emptyList()
)

data class FillBlankGrade(
    val selectedOption: String,
    val correctWord: String,
    val isCorrect: Boolean,
    val wrongWords: List<String> = emptyList()
)

data class TypingExercise(
    val targetText: String,
    val chineseMeaning: String,
    val chunkWordCounts: List<Int>,
    val expectedWords: List<String>,
    val wordTiles: List<WordBlockTile>,
    val blankSelection: BlankSelection?,
    val blankOptions: List<String>
)

data class TypingSessionResult(
    val targetText: String,
    val transcript: String,
    val overallScore: Int,
    val assemblyCorrect: Boolean,
    val blankCorrect: Boolean,
    val summaryFeedback: String,
    val weakWords: List<String>
)

data class TypingPracticeUiState(
    val exercise: TypingExercise,
    val step: TypingStep = TypingStep.ASSEMBLY,
    val selectedTileIds: List<Int> = emptyList(),
    val assemblyGrade: AssemblyGrade? = null,
    val fillBlankGrade: FillBlankGrade? = null,
    val sessionResult: TypingSessionResult? = null,
    val sessionSaved: Boolean = false
) {
    val selectedTiles: List<WordBlockTile>
        get() {
            val byId = exercise.wordTiles.associateBy { it.id }
            return selectedTileIds.mapNotNull { byId[it] }
        }

    val canCheckAssembly: Boolean
        get() = step == TypingStep.ASSEMBLY &&
            exercise.expectedWords.isNotEmpty() &&
            selectedTileIds.size == exercise.expectedWords.size
}

data class ProfileVoiceStats(
    val voiceSessionCount: Int = 0,
    val avgScore: Int = 0,
    val bestScore: Int = 0,
    val recentTrendScores: List<Int> = emptyList()
)

internal val WORD_TOKEN_REGEX = Regex("[\\p{L}\\p{N}]+(?:['\u2019\\-][\\p{L}\\p{N}]+)*")

private val TYPING_STOP_WORDS: Set<String> = setOf(
    "a", "an", "the", "and", "or", "but", "if", "so", "as", "at", "by", "for", "from",
    "in", "into", "of", "on", "onto", "to", "with", "about", "than", "then", "that",
    "this", "these", "those", "it", "its", "i", "i'm", "you", "you're", "he", "she",
    "we", "we're", "they", "me", "my", "your", "our", "their", "him", "her", "us",
    "them", "is", "are", "was", "were", "be", "been", "being", "am", "do", "does",
    "did", "can", "could", "will", "would", "should", "may", "might", "must", "have",
    "has", "had", "not", "no", "just", "very", "too", "also", "there", "here", "when",
    "where", "what", "which", "who", "how", "all", "any", "some", "each", "more",
    "most", "much", "many", "such", "only", "own", "same", "other", "another", "few"
)

fun normalizeTypingToken(raw: String): String {
    return raw
        .trim()
        .replace('\u2019', '\'')
        .replace('\u2018', '\'')
        .trim { !it.isLetterOrDigit() }
        .lowercase(Locale.ROOT)
}

fun tokenizeSentenceForTyping(englishText: String): List<String> {
    if (englishText.isBlank()) return emptyList()
    return WORD_TOKEN_REGEX.findAll(englishText)
        .map { it.value }
        .toList()
}

private fun displaySurfaceForDistractor(token: String): String {
    if (token.length <= 1) return token.lowercase(Locale.ROOT)
    val hasInnerUppercase = token.drop(1).any { it.isUpperCase() }
    return if (hasInnerUppercase || token == "I" || token.startsWith("I'")) {
        token
    } else {
        token.lowercase(Locale.ROOT)
    }
}

/**
 * Extracts up to [count] distractor words from [corpusSentences] that do not appear in
 * [targetSentence] (or [excludeNormalized]). Pure and deterministic when given a seeded [random].
 */
fun extractDistractorWords(
    targetSentence: String,
    corpusSentences: List<String>,
    count: Int,
    excludeNormalized: Set<String> = emptySet(),
    random: Random = Random.Default
): List<String> {
    if (count <= 0) return emptyList()

    val forbidden = HashSet<String>(excludeNormalized.map(::normalizeTypingToken))
    for (token in tokenizeSentenceForTyping(targetSentence)) {
        val norm = normalizeTypingToken(token)
        if (norm.isNotEmpty()) forbidden.add(norm)
    }

    val preferred = LinkedHashMap<String, String>()
    val fallback = LinkedHashMap<String, String>()

    for (sentence in corpusSentences) {
        if (sentence.trim() == targetSentence.trim()) continue
        for (token in tokenizeSentenceForTyping(sentence)) {
            val norm = normalizeTypingToken(token)
            if (norm.isEmpty() || norm in forbidden) continue
            val surface = displaySurfaceForDistractor(token)
            val isPreferred = norm.length >= 3 &&
                norm.any { it.isLetter() } &&
                norm !in TYPING_STOP_WORDS
            if (isPreferred) {
                preferred.putIfAbsent(norm, surface)
            } else if (norm.any { it.isLetter() }) {
                fallback.putIfAbsent(norm, surface)
            }
        }
    }

    val result = mutableListOf<String>()
    val shuffledPreferred = preferred.values.toMutableList().apply { shuffle(random) }
    for (word in shuffledPreferred) {
        if (result.size >= count) break
        result.add(word)
    }
    if (result.size < count) {
        val shuffledFallback = fallback.values.toMutableList().apply { shuffle(random) }
        for (word in shuffledFallback) {
            if (result.size >= count) break
            result.add(word)
        }
    }
    return result
}

/**
 * Selects a single keyword to blank out from [englishText]:
 * 1. Priority: intersection with [activeWeakWords] (ordered by priority from WordMastery).
 * 2. Fallback: longest content word (excluding common stop words); if none, longest word overall.
 */
fun selectBlankWord(
    englishText: String,
    activeWeakWords: List<String>
): BlankSelection? {
    val matches = WORD_TOKEN_REGEX.findAll(englishText).toList()
    if (matches.isEmpty()) return null

    val normalizedWeakOrder = activeWeakWords
        .map(::normalizeTypingToken)
        .filter { it.isNotEmpty() }
        .distinct()

    for (weakNorm in normalizedWeakOrder) {
        val idx = matches.indexOfFirst { normalizeTypingToken(it.value) == weakNorm }
        if (idx >= 0) {
            val m = matches[idx]
            return BlankSelection(
                word = m.value,
                tokenIndex = idx,
                range = m.range,
                maskedSentence = englishText.replaceRange(m.range, "_____"),
                isFromWeakWord = true
            )
        }
    }

    val contentIndexed = matches.withIndex().filter { (_, match) ->
        val norm = normalizeTypingToken(match.value)
        norm.any { it.isLetter() } && norm !in TYPING_STOP_WORDS
    }
    val chosen = (contentIndexed.maxByOrNull { it.value.value.length }
        ?: matches.withIndex().maxByOrNull { it.value.value.length })
        ?: return null

    return BlankSelection(
        word = chosen.value.value,
        tokenIndex = chosen.index,
        range = chosen.value.range,
        maskedSentence = englishText.replaceRange(chosen.value.range, "_____"),
        isFromWeakWord = false
    )
}

fun generateTypingExercise(
    englishText: String,
    chineseMeaning: String,
    chunks: List<String>,
    corpusSentences: List<String>,
    activeWeakWords: List<String>,
    random: Random = Random.Default
): TypingExercise {
    val expectedWords = tokenizeSentenceForTyping(englishText)
    val assemblyDistractorCount = if (expectedWords.size <= 5) 1 else 2
    val assemblyDistractors = extractDistractorWords(
        targetSentence = englishText,
        corpusSentences = corpusSentences,
        count = assemblyDistractorCount,
        random = random
    )

    var nextId = 0
    val rawTiles = buildList {
        expectedWords.forEach { word ->
            add(WordBlockTile(id = nextId++, text = word, isDistractor = false))
        }
        assemblyDistractors.forEach { distractor ->
            add(WordBlockTile(id = nextId++, text = distractor, isDistractor = true))
        }
    }
    val shuffledTiles = rawTiles.shuffled(random)

    val blankSelection = selectBlankWord(englishText, activeWeakWords)
    val blankOptions = if (blankSelection != null) {
        val blankDistractors = extractDistractorWords(
            targetSentence = englishText,
            corpusSentences = corpusSentences,
            count = 3,
            excludeNormalized = setOf(normalizeTypingToken(blankSelection.word)),
            random = random
        )
        (listOf(blankSelection.word) + blankDistractors).shuffled(random)
    } else {
        emptyList()
    }

    val chunkCounts = chunks
        .map { tokenizeSentenceForTyping(it).size }
        .filter { it > 0 }

    return TypingExercise(
        targetText = englishText,
        chineseMeaning = chineseMeaning,
        chunkWordCounts = chunkCounts,
        expectedWords = expectedWords,
        wordTiles = shuffledTiles,
        blankSelection = blankSelection,
        blankOptions = blankOptions
    )
}

fun gradeWordAssembly(
    expectedWords: List<String>,
    selectedWords: List<String>
): AssemblyGrade {
    if (expectedWords.isEmpty()) {
        return AssemblyGrade(isCorrect = false)
    }

    val maxLen = maxOf(expectedWords.size, selectedWords.size)
    var firstMismatch: Int? = null
    val wrongWords = mutableListOf<String>()

    for (i in 0 until maxLen) {
        val expected = expectedWords.getOrNull(i)
        val actual = selectedWords.getOrNull(i)
        val matches = expected != null &&
            actual != null &&
            normalizeTypingToken(expected) == normalizeTypingToken(actual)
        if (!matches) {
            if (firstMismatch == null) {
                firstMismatch = i
            }
            if (expected != null) {
                wrongWords.add(expected)
            }
        }
    }

    if (firstMismatch == null) {
        return AssemblyGrade(isCorrect = true)
    }

    return AssemblyGrade(
        isCorrect = false,
        firstMismatchIndex = firstMismatch,
        expectedWordAtMismatch = expectedWords.getOrNull(firstMismatch),
        actualWordAtMismatch = selectedWords.getOrNull(firstMismatch),
        wrongWords = wrongWords.distinctBy(::normalizeTypingToken)
    )
}

fun gradeFillBlank(
    correctWord: String,
    selectedOption: String
): FillBlankGrade {
    val isCorrect = normalizeTypingToken(correctWord) == normalizeTypingToken(selectedOption)
    return FillBlankGrade(
        selectedOption = selectedOption,
        correctWord = correctWord,
        isCorrect = isCorrect,
        wrongWords = if (isCorrect) emptyList() else listOf(correctWord)
    )
}

fun computeTypingSessionResult(
    targetText: String,
    assembledWords: List<String>,
    assemblyGrade: AssemblyGrade,
    fillBlankGrade: FillBlankGrade?
): TypingSessionResult {
    val assemblyCorrect = assemblyGrade.isCorrect
    val blankCorrect = fillBlankGrade?.isCorrect ?: true
    val score = (if (assemblyCorrect) TYPING_ASSEMBLY_SCORE else 0) +
        (if (blankCorrect) TYPING_BLANK_SCORE else 0)

    val summary = "${if (assemblyCorrect) "拼句正确" else "拼句错误"} · ${if (blankCorrect) "填空正确" else "填空错误"}"
    val wrongWords = (assemblyGrade.wrongWords + fillBlankGrade?.wrongWords.orEmpty())
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy(::normalizeTypingToken)
        .take(15)

    return TypingSessionResult(
        targetText = targetText,
        transcript = assembledWords.joinToString(" "),
        overallScore = score,
        assemblyCorrect = assemblyCorrect,
        blankCorrect = blankCorrect,
        summaryFeedback = summary,
        weakWords = wrongWords
    )
}

/**
 * Computes pronunciation-side stats for ProfileScreen while strictly isolating TYPING sessions.
 */
fun computeProfileVoiceStats(sessions: List<PracticeSession>): ProfileVoiceStats {
    val voiceSessions = sessions.filter { it.mode != TYPING_MODE && !it.isCfTranscribeSession() }
    if (voiceSessions.isEmpty()) return ProfileVoiceStats()
    return ProfileVoiceStats(
        voiceSessionCount = voiceSessions.size,
        avgScore = voiceSessions.map { it.overallScore }.average().toInt(),
        bestScore = voiceSessions.maxOf { it.overallScore },
        recentTrendScores = voiceSessions.take(12).reversed().map { it.overallScore }
    )
}
