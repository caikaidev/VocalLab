package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PracticeSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordMasteryTest {

    @Test
    fun `empty sessions or no weak words returns empty summary with hasData false`() {
        val empty = computeWordMastery(emptyList())
        assertFalse(empty.hasData)
        assertEquals(0, empty.graduatedCount)
        assertEquals(0, empty.activeWeakCount)
        assertTrue(empty.activeWeakWords.isEmpty())
        assertTrue(empty.graduatedWords.isEmpty())

        val noWeak = computeWordMastery(
            listOf(
                accentSession(
                    targetText = "Sentence one.",
                    transcript = "Sentence one.",
                    weakWords = emptyList()
                )
            )
        )
        assertFalse(noWeak.hasData)
    }

    @Test
    fun `word graduates only after correct evidence in at least 3 distinct target sentences`() {
        val sessions = listOf(
            // "result" flagged weak in S1
            accentSession(
                targetText = "Sentence one about result.",
                transcript = "Sentence one about result.",
                weakWords = listOf("Result,")
            ),
            // Correct in S1
            accentSession(
                targetText = "Sentence one about result.",
                transcript = "Sentence one about result.",
                weakWords = emptyList()
            ),
            // Correct in S2
            accentSession(
                targetText = "Sentence two checks the result file.",
                transcript = "Sentence two checks the result file.",
                weakWords = emptyList()
            ),
            // Correct in S3 -> 3rd distinct targetText => graduated
            accentSession(
                targetText = "Sentence three covers empty-result cases.",
                transcript = "Sentence three covers empty result cases.",
                weakWords = emptyList()
            )
        )

        val summary = computeWordMastery(sessions)

        assertTrue(summary.hasData)
        assertEquals(1, summary.graduatedCount)
        assertEquals(setOf("result"), summary.graduatedWords)
        assertEquals(0, summary.activeWeakCount)
        assertTrue(summary.activeWeakWords.isEmpty())
    }

    @Test
    fun `repeating the same sentence 3 times correctly does not graduate a weak word`() {
        val sameSentence = "Yesterday I finished the structured output."
        val sessions = listOf(
            accentSession(targetText = sameSentence, transcript = sameSentence, weakWords = listOf("structured")),
            accentSession(targetText = sameSentence, transcript = sameSentence, weakWords = emptyList()),
            accentSession(targetText = sameSentence, transcript = sameSentence, weakWords = emptyList()),
            accentSession(targetText = sameSentence, transcript = sameSentence, weakWords = emptyList())
        )

        val summary = computeWordMastery(sessions)

        assertEquals(0, summary.graduatedCount)
        assertEquals(1, summary.activeWeakCount)
        val entry = summary.activeWeakWords.single()
        assertEquals("structured", entry.word)
        assertEquals(1, entry.occurrenceCount)
        assertEquals(setOf(sameSentence), entry.weakSentences)
        assertEquals(setOf(sameSentence), entry.correctSentences)
    }

    @Test
    fun `requires whole-word match in transcript and ignores empty transcripts and dialogue sessions`() {
        val sessions = listOf(
            // "in" is weak in S1
            accentSession(
                targetText = "S1 in",
                transcript = "S1 in",
                weakWords = listOf("IN")
            ),
            // Transcript has "wiring" and "finished" (substring "in"), NOT standalone word "in"
            accentSession(
                targetText = "S2 wiring",
                transcript = "I finished wiring it.",
                weakWords = emptyList()
            ),
            // Empty transcript must not count as correct evidence
            accentSession(
                targetText = "S3 empty",
                transcript = "",
                weakWords = emptyList()
            ),
            // DIALOGUE sessions must be ignored completely (both weakWords and correct evidence)
            accentSession(
                mode = "DIALOGUE",
                targetText = "D1",
                transcript = "in the morning",
                weakWords = listOf("dialogueonly")
            ),
            accentSession(
                mode = "DIALOGUE",
                targetText = "D2",
                transcript = "in the office",
                weakWords = emptyList()
            ),
            accentSession(
                mode = "DIALOGUE",
                targetText = "D3",
                transcript = "in the park",
                weakWords = emptyList()
            ),
            // Only 1 valid ACCENT sentence containing standalone "in"
            accentSession(
                targetText = "S4 valid",
                transcript = "I study in the morning.",
                weakWords = emptyList()
            )
        )

        val summary = computeWordMastery(sessions)

        assertEquals(0, summary.graduatedCount)
        assertEquals(listOf("in"), summary.activeWeakWords.map { it.word })
        assertEquals(setOf("S4 valid"), summary.activeWeakWords.single().correctSentences)
    }

    @Test
    fun `active weak words are sorted by occurrence count descending with graduated excluded`() {
        val sessions = listOf(
            accentSession(targetText = "S1", transcript = "alpha beta gamma", weakWords = listOf("Alpha", "beta", "gamma")),
            accentSession(targetText = "S2", transcript = "beta gamma", weakWords = listOf("BETA", "gamma")),
            accentSession(targetText = "S3", transcript = "beta alpha", weakWords = listOf("beta")),
            // alpha read correctly in S3, S4, S5 -> graduates despite appearing weak in S1
            accentSession(targetText = "S4", transcript = "alpha only", weakWords = emptyList()),
            accentSession(targetText = "S5", transcript = "another alpha sentence", weakWords = emptyList())
        )

        val summary = computeWordMastery(sessions)

        assertEquals(setOf("alpha"), summary.graduatedWords)
        assertEquals(1, summary.graduatedCount)
        assertEquals(2, summary.activeWeakCount)
        assertEquals(listOf("beta", "gamma"), summary.activeWeakWords.map { it.word })
        assertEquals(listOf(3, 2), summary.activeWeakWords.map { it.occurrenceCount })
    }

    @Test
    fun `contraction weak words normalize consistently and match transcript variants`() {
        val sessions = listOf(
            accentSession(targetText = "S1", transcript = "It doesn't work.", weakWords = listOf("Doesn’t")),
            accentSession(targetText = "S2", transcript = "She doesn't know.", weakWords = emptyList()),
            accentSession(targetText = "S3", transcript = "He doesn’t mind.", weakWords = emptyList()),
            accentSession(targetText = "S4", transcript = "That doesnt matter.", weakWords = emptyList())
        )

        val summary = computeWordMastery(sessions)

        assertEquals(setOf("doesn't"), summary.graduatedWords)
        assertEquals(0, summary.activeWeakCount)
    }

    private fun accentSession(
        mode: String = "ACCENT",
        targetText: String,
        transcript: String,
        weakWords: List<String>
    ) = PracticeSession(
        mode = mode,
        targetText = targetText,
        transcript = transcript,
        weakWords = weakWords
    )
}
