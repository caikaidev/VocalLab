package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.core.VOCABULARY_MASTERY_LEARNING
import im.kaiye.vocalab.core.VOCABULARY_MASTERY_MASTERED
import im.kaiye.vocalab.core.VOCABULARY_MASTERY_NEW
import im.kaiye.vocalab.core.VocabularyEntry
import im.kaiye.vocalab.core.VocabularyMasteryState
import im.kaiye.vocalab.core.advanceVocabularyMastery
import im.kaiye.vocalab.core.localCalendarDayKey
import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import kotlin.random.Random

class VocabularyStudyModelTest {

    private fun entry(
        word: String,
        meaning: String = "释义-$word",
        sentence: String = "We use $word in daily communication.",
        createdAt: Long = 1000L,
        mastery: Int = VOCABULARY_MASTERY_NEW
    ) = VocabularyEntry(
        word = word,
        ipa = "/$word/",
        meaning = meaning,
        sourceSentence = sentence,
        createdAt = createdAt,
        mastery = mastery
    )

    private fun phrase(id: String, titleZh: String, englishText: String) = PracticePhrase(
        id = id,
        level = PhraseLevel.WORK,
        titleZh = titleZh,
        englishText = englishText,
        chineseMeaning = "完整释义：$titleZh",
        ipaUs = "",
        ipaUk = "",
        focusHintZh = "",
        chunks = listOf(englishText)
    )

    private fun millisAt(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        timeZone: TimeZone
    ): Long = Calendar.getInstance(timeZone).apply {
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, month - 1)
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    // --- Word Selection Rules ---

    @Test
    fun `selectVocabularyStudyBatch excludes mastered words and picks oldest up to 5`() {
        val entries = listOf(
            entry("masteredOld", createdAt = 100L, mastery = VOCABULARY_MASTERY_MASTERED),
            entry("word6", createdAt = 600L, mastery = VOCABULARY_MASTERY_NEW),
            entry("word2", createdAt = 200L, mastery = VOCABULARY_MASTERY_LEARNING),
            entry("word4", createdAt = 400L, mastery = VOCABULARY_MASTERY_NEW),
            entry("word1", createdAt = 150L, mastery = VOCABULARY_MASTERY_NEW),
            entry("word5", createdAt = 500L, mastery = VOCABULARY_MASTERY_LEARNING),
            entry("word3", createdAt = 300L, mastery = VOCABULARY_MASTERY_NEW)
        )

        val batch = selectVocabularyStudyBatch(entries)
        assertEquals(5, batch.size)
        assertEquals(
            listOf("word1", "word2", "word3", "word4", "word5"),
            batch.map { it.word }
        )
    }

    @Test
    fun `selectVocabularyStudyBatch breaks createdAt ties deterministically by word key`() {
        val entries = listOf(
            entry("zeta", createdAt = 1000L),
            entry("Alpha", createdAt = 1000L),
            entry("beta", createdAt = 1000L)
        )

        val batch = selectVocabularyStudyBatch(entries, maxWords = 2)
        assertEquals(listOf("Alpha", "beta"), batch.map { it.word })
    }

    @Test
    fun `hasLearnableVocabulary is false when empty or all mastered`() {
        assertFalse(hasLearnableVocabulary(emptyList()))
        val allMastered = listOf(
            entry("one", mastery = VOCABULARY_MASTERY_MASTERED),
            entry("two", mastery = VOCABULARY_MASTERY_MASTERED)
        )
        assertFalse(hasLearnableVocabulary(allMastered))
        assertTrue(selectVocabularyStudyBatch(allMastered).isEmpty())

        val withLearning = allMastered + entry("three", mastery = VOCABULARY_MASTERY_LEARNING)
        assertTrue(hasLearnableVocabulary(withLearning))
    }

    // --- Distractor Extraction (Stage 2 Meaning Quiz & Stage 3 Blank Quiz) ---

    @Test
    fun `extractMeaningDistractors prefers other vocabulary entries before textbook fallback`() {
        val target = entry("clarify", meaning = "澄清；说明")
        val allEntries = listOf(
            target,
            entry("deadline", meaning = "截止日期"),
            entry("schedule", meaning = "日程安排"),
            entry("nuance", meaning = "细微差别"),
            entry("concise", meaning = "简明扼要")
        )
        val textbook = listOf(
            phrase("p1", "教材释义甲", "We ship reliable software."),
            phrase("p2", "教材释义乙", "Please check the timeline.")
        )

        val distractors = extractMeaningDistractors(
            target = target,
            allEntries = allEntries,
            curriculumPhrases = textbook,
            count = 3,
            random = Random(42L)
        )

        assertEquals(3, distractors.size)
        assertFalse(distractors.contains(target.meaning))
        val vocabMeanings = setOf("截止日期", "日程安排", "细微差别", "简明扼要")
        assertTrue(distractors.all { it in vocabMeanings })
    }

    @Test
    fun `extractMeaningDistractors falls back to textbook meanings when vocab book is small`() {
        val target = entry("clarify", meaning = "澄清；说明")
        val allEntries = listOf(
            target,
            entry("deadline", meaning = "截止日期")
        )
        val textbook = listOf(
            phrase("p1", "理解底层实现", "Ensure you understand the underlying code."),
            phrase("p2", "处理复杂任务", "Agents can handle sophisticated tasks."),
            phrase("p3", "持续评估迭代", "Measure performance and iterate.")
        )

        val distractors = extractMeaningDistractors(
            target = target,
            allEntries = allEntries,
            curriculumPhrases = textbook,
            count = 3,
            random = Random(7L)
        )

        assertEquals(3, distractors.size)
        assertTrue(distractors.contains("截止日期"))
        val textbookTitles = setOf("理解底层实现", "处理复杂任务", "持续评估迭代")
        assertEquals(2, distractors.count { it in textbookTitles })
    }

    @Test
    fun `buildMeaningQuiz is deterministic for same seed and always returns 4 distinct options`() {
        val target = entry("resilient", meaning = "有韧性的")
        val q1 = buildMeaningQuiz(target, listOf(target), emptyList(), sessionSeed = 3L)
        val q2 = buildMeaningQuiz(target, listOf(target), emptyList(), sessionSeed = 3L)

        assertEquals(q1, q2)
        assertEquals(4, q1.options.size)
        assertEquals(4, q1.options.distinct().size)
        assertTrue(q1.options.contains("有韧性的"))
    }

    @Test
    fun `buildSentenceBlankQuiz blanks target word in source sentence and produces 4 deterministic options`() {
        val target = entry(
            word = "clarify",
            meaning = "澄清；说明",
            sentence = "Could you clarify the timeline before Friday?"
        )
        val textbook = listOf(
            phrase("p1", "理解底层实现", "Ensure you understand the underlying framework."),
            phrase("p2", "复杂任务", "Agents handle sophisticated patterns directly.")
        )

        val q1 = buildSentenceBlankQuiz(target, listOf(target), textbook, sessionSeed = 1L)
        val q2 = buildSentenceBlankQuiz(target, listOf(target), textbook, sessionSeed = 1L)

        assertEquals(q1, q2)
        assertEquals("clarify", q1.correctWord)
        assertEquals("Could you _____ the timeline before Friday?", q1.maskedSentence)
        assertEquals(4, q1.options.size)
        assertEquals(4, q1.options.map(::normalizeTypingToken).distinct().size)
        assertTrue(q1.options.contains("clarify"))
    }

    @Test
    fun `createVocabularyStudySession builds complete session and returns null when none learnable`() {
        val entries = listOf(
            entry("clarify", meaning = "澄清", sentence = "Could you clarify this?"),
            entry("done", meaning = "已完成", mastery = VOCABULARY_MASTERY_MASTERED)
        )
        val session = createVocabularyStudySession(entries, emptyList(), sessionSeed = 0L)
        assertNotNull(session)
        assertEquals(1, session!!.totalWords)
        assertEquals("clarify", session.currentItem?.entry?.word)
        assertEquals(VocabularyStudyStage.RECOGNIZE, session.stage)
    }

    // --- Mastery State Machine & Cross-Calendar-Day Determination ---

    @Test
    fun `mastery state machine advances NEW to LEARNING on first pass and requires cross-calendar-day for MASTERED`() {
        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        val day1Morning = localCalendarDayKey(millisAt(2026, 12, 8, 9, 0, tz), tz)
        val day1LateNight = localCalendarDayKey(millisAt(2026, 12, 8, 23, 59, tz), tz)
        val day2EarlyMorning = localCalendarDayKey(millisAt(2026, 12, 9, 0, 1, tz), tz)

        assertEquals(20261208, day1Morning)
        assertEquals(day1Morning, day1LateNight)
        assertEquals(20261209, day2EarlyMorning)

        // 1. NEW -> pass on Day 1 -> LEARNING
        val t1 = advanceVocabularyMastery(
            currentMastery = VOCABULARY_MASTERY_NEW,
            lastPassedDayKey = null,
            todayDayKey = day1Morning,
            passed = true
        )
        assertEquals(VocabularyMasteryState.LEARNING, t1.newState)
        assertEquals(VOCABULARY_MASTERY_LEARNING, t1.newMastery)
        assertEquals(day1Morning, t1.newLastPassedDayKey)
        assertFalse(t1.newlyMastered)

        // 2. LEARNING -> second pass on SAME calendar day -> stays LEARNING
        val t2 = advanceVocabularyMastery(
            currentMastery = t1.newMastery,
            lastPassedDayKey = t1.newLastPassedDayKey,
            todayDayKey = day1LateNight,
            passed = true
        )
        assertEquals(VocabularyMasteryState.LEARNING, t2.newState)
        assertEquals(VOCABULARY_MASTERY_LEARNING, t2.newMastery)
        assertFalse(t2.newlyMastered)

        // 3. LEARNING -> failed attempt on Day 2 -> stays LEARNING
        val tFail = advanceVocabularyMastery(
            currentMastery = t2.newMastery,
            lastPassedDayKey = t2.newLastPassedDayKey,
            todayDayKey = day2EarlyMorning,
            passed = false
        )
        assertEquals(VocabularyMasteryState.LEARNING, tFail.newState)
        assertEquals(day1Morning, tFail.newLastPassedDayKey)
        assertFalse(tFail.newlyMastered)

        // 4. LEARNING -> pass on Day 2 (crossed calendar day!) -> MASTERED
        val t3 = advanceVocabularyMastery(
            currentMastery = t2.newMastery,
            lastPassedDayKey = t2.newLastPassedDayKey,
            todayDayKey = day2EarlyMorning,
            passed = true
        )
        assertEquals(VocabularyMasteryState.MASTERED, t3.newState)
        assertEquals(VOCABULARY_MASTERY_MASTERED, t3.newMastery)
        assertEquals(day2EarlyMorning, t3.newLastPassedDayKey)
        assertTrue(t3.newlyMastered)

        // 5. MASTERED -> subsequent pass -> stays MASTERED, not newlyMastered
        val t4 = advanceVocabularyMastery(
            currentMastery = t3.newMastery,
            lastPassedDayKey = t3.newLastPassedDayKey,
            todayDayKey = 20261210,
            passed = true
        )
        assertEquals(VocabularyMasteryState.MASTERED, t4.newState)
        assertFalse(t4.newlyMastered)
    }

    @Test
    fun `mastery state machine handles year boundary and missing lastPassedDayKey safely`() {
        val tz = TimeZone.getTimeZone("UTC")
        val dec31 = localCalendarDayKey(millisAt(2026, 12, 31, 23, 30, tz), tz)
        val jan1 = localCalendarDayKey(millisAt(2027, 1, 1, 0, 5, tz), tz)
        assertTrue(jan1 > dec31)

        val yearCross = advanceVocabularyMastery(
            currentMastery = VOCABULARY_MASTERY_LEARNING,
            lastPassedDayKey = dec31,
            todayDayKey = jan1,
            passed = true
        )
        assertEquals(VocabularyMasteryState.MASTERED, yearCross.newState)
        assertTrue(yearCross.newlyMastered)

        // Legacy LEARNING entry without lastPassedDayKey must not falsely graduate on first pass
        val legacyLearning = advanceVocabularyMastery(
            currentMastery = VOCABULARY_MASTERY_LEARNING,
            lastPassedDayKey = null,
            todayDayKey = jan1,
            passed = true
        )
        assertEquals(VocabularyMasteryState.LEARNING, legacyLearning.newState)
        assertEquals(jan1, legacyLearning.newLastPassedDayKey)
        assertFalse(legacyLearning.newlyMastered)
    }
}
