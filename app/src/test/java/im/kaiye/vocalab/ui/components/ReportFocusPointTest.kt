package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PronunciationReport
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.WordFeedback
import im.kaiye.vocalab.data.model.WordRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportFocusPointTest {

    @Test
    fun `prefers NEEDS_WORK word over FAIR and uses tip with weakest dimension`() {
        val report = sampleReport(
            accuracy = 62,
            fluency = 82,
            intonation = 84,
            rhythm = 80,
            wordFeedbacks = listOf(
                WordFeedback("Yesterday", "/ˈjestərdeɪ/", WordRating.GOOD, "发音自然"),
                WordFeedback("structured", "/ˈstrʌktʃərd/", WordRating.FAIR, "重音偏后"),
                WordFeedback("finished", "/ˈfɪnɪʃt/", WordRating.NEEDS_WORK, "词尾 /t/ 发得偏轻。注意不要发成 /d/。")
            )
        )

        val focus = buildReportFocusSentence(report)
        assertEquals("先攻『finished』（音素准确）：词尾 /t/ 发得偏轻", focus)
    }

    @Test
    fun `falls back to word plus IPA and dimension when weak word tip is blank`() {
        val report = sampleReport(
            accuracy = 78,
            fluency = 64,
            intonation = 80,
            rhythm = 82,
            wordFeedbacks = listOf(
                WordFeedback("wiring", "/ˈwaɪərɪŋ/", WordRating.FAIR, "   ")
            )
        )

        val focus = buildReportFocusSentence(report)
        assertEquals("先攻『wiring』/ˈwaɪərɪŋ/，重点打磨语流连贯", focus)
    }

    @Test
    fun `does not fabricate word or IPA when both tip and IPA are blank`() {
        val report = sampleReport(
            accuracy = 80,
            fluency = 82,
            intonation = 85,
            rhythm = 68,
            wordFeedbacks = listOf(
                WordFeedback("developers", "", WordRating.NEEDS_WORK, "")
            )
        )

        val focus = buildReportFocusSentence(report)
        assertEquals("先攻『developers』，重点打磨重音节奏", focus)
    }

    @Test
    fun `falls back to generic weakest dimension hint when wordFeedbacks is empty or all GOOD`() {
        val emptyWordsReport = sampleReport(
            accuracy = 86,
            fluency = 74,
            intonation = 88,
            rhythm = 85,
            wordFeedbacks = emptyList()
        )
        assertEquals(ScoreDimension.FLUENCY.genericFocusHintZh, buildReportFocusSentence(emptyWordsReport))
        assertFalse(buildReportFocusSentence(emptyWordsReport).contains("『"))

        val allGoodReport = sampleReport(
            accuracy = 89,
            fluency = 87,
            intonation = 82,
            rhythm = 90,
            wordFeedbacks = listOf(
                WordFeedback("Yesterday", "/ˈjestərdeɪ/", WordRating.GOOD, "自然清晰")
            )
        )
        assertEquals(ScoreDimension.INTONATION.genericFocusHintZh, buildReportFocusSentence(allGoodReport))
        assertTrue(buildReportFocusSentence(allGoodReport).contains("语调自然"))
    }

    private fun sampleReport(
        accuracy: Int,
        fluency: Int,
        intonation: Int,
        rhythm: Int,
        wordFeedbacks: List<WordFeedback>
    ) = PronunciationReport(
        targetText = "Yesterday I finished the structured output.",
        transcript = "Yesterday I finished the structured output.",
        overallScore = (accuracy + fluency + intonation + rhythm) / 4,
        accuracyScore = accuracy,
        fluencyScore = fluency,
        intonationScore = intonation,
        rhythmScore = rhythm,
        summaryFeedback = "整体清晰",
        wordFeedbacks = wordFeedbacks,
        usage = TokenUsageResult(
            operation = UsageOperation.ACCENT_SCORING,
            modelName = "gemini-test",
            promptTokens = 100L,
            candidatesTokens = 50L,
            thoughtsTokens = 0L,
            totalTokens = 150L,
            audioSeconds = 3.2,
            costUsd = 0.0001,
            label = "test"
        )
    )
}
