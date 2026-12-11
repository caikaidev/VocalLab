package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date
import java.util.TimeZone

class IntelligibilityTest {

    @Test
    fun `exact match returns full word count and ratio 1 and isUnderstood`() {
        val target = "We suggest that developers start by using LLM APIs directly"
        val result = computeIntelligibility(targetText = target, transcript = target)

        assertNotNull(result)
        assertEquals(10, result!!.matchedWords)
        assertEquals(10, result.totalWords)
        assertEquals(1.0f, result.ratio, 1e-6f)
        assertTrue(result.isUnderstood)
    }

    @Test
    fun `missing words do not cascade mismatch remaining words`() {
        val target = "If you do use a framework, ensure you understand the underlying code."
        // Missing "do" and "underlying" -> 10 of 12 words matched
        val transcript = "If you use a framework ensure you understand the code"
        val result = computeIntelligibility(targetText = target, transcript = transcript)

        assertNotNull(result)
        assertEquals(10, result!!.matchedWords)
        assertEquals(12, result.totalWords)
        assertEquals(10f / 12f, result.ratio, 1e-6f)
        assertFalse(result.isUnderstood)
    }

    @Test
    fun `punctuation case whitespace and apostrophe differences are normalized`() {
        val target = "I'm blocked on the test data — the fixture doesn't cover the empty-result case yet."
        val transcript = "  i’m   BLOCKED on the test data, the fixture doesnt cover the empty result case YET?!  "
        val result = computeIntelligibility(targetText = target, transcript = transcript)

        assertNotNull(result)
        assertEquals(15, result!!.matchedWords)
        assertEquals(15, result.totalWords)
        assertEquals(1.0f, result.ratio, 1e-6f)
        assertTrue(result.isUnderstood)
    }

    @Test
    fun `empty or blank transcript returns null`() {
        val target = "Yesterday I finished the structured output."

        assertNull(computeIntelligibility(targetText = target, transcript = ""))
        assertNull(computeIntelligibility(targetText = target, transcript = "   \t\n  "))
    }

    @Test
    fun `threshold boundary marks 90 percent as understood and below 90 percent as not`() {
        val tenWords = "one two three four five six seven eight nine ten"
        val nineMatched = computeIntelligibility(
            targetText = tenWords,
            transcript = "one two three four five six seven eight nine"
        )
        assertNotNull(nineMatched)
        assertEquals(9, nineMatched!!.matchedWords)
        assertEquals(10, nineMatched.totalWords)
        assertEquals(0.9f, nineMatched.ratio, 1e-6f)
        assertTrue(nineMatched.isUnderstood)

        val eightOfNine = computeIntelligibility(
            targetText = "one two three four five six seven eight nine",
            transcript = "one two three four five six seven eight"
        )
        assertNotNull(eightOfNine)
        assertEquals(8, eightOfNine!!.matchedWords)
        assertEquals(9, eightOfNine.totalWords)
        assertFalse(eightOfNine.isUnderstood)
    }

    @Test
    fun `extra filler words and punctuation only transcript behave cleanly`() {
        val target = "Hello world."
        val withFiller = computeIntelligibility(targetText = target, transcript = "um hello uh world")
        assertNotNull(withFiller)
        assertEquals(2, withFiller!!.matchedWords)
        assertEquals(2, withFiller.totalWords)
        assertTrue(withFiller.isUnderstood)

        val punctuationOnly = computeIntelligibility(targetText = target, transcript = "...")
        assertNotNull(punctuationOnly)
        assertEquals(0, punctuationOnly!!.matchedWords)
        assertEquals(2, punctuationOnly.totalWords)
        assertEquals(0f, punctuationOnly.ratio, 1e-6f)
        assertFalse(punctuationOnly.isUnderstood)

        assertNull(computeIntelligibility(targetText = "   ", transcript = "hello"))
    }

    @Test
    fun `computeIntelligibilityDiff highlights unmatched target words and matches computeIntelligibility`() {
        val target = "I'll look into this issue right away."
        val transcript = "I'll look this issue away"
        val diff = computeIntelligibilityDiff(targetText = target, transcript = transcript)
        val plain = computeIntelligibility(targetText = target, transcript = transcript)

        assertNotNull(diff)
        assertEquals(plain, diff!!.intelligibility)
        assertEquals(5, diff.intelligibility.matchedWords)
        assertEquals(7, diff.intelligibility.totalWords)
        assertEquals(71, diff.percent)
        assertFalse(diff.isUnderstood)
        assertEquals(listOf("into", "right"), diff.unmatchedWords)
        assertTrue(diff.wordDiffs.first { it.word == "I'll" }.matched)
        assertFalse(diff.wordDiffs.first { it.word == "into" }.matched)
    }

    @Test
    fun `cf transcribe session is isolated from Gemini stats and four-state mastery but counts practice and today review`() {
        val phrase = PracticePhrase(
            id = "p1",
            level = PhraseLevel.ANCHOR,
            titleZh = "测试句",
            englishText = "We ship small changes every day.",
            chineseMeaning = "我们每天发布小改动。",
            ipaUs = "",
            ipaUk = "",
            focusHintZh = ""
        )
        val tz = TimeZone.getTimeZone("UTC")
        val nowMillis = 1_750_000_000_000L
        val yesterdayMillis = nowMillis - 24L * 3600L * 1000L

        val cfOnlySession = PracticeSession(
            id = "cf1",
            mode = "ACCENT",
            targetText = phrase.englishText,
            transcript = phrase.englishText,
            overallScore = 100,
            accuracyScore = 0,
            fluencyScore = 0,
            intonationScore = 0,
            rhythmScore = 0,
            summaryFeedback = "$CF_TRANSCRIBE_SESSION_MARKER 可懂度 100%（6/6 词被识别 · 被听懂）",
            createdAt = Timestamp(Date(nowMillis))
        )
        assertTrue(cfOnlySession.isCfTranscribeSession())
        assertFalse(cfOnlySession.isGeminiAccentSession())

        // 1. CF-only session does NOT enter 4-state mastery or Gemini archive stats, but counts attemptCount
        val progressOnlyCf = computePhraseProgressMap(listOf(phrase), listOf(cfOnlySession))[phrase.englishText]!!
        assertEquals(PhraseLearningState.UNLEARNED, progressOnlyCf.state)
        assertNull(progressOnlyCf.bestScore)
        assertEquals(1, progressOnlyCf.attemptCount)

        val statsOnlyCf = computeArchiveStats(listOf(phrase), listOf(cfOnlySession), nowMillis = nowMillis, timeZone = tz)
        assertEquals(0, statsOnlyCf.recentSessionCount)
        assertNull(statsOnlyCf.recentAverageScore)
        assertEquals(0, statsOnlyCf.masteredPhraseCount)
        assertEquals(MasteryStatus.NONE, computeMastery(listOf(cfOnlySession)).status)
        assertEquals(0, computeProfileVoiceStats(listOf(cfOnlySession)).voiceSessionCount)

        // 2. Yesterday's Gemini session + today's CF session: Today Review marks sentence completed today!
        val yesterdayGemini = PracticeSession(
            id = "g1",
            mode = "ACCENT",
            targetText = phrase.englishText,
            transcript = phrase.englishText,
            overallScore = 72,
            accuracyScore = 70,
            fluencyScore = 74,
            intonationScore = 72,
            rhythmScore = 72,
            summaryFeedback = "Good attempt",
            weakWords = listOf("changes"),
            createdAt = Timestamp(Date(yesterdayMillis))
        )
        val reviewBeforeCf = computeTodayReviewRecommendations(
            phrases = listOf(phrase),
            sessions = listOf(yesterdayGemini),
            nowMillis = nowMillis,
            timeZone = tz
        )
        assertEquals(1, reviewBeforeCf.size)

        val reviewAfterCf = computeTodayReviewRecommendations(
            phrases = listOf(phrase),
            sessions = listOf(yesterdayGemini, cfOnlySession),
            nowMillis = nowMillis,
            timeZone = tz
        )
        assertTrue(reviewAfterCf.isEmpty())

        // Progress keeps Gemini score/state and counts both attempts
        val mixedProgress = computePhraseProgressMap(listOf(phrase), listOf(yesterdayGemini, cfOnlySession))[phrase.englishText]!!
        assertEquals(PhraseLearningState.PRACTICED, mixedProgress.state)
        assertEquals(72, mixedProgress.bestScore)
        assertEquals(2, mixedProgress.attemptCount)
    }
}
