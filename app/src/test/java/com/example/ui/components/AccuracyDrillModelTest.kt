package com.example.ui.components

import com.example.data.model.PracticeSession
import com.example.data.model.PronunciationReport
import com.example.data.model.TokenUsageResult
import com.example.data.model.UsageOperation
import com.example.data.model.WordFeedback
import com.example.data.model.WordRating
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
        target: String,
        transcript: String = target,
        weakWords: List<String> = emptyList(),
        accuracy: Int,
        seconds: Long
    ) = PracticeSession(
        id = id,
        mode = mode,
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
