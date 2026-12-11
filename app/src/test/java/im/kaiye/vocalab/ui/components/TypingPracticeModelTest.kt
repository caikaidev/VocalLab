package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TypingPracticeModelTest {

    private val sampleCorpus = listOf(
        "We suggest that developers start by using LLM APIs directly: many patterns can be implemented in a few lines of code.",
        "If you do use a framework, ensure you understand the underlying code.",
        "Agents can handle sophisticated tasks, but their implementation is often straightforward.",
        "Yesterday I finished the structured output for the result file, and today I'm wiring it into the main flow."
    )

    @Test
    fun `extractDistractorWords excludes all target sentence words and returns unique candidates`() {
        val target = sampleCorpus[0]
        val targetNormalized = tokenizeSentenceForTyping(target).map(::normalizeTypingToken).toSet()

        val distractors = extractDistractorWords(
            targetSentence = target,
            corpusSentences = sampleCorpus,
            count = 3,
            random = Random(42)
        )

        assertEquals(3, distractors.size)
        assertEquals(3, distractors.map(::normalizeTypingToken).distinct().size)
        for (word in distractors) {
            assertFalse(
                "Distractor '$word' must not belong to target sentence",
                normalizeTypingToken(word) in targetNormalized
            )
        }
    }

    @Test
    fun `extractDistractorWords respects excludeNormalized and handles small corpus`() {
        val distractors = extractDistractorWords(
            targetSentence = "Hello world.",
            corpusSentences = listOf("Hello world.", "Quick brown fox."),
            count = 5,
            excludeNormalized = setOf("brown"),
            random = Random(7)
        )

        val norms = distractors.map(::normalizeTypingToken).toSet()
        assertEquals(setOf("quick", "fox"), norms)
    }

    @Test
    fun `selectBlankWord prefers active speech weak words in priority order`() {
        val sentence = "Agents can handle sophisticated tasks, but their implementation is often straightforward."
        val selection = selectBlankWord(
            englishText = sentence,
            activeWeakWords = listOf("nonexistent", "tasks", "implementation")
        )

        assertNotNull(selection)
        assertEquals("tasks", selection!!.word)
        assertTrue(selection.isFromWeakWord)
        assertEquals(
            "Agents can handle sophisticated _____, but their implementation is often straightforward.",
            selection.maskedSentence
        )
    }

    @Test
    fun `selectBlankWord falls back to longest content word when no weak word intersects`() {
        val sentence = "If you do use a framework, ensure you understand the underlying code."
        val selection = selectBlankWord(
            englishText = sentence,
            activeWeakWords = listOf("algorithm", "metrics")
        )

        assertNotNull(selection)
        assertEquals("understand", selection!!.word)
        assertFalse(selection.isFromWeakWord)
        assertEquals(
            "If you do use a framework, ensure you _____ the underlying code.",
            selection.maskedSentence
        )
    }

    @Test
    fun `selectBlankWord handles stop-word-only sentence and blank input`() {
        val stopOnly = selectBlankWord("It is there.", emptyList())
        assertNotNull(stopOnly)
        assertEquals("there", stopOnly!!.word)

        assertNull(selectBlankWord("   ", emptyList()))
    }

    @Test
    fun `generateTypingExercise builds word tiles with 1 to 2 distractors and 4 blank options`() {
        val target = sampleCorpus[1]
        val exercise = generateTypingExercise(
            englishText = target,
            chineseMeaning = "如果你确实要使用框架，请确保自己理解它的底层代码。",
            chunks = listOf("If you do use a framework,", "ensure you understand", "the underlying code."),
            corpusSentences = sampleCorpus,
            activeWeakWords = listOf("framework"),
            random = Random(123)
        )

        assertEquals(12, exercise.expectedWords.size)
        assertEquals(14, exercise.wordTiles.size) // 12 target words + 2 distractors
        assertEquals(2, exercise.wordTiles.count { it.isDistractor })
        assertEquals(exercise.wordTiles.size, exercise.wordTiles.map { it.id }.distinct().size)

        assertNotNull(exercise.blankSelection)
        assertEquals("framework", exercise.blankSelection!!.word)
        assertTrue(exercise.blankSelection!!.isFromWeakWord)
        assertEquals(4, exercise.blankOptions.size)
        assertTrue("framework" in exercise.blankOptions)
        assertEquals(4, exercise.blankOptions.map(::normalizeTypingToken).distinct().size)
        assertEquals(listOf(6, 3, 3), exercise.chunkWordCounts)
    }

    @Test
    fun `gradeWordAssembly checks word by word and pinpoints first mismatch`() {
        val expected = listOf("If", "you", "do", "use", "a", "framework")

        val exact = gradeWordAssembly(expected, listOf("if", "you", "do", "use", "a", "framework"))
        assertTrue(exact.isCorrect)
        assertNull(exact.firstMismatchIndex)
        assertTrue(exact.wrongWords.isEmpty())

        val swapped = gradeWordAssembly(expected, listOf("If", "you", "use", "do", "a", "framework"))
        assertFalse(swapped.isCorrect)
        assertEquals(2, swapped.firstMismatchIndex)
        assertEquals("do", swapped.expectedWordAtMismatch)
        assertEquals("use", swapped.actualWordAtMismatch)
        assertEquals(listOf("do", "use"), swapped.wrongWords)
    }

    @Test
    fun `computeTypingSessionResult awards 60 for assembly and 40 for fill blank`() {
        val target = "Ensure you understand the underlying code."
        val expected = tokenizeSentenceForTyping(target)

        val bothRight = computeTypingSessionResult(
            targetText = target,
            assembledWords = expected,
            assemblyGrade = gradeWordAssembly(expected, expected),
            fillBlankGrade = gradeFillBlank("understand", "understand")
        )
        assertEquals(100, bothRight.overallScore)
        assertEquals("拼句正确 · 填空正确", bothRight.summaryFeedback)
        assertTrue(bothRight.weakWords.isEmpty())
        assertEquals("Ensure you understand the underlying code", bothRight.transcript)

        val onlyAssemblyRight = computeTypingSessionResult(
            targetText = target,
            assembledWords = expected,
            assemblyGrade = gradeWordAssembly(expected, expected),
            fillBlankGrade = gradeFillBlank("understand", "framework")
        )
        assertEquals(60, onlyAssemblyRight.overallScore)
        assertEquals("拼句正确 · 填空错误", onlyAssemblyRight.summaryFeedback)
        assertEquals(listOf("understand"), onlyAssemblyRight.weakWords)

        val onlyBlankRight = computeTypingSessionResult(
            targetText = target,
            assembledWords = listOf("Ensure", "understand", "you", "the", "underlying", "code"),
            assemblyGrade = gradeWordAssembly(
                expected,
                listOf("Ensure", "understand", "you", "the", "underlying", "code")
            ),
            fillBlankGrade = gradeFillBlank("understand", "understand")
        )
        assertEquals(40, onlyBlankRight.overallScore)
        assertEquals("拼句错误 · 填空正确", onlyBlankRight.summaryFeedback)
        assertEquals(listOf("you", "understand"), onlyBlankRight.weakWords)

        val bothWrong = computeTypingSessionResult(
            targetText = target,
            assembledWords = listOf("Ensure", "understand", "you", "the", "underlying", "code"),
            assemblyGrade = gradeWordAssembly(
                expected,
                listOf("Ensure", "understand", "you", "the", "underlying", "code")
            ),
            fillBlankGrade = gradeFillBlank("code", "flow")
        )
        assertEquals(0, bothWrong.overallScore)
        assertEquals("拼句错误 · 填空错误", bothWrong.summaryFeedback)
        assertEquals(listOf("you", "understand", "code"), bothWrong.weakWords)
    }

    @Test
    fun `TYPING sessions are strictly isolated from all pronunciation statistics`() {
        val phrase = PracticePhrase(
            id = "p1",
            level = PhraseLevel.ANCHOR,
            titleZh = "测试句",
            englishText = "Ensure you understand the underlying code.",
            chineseMeaning = "确保你理解底层代码。",
            ipaUs = "",
            ipaUk = "",
            focusHintZh = ""
        )
        val typing1 = PracticeSession(
            id = "t1",
            mode = TYPING_MODE,
            targetText = phrase.englishText,
            transcript = "Ensure you understand the underlying code",
            overallScore = 100,
            accuracyScore = 0,
            fluencyScore = 0,
            intonationScore = 0,
            rhythmScore = 0,
            summaryFeedback = "拼句正确 · 填空正确",
            weakWords = listOf("understand")
        )
        val typing2 = typing1.copy(id = "t2", weakWords = emptyList())

        // 1. Phrase progress & mastery must ignore TYPING
        val progressMap = computePhraseProgressMap(listOf(phrase), listOf(typing1, typing2))
        assertEquals(PhraseLearningState.UNLEARNED, progressMap[phrase.englishText]?.state)
        assertEquals(0, progressMap[phrase.englishText]?.attemptCount)
        assertEquals(MasteryStatus.NONE, computeMastery(listOf(typing1, typing2)).status)

        // 2. WordMastery must ignore TYPING (neither adds nor graduates weak words)
        val wordMastery = computeWordMastery(listOf(typing1, typing2))
        assertFalse(wordMastery.hasData)
        assertEquals(0, wordMastery.activeWeakCount)
        assertEquals(0, wordMastery.graduatedCount)

        // 3. Fluency drill average must ignore TYPING
        assertNull(computeRecentFluencyAverage(listOf(typing1, typing2)))

        // 4. Profile voice stats must ignore TYPING
        val voiceStatsOnlyTyping = computeProfileVoiceStats(listOf(typing1, typing2))
        assertEquals(0, voiceStatsOnlyTyping.voiceSessionCount)
        assertEquals(0, voiceStatsOnlyTyping.avgScore)
        assertTrue(voiceStatsOnlyTyping.recentTrendScores.isEmpty())

        val accentSession = PracticeSession(
            id = "a1",
            mode = "ACCENT",
            targetText = phrase.englishText,
            transcript = phrase.englishText,
            overallScore = 82,
            accuracyScore = 80,
            fluencyScore = 84,
            intonationScore = 82,
            rhythmScore = 82
        )
        val mixedVoiceStats = computeProfileVoiceStats(listOf(typing1, accentSession, typing2))
        assertEquals(1, mixedVoiceStats.voiceSessionCount)
        assertEquals(82, mixedVoiceStats.avgScore)
        assertEquals(82, mixedVoiceStats.bestScore)
        assertEquals(listOf(82), mixedVoiceStats.recentTrendScores)
    }
}
