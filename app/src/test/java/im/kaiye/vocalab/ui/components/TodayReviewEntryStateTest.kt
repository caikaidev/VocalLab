package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TodayReviewEntryStateTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")
    private val nowMillis: Long = utcMillis(2026, 12, 7, 15, 0)

    @Test
    fun `empty recommendation list hides entry bar`() {
        val state = resolveTodayReviewEntryState(emptyList())

        assertFalse(state.visible)
        assertEquals(0, state.pendingCount)
        assertEquals("", state.label)
    }

    @Test
    fun `non-empty recommendation list shows single-line entry with exact count label`() {
        val one = resolveTodayReviewEntryState(listOf(sampleItem("Sentence 1")))
        assertTrue(one.visible)
        assertEquals(1, one.pendingCount)
        assertEquals("今日复习 · 1 句待练 →", one.label)

        val three = resolveTodayReviewEntryState(
            listOf(sampleItem("Sentence 1"), sampleItem("Sentence 2"), sampleItem("Sentence 3"))
        )
        assertTrue(three.visible)
        assertEquals(3, three.pendingCount)
        assertEquals("今日复习 · 3 句待练 →", three.label)
    }

    @Test
    fun `entry count matches derived computeTodayReviewRecommendations size`() {
        val phrases = listOf(
            samplePhrase("p1", "First sentence."),
            samplePhrase("p2", "Second sentence."),
            samplePhrase("p3", "Third sentence."),
            samplePhrase("p4", "Fourth sentence.")
        )
        val sessions = phrases.mapIndexed { idx, phrase ->
            PracticeSession(
                id = "s_$idx",
                mode = "ACCENT",
                title = phrase.titleZh,
                targetText = phrase.englishText,
                transcript = phrase.englishText,
                overallScore = 70,
                accuracyScore = 70,
                fluencyScore = 70,
                intonationScore = 70,
                rhythmScore = 70,
                createdAt = Timestamp(utcMillis(2026, 12, idx + 1, 10, 0) / 1000L, 0)
            )
        }

        val derived = computeTodayReviewRecommendations(phrases, sessions, nowMillis, utc)
        val state = resolveTodayReviewEntryState(derived)

        assertTrue(state.visible)
        assertEquals(derived.size, state.pendingCount)
        assertEquals(TODAY_REVIEW_MAX_ITEMS, state.pendingCount)
        assertEquals("今日复习 · ${derived.size} 句待练 →", state.label)
    }

    private fun sampleItem(text: String) = TodayReviewItem(
        targetText = text,
        phrase = null,
        sourceTopic = "自定义句",
        lastIssueSummary = "上次最低项：发音准确 68分（总分 72）",
        priority = TodayReviewPriority.PRACTICED,
        lastPracticedAtMillis = utcMillis(2026, 12, 6, 10, 0),
        lastOverallScore = 72
    )

    private fun samplePhrase(id: String, text: String) = PracticePhrase(
        id = id,
        level = PhraseLevel.DAILY,
        titleZh = "日常回应",
        englishText = text,
        chineseMeaning = "",
        ipaUs = "",
        ipaUk = "",
        focusHintZh = ""
    )

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(utc).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
