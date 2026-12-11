package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.core.VocabularyEntry
import im.kaiye.vocalab.core.VocabularyMasteryState
import im.kaiye.vocalab.core.masteryStateOf
import im.kaiye.vocalab.core.normalizeVocabularyWordKey
import im.kaiye.vocalab.data.model.PracticePhrase
import java.util.Locale
import kotlin.random.Random

const val VOCABULARY_STUDY_BATCH_SIZE = 5
const val VOCABULARY_QUIZ_OPTION_COUNT = 4

/**
 * Pure word selection rule for T44:
 * - Excludes MASTERED entries (they exit regular sessions until manually reset to LEARNING).
 * - Orders unmastered words by collection time ascending (oldest first, so older words finish first),
 *   tie-broken deterministically by normalized word key.
 * - Takes at most [maxWords] (default 5).
 */
fun selectVocabularyStudyBatch(
    entries: List<VocabularyEntry>,
    maxWords: Int = VOCABULARY_STUDY_BATCH_SIZE
): List<VocabularyEntry> {
    if (maxWords <= 0 || entries.isEmpty()) return emptyList()
    return entries
        .filter { entry ->
            entry.word.isNotBlank() && masteryStateOf(entry.mastery) != VocabularyMasteryState.MASTERED
        }
        .sortedWith(
            compareBy<VocabularyEntry> { it.createdAt }
                .thenBy { normalizeVocabularyWordKey(it.word) }
        )
        .take(maxWords)
}

fun hasLearnableVocabulary(entries: List<VocabularyEntry>): Boolean =
    entries.any { it.word.isNotBlank() && masteryStateOf(it.mastery) != VocabularyMasteryState.MASTERED }

private val FALLBACK_MEANING_POOL: List<String> = listOf(
    "直接调用接口",
    "理解底层实现",
    "处理复杂任务",
    "持续评估迭代",
    "结构化输出",
    "澄清与说明",
    "截止日期",
    "日程安排",
    "优先级排序",
    "权衡与取舍",
    "性能瓶颈",
    "核心假设",
    "简明摘要",
    "依赖关系",
    "稳定可靠",
    "易于维护"
)

private val FALLBACK_ENGLISH_DISTRACTORS: List<String> = listOf(
    "framework",
    "developer",
    "pattern",
    "schedule",
    "deadline",
    "summary",
    "context",
    "feature",
    "process",
    "measure",
    "clarify",
    "concise"
)

private fun normalizeMeaningKey(raw: String): String =
    raw.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

private fun deterministicSeedFor(word: String, salt: Int, sessionSeed: Long): Long {
    var hash = 1125899906842597L xor sessionSeed
    val key = normalizeVocabularyWordKey(word)
    for (ch in key) {
        hash = hash * 31L + ch.code.toLong()
    }
    return hash * 31L + salt.toLong()
}

data class MeaningQuizQuestion(
    val word: String,
    val ipa: String,
    val correctMeaning: String,
    val options: List<String>
)

data class MeaningQuizGrade(
    val selectedOption: String,
    val correctMeaning: String,
    val isCorrect: Boolean
)

/**
 * Deterministically extracts up to [count] distractor meanings for [target]:
 * 1. Priority: meanings of other entries in [allEntries].
 * 2. Fallback: textbook meanings from [curriculumPhrases] (titleZh, then chineseMeaning).
 * 3. Safety fallback: built-in curriculum-aligned short meanings so 4 choices are always available.
 */
fun extractMeaningDistractors(
    target: VocabularyEntry,
    allEntries: List<VocabularyEntry>,
    curriculumPhrases: List<PracticePhrase>,
    count: Int = VOCABULARY_QUIZ_OPTION_COUNT - 1,
    random: Random = Random(0L)
): List<String> {
    if (count <= 0) return emptyList()

    val targetWordKey = normalizeVocabularyWordKey(target.word)
    val correctKey = normalizeMeaningKey(target.meaning.ifBlank { target.word })
    val usedKeys = HashSet<String>().apply { add(correctKey) }
    val result = mutableListOf<String>()

    fun takeFromPool(candidates: List<String>) {
        if (result.size >= count) return
        val unique = LinkedHashMap<String, String>()
        for (raw in candidates) {
            val cleaned = raw.trim()
            if (cleaned.isEmpty()) continue
            val key = normalizeMeaningKey(cleaned)
            if (key.isNotEmpty() && key !in usedKeys) {
                unique.putIfAbsent(key, cleaned)
            }
        }
        val shuffled = unique.entries.toMutableList().apply { shuffle(random) }
        for ((key, value) in shuffled) {
            if (result.size >= count) break
            if (usedKeys.add(key)) {
                result.add(value)
            }
        }
    }

    // 1. Other vocabulary book entries first
    val vocabMeanings = allEntries
        .filter { normalizeVocabularyWordKey(it.word) != targetWordKey }
        .map { it.meaning.trim() }
        .filter { it.isNotEmpty() }
    takeFromPool(vocabMeanings)

    // 2. Textbook phrase short meanings (titleZh) and full meanings (chineseMeaning)
    if (result.size < count) {
        takeFromPool(curriculumPhrases.map { it.titleZh })
    }
    if (result.size < count) {
        takeFromPool(curriculumPhrases.map { it.chineseMeaning })
    }

    // 3. Built-in textbook-aligned fallback meanings
    if (result.size < count) {
        takeFromPool(FALLBACK_MEANING_POOL)
    }

    return result
}

fun buildMeaningQuiz(
    target: VocabularyEntry,
    allEntries: List<VocabularyEntry>,
    curriculumPhrases: List<PracticePhrase>,
    sessionSeed: Long = 0L
): MeaningQuizQuestion {
    val seed = deterministicSeedFor(target.word, salt = 101, sessionSeed = sessionSeed)
    val random = Random(seed)
    val correctMeaning = target.meaning.trim().ifEmpty { target.word.trim() }
    val distractors = extractMeaningDistractors(
        target = target,
        allEntries = allEntries,
        curriculumPhrases = curriculumPhrases,
        count = VOCABULARY_QUIZ_OPTION_COUNT - 1,
        random = random
    )
    val options = (listOf(correctMeaning) + distractors).shuffled(random)
    return MeaningQuizQuestion(
        word = target.word,
        ipa = target.ipa,
        correctMeaning = correctMeaning,
        options = options
    )
}

fun gradeMeaningQuiz(
    correctMeaning: String,
    selectedOption: String
): MeaningQuizGrade {
    val isCorrect = normalizeMeaningKey(correctMeaning) == normalizeMeaningKey(selectedOption)
    return MeaningQuizGrade(
        selectedOption = selectedOption,
        correctMeaning = correctMeaning,
        isCorrect = isCorrect
    )
}

data class SentenceBlankQuestion(
    val sourceSentence: String,
    val maskedSentence: String,
    val hintMeaning: String,
    val correctWord: String,
    val options: List<String>
)

/**
 * Deterministically builds Stage 3 (source sentence fill-in-the-blank 4-choice)
 * reusing TypingPracticeModel's blanking and distractor extraction semantics.
 */
fun buildSentenceBlankQuiz(
    target: VocabularyEntry,
    allEntries: List<VocabularyEntry>,
    curriculumPhrases: List<PracticePhrase>,
    sessionSeed: Long = 0L
): SentenceBlankQuestion {
    val seed = deterministicSeedFor(target.word, salt = 202, sessionSeed = sessionSeed)
    val random = Random(seed)
    val rawSentence = target.sourceSentence.trim()
    val selection = if (rawSentence.isNotEmpty()) {
        selectBlankWord(
            englishText = rawSentence,
            activeWeakWords = listOf(target.word)
        )
    } else {
        null
    }

    val effectiveSentence = rawSentence.ifEmpty { target.word.trim() }
    val correctWord = selection?.word ?: target.word.trim()
    val maskedSentence = selection?.maskedSentence ?: "_____"

    val corpusSentences = buildList {
        allEntries.forEach { entry ->
            if (normalizeVocabularyWordKey(entry.word) != normalizeVocabularyWordKey(target.word)) {
                if (entry.word.isNotBlank()) add(entry.word)
                if (entry.sourceSentence.isNotBlank()) add(entry.sourceSentence)
            }
        }
        curriculumPhrases.forEach { phrase ->
            if (phrase.englishText.isNotBlank()) add(phrase.englishText)
        }
    }

    val excludeSet = setOf(normalizeTypingToken(correctWord))
    val extracted = extractDistractorWords(
        targetSentence = effectiveSentence,
        corpusSentences = corpusSentences,
        count = VOCABULARY_QUIZ_OPTION_COUNT - 1,
        excludeNormalized = excludeSet,
        random = random
    ).toMutableList()

    if (extracted.size < VOCABULARY_QUIZ_OPTION_COUNT - 1) {
        val forbidden = HashSet<String>().apply {
            add(normalizeTypingToken(correctWord))
            extracted.forEach { add(normalizeTypingToken(it)) }
            tokenizeSentenceForTyping(effectiveSentence).forEach { add(normalizeTypingToken(it)) }
        }
        val fallbackPool = FALLBACK_ENGLISH_DISTRACTORS
            .filter { normalizeTypingToken(it) !in forbidden }
            .shuffled(random)
        for (word in fallbackPool) {
            if (extracted.size >= VOCABULARY_QUIZ_OPTION_COUNT - 1) break
            extracted.add(word)
        }
    }

    val options = (listOf(correctWord) + extracted).shuffled(random)
    return SentenceBlankQuestion(
        sourceSentence = effectiveSentence,
        maskedSentence = maskedSentence,
        hintMeaning = target.meaning.trim(),
        correctWord = correctWord,
        options = options
    )
}

enum class VocabularyStudyStage(val stepNumber: Int, val labelZh: String) {
    RECOGNIZE(1, "认识"),
    MEANING_QUIZ(2, "辨义"),
    SENTENCE_BLANK(3, "挖空"),
    SHADOW_READ(4, "跟读"),
    SUMMARY(5, "总结")
}

data class VocabularyStudyItemResult(
    val entry: VocabularyEntry,
    val meaningCorrect: Boolean,
    val blankCorrect: Boolean,
    val shadowRecorded: Boolean,
    val passed: Boolean,
    val resultingState: VocabularyMasteryState,
    val newlyMastered: Boolean
)

data class VocabularyStudyItem(
    val entry: VocabularyEntry,
    val meaningQuiz: MeaningQuizQuestion,
    val blankQuiz: SentenceBlankQuestion,
    val meaningGrade: MeaningQuizGrade? = null,
    val blankGrade: FillBlankGrade? = null,
    val shadowRecorded: Boolean = false
) {
    val passedAllGradedStages: Boolean
        get() = meaningGrade?.isCorrect == true && blankGrade?.isCorrect == true
}

data class VocabularyStudySession(
    val items: List<VocabularyStudyItem>,
    val currentIndex: Int = 0,
    val stage: VocabularyStudyStage = VocabularyStudyStage.RECOGNIZE,
    val results: List<VocabularyStudyItemResult> = emptyList(),
    val sessionCountRecorded: Boolean = false
) {
    val currentItem: VocabularyStudyItem?
        get() = items.getOrNull(currentIndex)

    val totalWords: Int
        get() = items.size

    val passedCount: Int
        get() = results.count { it.passed }

    val newlyMasteredCount: Int
        get() = results.count { it.newlyMastered }
}

fun createVocabularyStudySession(
    allEntries: List<VocabularyEntry>,
    curriculumPhrases: List<PracticePhrase>,
    maxWords: Int = VOCABULARY_STUDY_BATCH_SIZE,
    sessionSeed: Long = 0L
): VocabularyStudySession? {
    val batch = selectVocabularyStudyBatch(allEntries, maxWords = maxWords)
    if (batch.isEmpty()) return null
    val items = batch.map { entry ->
        VocabularyStudyItem(
            entry = entry,
            meaningQuiz = buildMeaningQuiz(
                target = entry,
                allEntries = allEntries,
                curriculumPhrases = curriculumPhrases,
                sessionSeed = sessionSeed
            ),
            blankQuiz = buildSentenceBlankQuiz(
                target = entry,
                allEntries = allEntries,
                curriculumPhrases = curriculumPhrases,
                sessionSeed = sessionSeed
            )
        )
    }
    return VocabularyStudySession(
        items = items,
        currentIndex = 0,
        stage = VocabularyStudyStage.RECOGNIZE
    )
}
