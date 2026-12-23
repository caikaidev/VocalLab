package im.kaiye.vocalab.data.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KaraokeTimingModelTest {

    @Test
    fun `tokenizeSentenceWords preserves punctuation and exact char ranges`() {
        val sentence = "Every morning at nine, our team meets for a ten-minute standup."
        val tokens = tokenizeSentenceWords(sentence)

        assertEquals(11, tokens.size)
        assertEquals("Every", tokens[0].displayText)
        assertEquals("every", tokens[0].cleanWord)
        assertEquals("nine,", tokens[3].displayText)
        assertEquals("nine", tokens[3].cleanWord)
        assertEquals("ten-minute", tokens[9].displayText)
        assertEquals("standup.", tokens[10].displayText)

        tokens.forEachIndexed { idx, token ->
            assertEquals(idx, token.index)
            assertEquals(token.displayText, sentence.substring(token.startChar, token.endChar))
        }
    }

    @Test
    fun `estimateSentenceDurationMs scales smoothly with playback speed`() {
        val tokens = tokenizeSentenceWords("We usually share a quick update so the sprint stays on track.")
        val dur06 = estimateSentenceDurationMs(tokens, 0.6f)
        val dur08 = estimateSentenceDurationMs(tokens, 0.8f)
        val dur10 = estimateSentenceDurationMs(tokens, 1.0f)
        val dur12 = estimateSentenceDurationMs(tokens, 1.2f)

        assertTrue("0.6x ($dur06) should be slower than 0.8x ($dur08)", dur06 > dur08)
        assertTrue("0.8x ($dur08) should be slower than 1.0x ($dur10)", dur08 > dur10)
        assertTrue("1.0x ($dur10) should be slower than 1.2x ($dur12)", dur10 > dur12)
    }

    @Test
    fun `buildWordTimings covers full duration contiguously and weights long words higher`() {
        val tokens = tokenizeSentenceWords("I finished a comprehensive retrospective.")
        val totalMs = 4_000L
        val timings = buildWordTimings(tokens, totalMs)

        assertEquals(tokens.size, timings.size)
        assertEquals(0L, timings.first().startMs)
        assertEquals(totalMs, timings.last().endMs)
        for (i in 1 until timings.size) {
            assertEquals(timings[i - 1].endMs, timings[i].startMs)
            assertTrue(timings[i].endMs >= timings[i].startMs)
        }

        val shortWordMs = timings[2].endMs - timings[2].startMs // "a"
        val longWordMs = timings[4].endMs - timings[4].startMs // "retrospective."
        assertTrue(
            "Long punctuated word ($longWordMs ms) should get more time than 'a' ($shortWordMs ms)",
            longWordMs > shortWordMs * 2
        )
    }

    @Test
    fun `resolveActiveWordIndex maps positions monotonically across word windows`() {
        val tokens = tokenizeSentenceWords("Good code reviews build trust.")
        val timings = buildWordTimings(tokens, 2_500L)

        assertEquals(-1, resolveActiveWordIndex(timings, -10L))
        assertEquals(0, resolveActiveWordIndex(timings, 0L))
        assertEquals(tokens.lastIndex, resolveActiveWordIndex(timings, 2_500L))
        assertEquals(tokens.lastIndex, resolveActiveWordIndex(timings, 9_999L))

        var prevIdx = 0
        for (ms in 0L..2_500L step 50L) {
            val idx = resolveActiveWordIndex(timings, ms)
            assertTrue("Index must never move backward ($idx < $prevIdx at $ms ms)", idx >= prevIdx)
            prevIdx = idx
        }
        assertEquals(tokens.lastIndex, prevIdx)
    }

    @Test
    fun `resolveWordIndexForCharRange maps TTS onRangeStart offsets accurately`() {
        val sentence = "Before leaving, we made plans."
        val tokens = tokenizeSentenceWords(sentence)

        assertEquals(0, resolveWordIndexForCharRange(tokens, 0, 6)) // "Before"
        assertEquals(1, resolveWordIndexForCharRange(tokens, 7, 14)) // "leaving"
        assertEquals(2, resolveWordIndexForCharRange(tokens, 16, 18)) // "we"
        assertEquals(4, resolveWordIndexForCharRange(tokens, 24, 29)) // "plans"
    }
}
