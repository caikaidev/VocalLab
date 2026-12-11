package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PronunciationReport
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import org.junit.Assert.assertEquals
import org.junit.Test

class PronunciationReportPrimaryActionTest {

    @Test
    fun `mastered phrase always maps to next phrase`() {
        val report = sampleReport(overall = 88, accuracy = 86, fluency = 82, intonation = 90, rhythm = 89)
        val action = resolveReportPrimaryAction(report, PhraseMastery(MasteryStatus.MASTERED))
        assertEquals("下一句", action.label)
        assertEquals(ReportPrimaryActionKind.NEXT_PHRASE, action.kind)
    }

    @Test
    fun `blocked accuracy maps to accuracy drill`() {
        val report = sampleReport(overall = 81, accuracy = 55, fluency = 88, intonation = 86, rhythm = 84)
        val action = resolveReportPrimaryAction(
            report,
            PhraseMastery(MasteryStatus.BLOCKED, blockedLabel = ScoreDimension.ACCURACY.labelZh)
        )
        assertEquals("准确度专练", action.label)
        assertEquals(ReportPrimaryActionKind.ACCURACY_DRILL, action.kind)
    }

    @Test
    fun `blocked fluency maps to fluency drill`() {
        val report = sampleReport(overall = 81, accuracy = 88, fluency = 55, intonation = 86, rhythm = 84)
        val action = resolveReportPrimaryAction(
            report,
            PhraseMastery(MasteryStatus.BLOCKED, blockedLabel = ScoreDimension.FLUENCY.labelZh)
        )
        assertEquals("流利度专练", action.label)
        assertEquals(ReportPrimaryActionKind.FLUENCY_DRILL, action.kind)
    }

    @Test
    fun `below floor line maps to play demo`() {
        val report = sampleReport(overall = 54, accuracy = 50, fluency = 52, intonation = 58, rhythm = 56)
        val action = resolveReportPrimaryAction(report, PhraseMastery(MasteryStatus.NONE))
        assertEquals("先听示范", action.label)
        assertEquals(ReportPrimaryActionKind.PLAY_DEMO, action.kind)
    }

    @Test
    fun `weakest accuracy maps to accuracy drill`() {
        val report = sampleReport(overall = 74, accuracy = 63, fluency = 78, intonation = 79, rhythm = 76)
        val action = resolveReportPrimaryAction(report, PhraseMastery(MasteryStatus.NONE))
        assertEquals("准确度专练", action.label)
        assertEquals(ReportPrimaryActionKind.ACCURACY_DRILL, action.kind)
    }

    @Test
    fun `weakest fluency maps to fluency drill`() {
        val report = sampleReport(overall = 75, accuracy = 80, fluency = 66, intonation = 78, rhythm = 76)
        val action = resolveReportPrimaryAction(report, PhraseMastery(MasteryStatus.ONE_MORE))
        assertEquals("流利度专练", action.label)
        assertEquals(ReportPrimaryActionKind.FLUENCY_DRILL, action.kind)
    }

    @Test
    fun `weakest intonation or rhythm maps to shadowing demo`() {
        val report = sampleReport(overall = 76, accuracy = 80, fluency = 79, intonation = 78, rhythm = 67)
        val action = resolveReportPrimaryAction(report, PhraseMastery(MasteryStatus.NONE))
        assertEquals("影子跟读（听示范）", action.label)
        assertEquals(ReportPrimaryActionKind.PLAY_DEMO, action.kind)
    }

    private fun sampleReport(
        overall: Int,
        accuracy: Int,
        fluency: Int,
        intonation: Int,
        rhythm: Int
    ) = PronunciationReport(
        targetText = "I'd love to schedule a quick sync tomorrow.",
        transcript = "I'd love to schedule a quick sync tomorrow.",
        overallScore = overall,
        accuracyScore = accuracy,
        fluencyScore = fluency,
        intonationScore = intonation,
        rhythmScore = rhythm,
        summaryFeedback = "整体清晰。",
        wordFeedbacks = emptyList(),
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
