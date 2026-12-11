package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PracticeSession
import im.kaiye.vocalab.data.model.PronunciationReport
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.WordFeedback
import im.kaiye.vocalab.data.model.WordRating
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccuracyDrillModelTest {

    @Test
    fun `minimal pair lookup covers core r-l and th-f pairs bidirectionally`() {
        val rightMatch = findMinimalPair("Right.")
        assertNotNull(rightMatch)
        assertEquals("right", rightMatch!!.targetWord)
        assertEquals("light", rightMatch.contrastWord)

        val lightMatch = findMinimalPair("light")
        assertNotNull(lightMatch)
        assertEquals("light", lightMatch!!.targetWord)
        assertEquals("right", lightMatch.contrastWord)

        assertEquals("lead", findMinimalPair("read")?.contrastWord)
        assertEquals("lock", findMinimalPair("rock")?.contrastWord)
        assertEquals("three", findMinimalPair("free")?.contrastWord)
        assertEquals("free", findMinimalPair("three")?.contrastWord)

        assertNull(findMinimalPair("schedule"))
        assertNull(findMinimalPair("   "))
    }

    @Test
    fun `minimal pair table contains unique words without collisions`() {
        val seen = HashSet<String>()
        for (entry in ACCURACY_MINIMAL_PAIRS) {
            assertTrue("Duplicate word in table: ${entry.wordA}", seen.add(entry.wordA))
            assertTrue("Duplicate word in table: ${entry.wordB}", seen.add(entry.wordB))
        }
    }

    @Test
    fun `selectAccuracyDrillItems picks top 3 active weak words by frequency descending`() {
        val sessions = listOf(
            // "right" appears 3 times -> #1
            accentSession(id = "s1", target = "Turn right at the corner.", weakWords = listOf("right"), accuracy = 62, seconds = 100L),
            accentSession(id = "s2", target = "You are right about that.", weakWords = listOf("right"), accuracy = 65, seconds = 200L),
            accentSession(id = "s3", target = "That sounds right to me.", weakWords = listOf("right"), accuracy = 68, seconds = 300L),
            // "three" appears 2 times -> #2
            accentSession(id = "s4", target = "I need three copies.", weakWords = listOf("three"), accuracy = 64, seconds = 150L),
            accentSession(id = "s5", target = "We met three times.", weakWords = listOf("three"), accuracy = 70, seconds = 250L),
            // "schedule" appears 1 time -> #3
            accentSession(id = "s6", target = "Let's check the schedule.", weakWords = listOf("schedule"), accuracy = 66, seconds = 180L),
            // "zebra" appears 1 time -> alphabetically after "schedule", should be excluded by top 3
            accentSession(id = "s7", target = "Look at the zebra.", weakWords = listOf("zebra"), accuracy = 60, seconds = 190L)
        )

        val items = selectAccuracyDrillItems(
            sessions = sessions,
            currentReport = null,
            phrases = emptyList(),
            hasEntryMemoryAudio = false,
            sessionHasLocalAudio = { it == "s3" }
        )

        assertEquals(3, items.size)
        assertEquals(listOf("right", "three", "schedule"), items.map { it.word })
        // Most recent sentence for "right" is s3
        assertEquals("That sounds right to me.", items[0].sentenceText)
        assertEquals("s3", items[0].localAudioSessionId)
        assertTrue(items[0].hasLocalRecording)
        assertNotNull(items[0].minimalPair)
        assertNotNull(items[1].minimalPair)
        assertNull(items[2].minimalPair)
    }

    @Test
    fun `selectAccuracyDrillItems excludes graduated words and falls back to current report`() {
        // "right" was weak once, then spoken correctly in 3 distinct sentences -> graduated!
        val sessions = listOf(
            accentSession(id = "s1", target = "Turn right here.", transcript = "Turn light here.", weakWords = listOf("right"), accuracy = 60, seconds = 100L),
            accentSession(id = "s2", target = "You are right.", transcript = "You are right.", weakWords = emptyList(), accuracy = 85, seconds = 200L),
            accentSession(id = "s3", target = "That is right.", transcript = "That is right.", weakWords = emptyList(), accuracy = 86, seconds = 300L),
            accentSession(id = "s4", target = "Do it right now.", transcript = "Do it right now.", weakWords = emptyList(), accuracy = 88, seconds = 400L)
        )
        val currentReport = sampleReport(
            target = "Let's read the brief.",
            accuracy = 68,
            wordFeedbacks = listOf(
                WordFeedback("Let's", "/lets/", WordRating.GOOD, ""),
                WordFeedback("read", "/riːd/", WordRating.NEEDS_WORK, "Roll the r"),
                WordFeedback("brief", "/briːf/", WordRating.FAIR, "Clearer f")
            )
        )

        val items = selectAccuracyDrillItems(
            sessions = sessions,
            currentReport = currentReport,
            phrases = emptyList(),
            hasEntryMemoryAudio = true,
            sessionHasLocalAudio = { false }
        )

        assertEquals(2, items.size)
        assertEquals(listOf("read", "brief"), items.map { it.word })
        assertEquals("Let's read the brief.", items[0].sentenceText)
        assertTrue(items[0].useEntryMemoryAudio)
        assertTrue(items[0].hasLocalRecording)
    }

    @Test
    fun `selectAccuracyDrillItems returns empty when neither mastery nor report has weak words`() {
        val currentReport = sampleReport(
            target = "Everything sounds clear.",
            accuracy = 92,
            wordFeedbacks = listOf(
                WordFeedback("Everything", "", WordRating.GOOD, ""),
                WordFeedback("clear", "", WordRating.GOOD, "")
            )
        )
        val items = selectAccuracyDrillItems(
            sessions = emptyList(),
            currentReport = currentReport,
            phrases = emptyList(),
            hasEntryMemoryAudio = false,
            sessionHasLocalAudio = { false }
        )
        assertTrue(items.isEmpty())
    }

    @Test
    fun `selectAccuracyDrillItems prioritizes current report words with current sentence and fills global deduplicated up to 3`() {
        val sessions = listOf(
            // Global weak words with higher frequency in historical sentences
            accentSession(id = "s1", target = "Turn right at the corner.", weakWords = listOf("right"), accuracy = 62, seconds = 100L),
            accentSession(id = "s2", target = "You are right about that.", weakWords = listOf("right"), accuracy = 65, seconds = 200L),
            accentSession(id = "s3", target = "That sounds right to me.", title = "听起来没错", weakWords = listOf("right"), accuracy = 68, seconds = 300L),
            // "read" also appears globally, should be deduplicated against current report's "read"
            accentSession(id = "s4", target = "Read the book aloud.", weakWords = listOf("read"), accuracy = 61, seconds = 210L),
            accentSession(id = "s5", target = "Please read it again.", weakWords = listOf("read"), accuracy = 63, seconds = 220L),
            // Extra global weak words that should be excluded once cap of 3 is reached
            accentSession(id = "s6", target = "I need three copies.", weakWords = listOf("three"), accuracy = 64, seconds = 230L),
            accentSession(id = "s7", target = "Let's check the schedule.", weakWords = listOf("schedule"), accuracy = 66, seconds = 240L)
        )
        val currentSentence = "Please read the brief."
        val currentTitle = "阅读简报"
        val currentReport = sampleReport(
            target = currentSentence,
            accuracy = 67,
            wordFeedbacks = listOf(
                WordFeedback("Please", "/pliːz/", WordRating.GOOD, ""),
                WordFeedback("brief", "/briːf/", WordRating.FAIR, "Clearer f"),
                WordFeedback("read", "/riːd/", WordRating.NEEDS_WORK, "Roll the r"),
                WordFeedback("Read.", "/riːd/", WordRating.FAIR, "Duplicate in report")
            )
        )

        val items = selectAccuracyDrillItems(
            sessions = sessions,
            currentReport = currentReport,
            phrases = emptyList(),
            hasEntryMemoryAudio = true,
            sessionHasLocalAudio = { it == "s3" },
            currentSentenceText = currentSentence,
            currentSentenceTitle = currentTitle
        )

        assertEquals(3, items.size)
        // Current report NEEDS_WORK ("read") -> FAIR ("brief") -> global top non-duplicate ("right")
        assertEquals(listOf("read", "brief", "right"), items.map { it.word })
        assertEquals(currentSentence, items[0].sentenceText)
        assertEquals(currentTitle, items[0].sentenceTitle)
        assertEquals(currentSentence, items[1].sentenceText)
        assertEquals(currentTitle, items[1].sentenceTitle)
        assertEquals("That sounds right to me.", items[2].sentenceText)
        assertEquals("听起来没错", items[2].sentenceTitle)

        val drillSession = AccuracyDrillSession(
            items = items,
            entryAccuracyScore = currentReport.accuracyScore,
            entrySentenceText = currentSentence,
            entrySentenceTitle = currentTitle
        )
        assertEquals(currentSentence, drillSession.retestItem?.sentenceText)
        assertFalse(drillSession.isRetestDifferentFromEntry)
    }

    @Test
    fun `selectAccuracyDrillItems caps at 3 from current report without pulling global weak words`() {
        val sessions = listOf(
            accentSession(id = "s1", target = "I need three copies.", weakWords = listOf("three"), accuracy = 60, seconds = 100L),
            accentSession(id = "s2", target = "We met three times.", weakWords = listOf("three"), accuracy = 62, seconds = 200L)
        )
        val currentSentence = "Read the brief right and clear."
        val currentTitle = "清晰阅读"
        val currentReport = sampleReport(
            target = currentSentence,
            accuracy = 65,
            wordFeedbacks = listOf(
                WordFeedback("Read", "/riːd/", WordRating.NEEDS_WORK, ""),
                WordFeedback("right", "/raɪt/", WordRating.FAIR, ""),
                WordFeedback("brief", "/briːf/", WordRating.NEEDS_WORK, ""),
                WordFeedback("clear", "/klɪr/", WordRating.FAIR, "")
            )
        )

        val items = selectAccuracyDrillItems(
            sessions = sessions,
            currentReport = currentReport,
            phrases = emptyList(),
            hasEntryMemoryAudio = true,
            sessionHasLocalAudio = { true },
            currentSentenceText = currentSentence,
            currentSentenceTitle = currentTitle
        )

        assertEquals(3, items.size)
        assertEquals(listOf("read", "brief", "right"), items.map { it.word })
        assertTrue(items.all { it.sentenceText == currentSentence })
        assertTrue(items.all { it.sentenceTitle == currentTitle })
        assertTrue(items.all { it.useEntryMemoryAudio })
    }

    @Test
    fun `selectAccuracyDrillItems attaches entry memory audio only to items matching current sentence`() {
        val sessions = listOf(
            accentSession(id = "s1", target = "That sounds right to me.", title = "听起来没错", weakWords = listOf("right"), accuracy = 64, seconds = 200L),
            accentSession(id = "s2", target = "I need three copies.", title = "三份复印件", weakWords = listOf("three"), accuracy = 66, seconds = 150L)
        )
        val currentSentence = "Let's check the schedule."
        val currentTitle = "核对日程"
        val currentReport = sampleReport(
            target = currentSentence,
            accuracy = 70,
            wordFeedbacks = listOf(
                WordFeedback("Let's", "", WordRating.GOOD, ""),
                WordFeedback("schedule", "/ˈskedʒuːl/", WordRating.NEEDS_WORK, "Stress first syllable")
            )
        )

        val items = selectAccuracyDrillItems(
            sessions = sessions,
            currentReport = currentReport,
            phrases = emptyList(),
            hasEntryMemoryAudio = true,
            sessionHasLocalAudio = { it == "s1" },
            currentSentenceText = currentSentence,
            currentSentenceTitle = currentTitle
        )

        assertEquals(3, items.size)
        assertEquals(listOf("schedule", "right", "three"), items.map { it.word })

        // Item 0 matches entry current sentence -> uses entry memory audio
        assertEquals(currentSentence, items[0].sentenceText)
        assertTrue(items[0].useEntryMemoryAudio)
        assertNull(items[0].localAudioSessionId)
        assertTrue(items[0].hasLocalRecording)

        // Item 1 is a different sentence with local audio in SessionAudioStore -> uses local session audio only
        assertEquals("That sounds right to me.", items[1].sentenceText)
        assertFalse(items[1].useEntryMemoryAudio)
        assertEquals("s1", items[1].localAudioSessionId)
        assertTrue(items[1].hasLocalRecording)

        // Item 2 is a different sentence with no local audio -> neither memory nor local audio
        assertEquals("I need three copies.", items[2].sentenceText)
        assertFalse(items[2].useEntryMemoryAudio)
        assertNull(items[2].localAudioSessionId)
        assertFalse(items[2].hasLocalRecording)
    }

    @Test
    fun `global fallback when current report has no weak words avoids cross-sentence memory audio and exposes retest title`() {
        val sessions = listOf(
            accentSession(id = "s1", target = "Turn right at the corner.", title = "路口右转", weakWords = listOf("right"), accuracy = 62, seconds = 200L)
        )
        val currentSentence = "Everything sounds clear."
        val currentTitle = "清晰表达"
        val currentReport = sampleReport(
            target = currentSentence,
            accuracy = 92,
            wordFeedbacks = listOf(
                WordFeedback("Everything", "", WordRating.GOOD, ""),
                WordFeedback("clear", "", WordRating.GOOD, "")
            )
        )

        val items = selectAccuracyDrillItems(
            sessions = sessions,
            currentReport = currentReport,
            phrases = emptyList(),
            hasEntryMemoryAudio = true,
            sessionHasLocalAudio = { false },
            currentSentenceText = currentSentence,
            currentSentenceTitle = currentTitle
        )

        assertEquals(1, items.size)
        assertEquals("right", items[0].word)
        assertEquals("Turn right at the corner.", items[0].sentenceText)
        assertEquals("路口右转", items[0].sentenceTitle)
        assertFalse(items[0].useEntryMemoryAudio)
        assertNull(items[0].localAudioSessionId)
        assertFalse(items[0].hasLocalRecording)

        val drillSession = AccuracyDrillSession(
            items = items,
            entryAccuracyScore = currentReport.accuracyScore,
            entrySentenceText = currentSentence,
            entrySentenceTitle = currentTitle
        )
        assertTrue(drillSession.isRetestDifferentFromEntry)

        val summary = buildAccuracyRetestSummary(
            entryAccuracyScore = items[0].baselineAccuracyScore,
            retestAccuracyScore = 84,
            retestSentenceTitle = items[0].sentenceTitle
        )
        assertTrue(summary.statusMessageZh.contains("路口右转"))
    }

    @Test
    fun `state machine walks minimal pair steps only when pair exists and enters retest after all words`() {
        val wordWithPair = AccuracyDrillItem(
            word = "right",
            occurrenceCount = 2,
            sentenceText = "Turn right here.",
            sentenceTitle = "指路",
            minimalPair = findMinimalPair("right")
        )
        val wordWithoutPair = AccuracyDrillItem(
            word = "schedule",
            occurrenceCount = 1,
            sentenceText = "Check the schedule.",
            sentenceTitle = "日程",
            minimalPair = null
        )

        var session = AccuracyDrillSession(
            items = listOf(wordWithPair, wordWithoutPair),
            entryAccuracyScore = 64
        )
        assertEquals(AccuracyDrillStage.LISTEN, session.stage)
        assertEquals(0, session.currentItemIndex)

        // Word 1: LISTEN -> WORD_REPEAT_1 -> WORD_REPEAT_2 -> MINIMAL_PAIR_TARGET -> MINIMAL_PAIR_CONTRAST -> FULL_SENTENCE
        session = advanceAccuracyFromListen(session)
        assertEquals(AccuracyDrillStage.DRILL, session.stage)
        assertEquals(AccuracyDrillSubStep.WORD_REPEAT_1, session.drillSubStep)

        session = advanceAccuracyDrillStep(session)
        assertEquals(AccuracyDrillSubStep.WORD_REPEAT_2, session.drillSubStep)

        session = advanceAccuracyDrillStep(session)
        assertEquals(AccuracyDrillSubStep.MINIMAL_PAIR_TARGET, session.drillSubStep)

        session = advanceAccuracyDrillStep(session)
        assertEquals(AccuracyDrillSubStep.MINIMAL_PAIR_CONTRAST, session.drillSubStep)

        session = advanceAccuracyDrillStep(session)
        assertEquals(AccuracyDrillSubStep.FULL_SENTENCE, session.drillSubStep)

        // Word 1 finishes -> Word 2 LISTEN
        session = advanceAccuracyDrillStep(session)
        assertEquals(1, session.currentItemIndex)
        assertEquals(AccuracyDrillStage.LISTEN, session.stage)

        // Word 2 (no minimal pair): LISTEN -> WORD_REPEAT_1 -> WORD_REPEAT_2 -> FULL_SENTENCE -> RETEST
        session = advanceAccuracyFromListen(session)
        assertEquals(AccuracyDrillSubStep.WORD_REPEAT_1, session.drillSubStep)

        session = advanceAccuracyDrillStep(session)
        assertEquals(AccuracyDrillSubStep.WORD_REPEAT_2, session.drillSubStep)

        session = advanceAccuracyDrillStep(session)
        assertEquals(AccuracyDrillSubStep.FULL_SENTENCE, session.drillSubStep)

        session = advanceAccuracyDrillStep(session)
        assertEquals(AccuracyDrillStage.RETEST, session.stage)
        assertEquals("right", session.retestItem?.word)
    }

    @Test
    fun `retest summary uses scoreBand and avoids raw score numbers`() {
        val unchanged = buildAccuracyRetestSummary(entryAccuracyScore = 71, retestAccuracyScore = 78)
        assertEquals(ScoreBand.GOOD, unchanged.entryBand)
        assertEquals(ScoreBand.GOOD, unchanged.retestBand)
        assertEquals("音素准确：良好 → 良好", unchanged.bandTransitionText)
        assertFalse(unchanged.statusMessageZh.contains("+7"))
        assertFalse(unchanged.statusMessageZh.contains("71"))
        assertFalse(unchanged.statusMessageZh.contains("78"))

        val improved = buildAccuracyRetestSummary(entryAccuracyScore = 65, retestAccuracyScore = 82)
        assertEquals("音素准确：及格 → 优秀", improved.bandTransitionText)
        assertTrue(improved.statusMessageZh.contains("优秀"))
        assertFalse(improved.statusMessageZh.contains("+17"))
    }

    @Test
    fun `recent accuracy average uses only latest 10 ACCENT sessions`() {
        assertNull(computeRecentAccuracyAverage(emptyList()))

        val sessions = buildList {
            add(accentSession(id = "old1", target = "a", accuracy = 30, seconds = 10L))
            add(accentSession(id = "old2", target = "b", accuracy = 30, seconds = 20L))
            for (i in 1..10) {
                add(accentSession(id = "new$i", target = "c$i", accuracy = 84, seconds = 100L + i * 10L))
            }
            add(accentSession(id = "dlg", mode = "DIALOGUE", target = "d", accuracy = 10, seconds = 999L))
        }
        assertEquals(84, computeRecentAccuracyAverage(sessions, limit = 10))
    }

    private fun accentSession(
        id: String,
        mode: String = "ACCENT",
        title: String = "",
        target: String,
        transcript: String = target,
        weakWords: List<String> = emptyList(),
        accuracy: Int,
        seconds: Long
    ) = PracticeSession(
        id = id,
        mode = mode,
        title = title,
        targetText = target,
        transcript = transcript,
        weakWords = weakWords,
        overallScore = accuracy,
        accuracyScore = accuracy,
        fluencyScore = accuracy,
        intonationScore = accuracy,
        rhythmScore = accuracy,
        createdAt = Timestamp(seconds, 0)
    )

    private fun sampleReport(
        target: String,
        accuracy: Int,
        wordFeedbacks: List<WordFeedback>
    ) = PronunciationReport(
        targetText = target,
        transcript = target,
        overallScore = accuracy,
        accuracyScore = accuracy,
        fluencyScore = 80,
        intonationScore = 80,
        rhythmScore = 80,
        summaryFeedback = "ok",
        wordFeedbacks = wordFeedbacks,
        usage = TokenUsageResult(
            operation = UsageOperation.ACCENT_SCORING,
            modelName = "gemini-test",
            promptTokens = 100L,
            candidatesTokens = 50L,
            thoughtsTokens = 0L,
            totalTokens = 150L,
            audioSeconds = 3.0,
            costUsd = 0.0001,
            label = "test"
        )
    )
}
