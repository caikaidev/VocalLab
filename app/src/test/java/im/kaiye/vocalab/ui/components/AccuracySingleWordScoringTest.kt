package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.ai.parseSingleWordScoreJson
import im.kaiye.vocalab.data.model.ScoringMode
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.WordRating
import im.kaiye.vocalab.ui.screens.resolveAccuracyDrillNextLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccuracySingleWordScoringTest {

    private val sampleItem = AccuracyDrillItem(
        word = "three",
        occurrenceCount = 2,
        sentenceText = "We have three tasks left.",
        sentenceTitle = "进度汇报",
        wordIpa = "/θriː/",
        minimalPair = findMinimalPair("three")
    )

    private val sampleUsage = TokenUsageResult(
        operation = UsageOperation.ACCENT_SCORING,
        modelName = "gemini-test",
        promptTokens = 50L,
        candidatesTokens = 30L,
        thoughtsTokens = 0L,
        totalTokens = 80L,
        audioSeconds = 1.1,
        costUsd = 0.0001,
        label = "单词专练 · three"
    )

    @Test
    fun resolveAccuracyDrillSingleWordTarget_resolvesWordStepsAndSkipsFullSentence() {
        val repeat1 = resolveAccuracyDrillSingleWordTarget(sampleItem, AccuracyDrillSubStep.WORD_REPEAT_1)
        assertNotNull(repeat1)
        assertEquals("three", repeat1?.word)
        assertEquals("/θriː/", repeat1?.expectedIpa)

        val repeat2 = resolveAccuracyDrillSingleWordTarget(sampleItem, AccuracyDrillSubStep.WORD_REPEAT_2)
        assertEquals("three", repeat2?.word)

        val pairTarget = resolveAccuracyDrillSingleWordTarget(sampleItem, AccuracyDrillSubStep.MINIMAL_PAIR_TARGET)
        assertEquals("three", pairTarget?.word)

        val pairContrast = resolveAccuracyDrillSingleWordTarget(sampleItem, AccuracyDrillSubStep.MINIMAL_PAIR_CONTRAST)
        assertEquals("free", pairContrast?.word)
        assertEquals("/friː/", pairContrast?.expectedIpa)

        assertNull(resolveAccuracyDrillSingleWordTarget(sampleItem, AccuracyDrillSubStep.FULL_SENTENCE))
    }

    @Test
    fun parseSingleWordScoreJson_parsesMarkdownWrappedAndDerivesDefaults() {
        val fenced = """
            ```json
            {
              "heardText": "three",
              "score": 88,
              "expectedIpa": "/θriː/",
              "rating": "GOOD",
              "tipZh": "咬舌送气清晰，继续保持。"
            }
            ```
        """.trimIndent()

        val parsed = parseSingleWordScoreJson(
            rawText = fenced,
            targetWord = "three",
            fallbackIpa = "/θriː/",
            usageResult = sampleUsage
        )
        assertEquals("three", parsed.targetWord)
        assertEquals(88, parsed.score)
        assertEquals(WordRating.GOOD, parsed.rating)
        assertEquals("three", parsed.heardText)
        assertEquals("咬舌送气清晰，继续保持。", parsed.tipZh)

        val fallbackParsed = parseSingleWordScoreJson(
            rawText = """{"heardText":"free","score":52,"expectedIpa":"","rating":"UNKNOWN","tipZh":""}""",
            targetWord = "three",
            fallbackIpa = "/θriː/",
            usageResult = sampleUsage
        )
        assertEquals(52, fallbackParsed.score)
        assertEquals(WordRating.NEEDS_WORK, fallbackParsed.rating)
        assertEquals("/θriː/", fallbackParsed.expectedIpa)
        assertEquals(true, fallbackParsed.tipZh.isNotBlank())
    }

    @Test
    fun scoreSingleWordFromCfTranscript_distinguishesMatchAndMismatch() {
        val hit = scoreSingleWordFromCfTranscript(
            targetWord = "three",
            expectedIpa = "/θriː/",
            transcript = "Three.",
            modelName = "cf-whisper",
            audioSeconds = 0.9
        )
        assertEquals(WordRating.GOOD, hit.rating)
        assertEquals(ScoringMode.CF_TRANSCRIBE, hit.scoringMode)
        assertEquals(true, hit.score >= 80)

        val miss = scoreSingleWordFromCfTranscript(
            targetWord = "three",
            expectedIpa = "/θriː/",
            transcript = "free",
            modelName = "cf-whisper",
            audioSeconds = 0.9
        )
        assertEquals(WordRating.NEEDS_WORK, miss.rating)
        assertEquals(true, miss.score < 60)
    }

    @Test
    fun resolveAccuracyDrillNextLabel_matchesAllSubSteps() {
        assertEquals(
            "下一步：目标词第 2 遍",
            resolveAccuracyDrillNextLabel(sampleItem, 0, 2, AccuracyDrillSubStep.WORD_REPEAT_1)
        )
        assertEquals(
            "下一步：最小对立对",
            resolveAccuracyDrillNextLabel(sampleItem, 0, 2, AccuracyDrillSubStep.WORD_REPEAT_2)
        )
        assertEquals(
            "下一步：跟读对立词「free」",
            resolveAccuracyDrillNextLabel(sampleItem, 0, 2, AccuracyDrillSubStep.MINIMAL_PAIR_TARGET)
        )
        assertEquals(
            "下一步：整句跟读",
            resolveAccuracyDrillNextLabel(sampleItem, 0, 2, AccuracyDrillSubStep.MINIMAL_PAIR_CONTRAST)
        )
        assertEquals(
            "下一个词（2/2）",
            resolveAccuracyDrillNextLabel(sampleItem, 0, 2, AccuracyDrillSubStep.FULL_SENTENCE)
        )
        assertEquals(
            "进入复测",
            resolveAccuracyDrillNextLabel(sampleItem, 1, 2, AccuracyDrillSubStep.FULL_SENTENCE)
        )
    }
}
