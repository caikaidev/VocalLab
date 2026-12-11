package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FluencyDrillModelTest {

    @Test
    fun `recent fluency average returns null when no ACCENT history exists`() {
        assertNull(computeRecentFluencyAverage(emptyList()))

        val dialogueOnly = listOf(
            accentSession(mode = "DIALOGUE", fluency = 88, seconds = 100L)
        )
        assertNull(computeRecentFluencyAverage(dialogueOnly))
    }

    @Test
    fun `recent fluency average uses only latest 10 ACCENT sessions`() {
        val sessions = buildList {
            // 3 older ACCENT sessions with low fluency (should be excluded by limit=10)
            add(accentSession(fluency = 20, seconds = 10L))
            add(accentSession(fluency = 20, seconds = 20L))
            add(accentSession(fluency = 20, seconds = 30L))
            // 10 newer ACCENT sessions with fluency = 80
            for (i in 1..10) {
                add(accentSession(fluency = 80, seconds = 100L + i * 10L))
            }
            // DIALOGUE session with different fluency (should be ignored)
            add(accentSession(mode = "DIALOGUE", fluency = 10, seconds = 999L))
        }

        assertEquals(80, computeRecentFluencyAverage(sessions, limit = 10))
    }

    @Test
    fun `retest summary uses scoreBand and stays on completion layer when band unchanged`() {
        // Raw score changed from 71 to 78, both in GOOD ("良好") band — must NOT claim numeric progress
        val summary = buildFluencyRetestSummary(entryFluencyScore = 71, retestFluencyScore = 78)

        assertEquals(ScoreBand.GOOD, summary.entryBand)
        assertEquals(ScoreBand.GOOD, summary.retestBand)
        assertEquals("语流连贯：良好 → 良好", summary.bandTransitionText)
        assertTrue(summary.statusMessageZh.contains("已完成"))
        assertFalse(summary.statusMessageZh.contains("+7"))
        assertFalse(summary.statusMessageZh.contains("71"))
        assertFalse(summary.statusMessageZh.contains("78"))
    }

    @Test
    fun `retest summary reports band transition cleanly when band changes`() {
        val improved = buildFluencyRetestSummary(entryFluencyScore = 65, retestFluencyScore = 74)
        assertEquals("语流连贯：及格 → 良好", improved.bandTransitionText)
        assertTrue(improved.statusMessageZh.contains("良好"))
        assertFalse(improved.statusMessageZh.contains("+9"))

        val dipped = buildFluencyRetestSummary(entryFluencyScore = 82, retestFluencyScore = 75)
        assertEquals("语流连贯：优秀 → 良好", dipped.bandTransitionText)
        assertTrue(dipped.statusMessageZh.contains("已完成"))
    }

    @Test
    fun `practice phrase effectiveChunks falls back to whole sentence when empty`() {
        val emptyChunksPhrase = PracticePhrase(
            id = "p_empty",
            level = PhraseLevel.ANCHOR,
            titleZh = "测试句",
            englishText = "Hello world.",
            chineseMeaning = "",
            ipaUs = "",
            ipaUk = "",
            focusHintZh = "",
            chunks = emptyList()
        )
        assertEquals(listOf("Hello world."), emptyChunksPhrase.effectiveChunks)
    }

    private fun accentSession(
        mode: String = "ACCENT",
        fluency: Int,
        seconds: Long
    ) = PracticeSession(
        mode = mode,
        targetText = "Sample sentence.",
        overallScore = fluency,
        accuracyScore = fluency,
        fluencyScore = fluency,
        intonationScore = fluency,
        rhythmScore = fluency,
        createdAt = Timestamp(seconds, 0)
    )
}
