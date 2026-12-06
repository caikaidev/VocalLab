package com.example.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
