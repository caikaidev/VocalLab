package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TodayReviewModelTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")
    private val nowMillis: Long = utcMillis(2026, 12, 7, 15, 0)

    private val p1 = samplePhrase("p1", PhraseLevel.ANCHOR, "清晰衔接", "First review sentence.")
    private val p2 = samplePhrase("p2", PhraseLevel.WORK, "会议同步", "Second review sentence.")
    private val p3 = samplePhrase("p3", PhraseLevel.IELTS, "观点展开", "Third review sentence.")
    private val p4 = samplePhrase("p4", PhraseLevel.DAILY, "日常回应", "Fourth review sentence.")
    private val catalog = listOf(p1, p2, p3, p4)

    @Test
    fun `empty or non-accent sessions return empty recommendations`() {
        assertTrue(
            computeTodayReviewRecommendations(catalog, emptyList(), nowMillis, utc).isEmpty()
        )

        val nonAccent = listOf(
            session(mode = "DIALOGUE", targetText = p1.englishText, overall = 68, timeMillis = utcMillis(2026, 12, 5, 10, 0)),
            session(mode = TYPING_MODE, targetText = p2.englishText, overall = 60, timeMillis = utcMillis(2026, 12, 5, 11, 0))
        )
        assertTrue(
            computeTodayReviewRecommendations(catalog, nonAccent, nowMillis, utc).isEmpty()
        )
    }

    @Test
    fun `excludes sentences practiced today and unsynced null-timestamp sessions`() {
        val sessions = listOf(
            // Practiced yesterday AND today -> excluded
            session(targetText = p1.englishText, overall = 65, timeMillis = utcMillis(2026, 12, 6, 10, 0)),
            session(targetText = p1.englishText, overall = 70, timeMillis = utcMillis(2026, 12, 7, 9, 0)),
            // Unsynced session (createdAt == null) -> treated as today -> excluded
            session(targetText = p2.englishText, overall = 62, timeMillis = null),
            // Practiced yesterday only -> included
            session(targetText = p3.englishText, overall = 72, timeMillis = utcMillis(2026, 12, 6, 18, 0))
        )

        val result = computeTodayReviewRecommendations(catalog, sessions, nowMillis, utc)

        assertEquals(1, result.size)
        assertEquals(p3.englishText, result.single().targetText)
        assertEquals(p3, result.single().phrase)
        assertEquals("雅思口语 · 观点展开", result.single().sourceTopic)
    }

    @Test
    fun `ranks active weak word above progressed above practiced and caps at 3`() {
        val sessions = listOf(
            // p1: PRACTICED only (earliest, Dec 1)
            session(targetText = p1.englishText, overall = 70, fluency = 58, timeMillis = utcMillis(2026, 12, 1, 10, 0)),
            // p2: PROGRESSED (65 -> 78, delta +13, not mastered, Dec 3)
            session(targetText = p2.englishText, overall = 65, timeMillis = utcMillis(2026, 12, 2, 10, 0)),
            session(targetText = p2.englishText, overall = 78, intonation = 66, timeMillis = utcMillis(2026, 12, 3, 10, 0)),
            // p3: ACTIVE_WEAK_WORD (even though most recent, Dec 6; "third" is unique to p3 so it stays ungraduated)
            session(
                targetText = p3.englishText,
                overall = 88,
                accuracy = 74,
                weakWords = listOf("third"),
                timeMillis = utcMillis(2026, 12, 6, 10, 0)
            ),
            // p4: PRACTICED (later than p1, Dec 5) -> should be cut off by maxItems = 3
            session(targetText = p4.englishText, overall = 71, timeMillis = utcMillis(2026, 12, 5, 10, 0))
        )

        val result = computeTodayReviewRecommendations(catalog, sessions, nowMillis, utc)

        assertEquals(3, result.size)
        assertEquals(p3.englishText, result[0].targetText)
        assertEquals(TodayReviewPriority.ACTIVE_WEAK_WORD, result[0].priority)
        assertTrue(result[0].lastIssueSummary.contains("third"))

        assertEquals(p2.englishText, result[1].targetText)
        assertEquals(TodayReviewPriority.PROGRESSED, result[1].priority)
        assertTrue(result[1].lastIssueSummary.contains("语调自然"))

        assertEquals(p1.englishText, result[2].targetText)
        assertEquals(TodayReviewPriority.PRACTICED, result[2].priority)
        assertTrue(result[2].lastIssueSummary.contains("语流连贯"))
    }

    @Test
    fun `within same priority orders by earliest last-practiced time first`() {
        val sessions = listOf(
            // p1 last practiced Dec 5
            session(targetText = p1.englishText, overall = 70, timeMillis = utcMillis(2026, 12, 5, 10, 0)),
            // p2 last practiced Dec 2 (oldest)
            session(targetText = p2.englishText, overall = 72, timeMillis = utcMillis(2026, 12, 2, 10, 0)),
            // p3 last practiced Dec 4
            session(targetText = p3.englishText, overall = 68, timeMillis = utcMillis(2026, 12, 1, 10, 0)),
            session(targetText = p3.englishText, overall = 72, timeMillis = utcMillis(2026, 12, 4, 10, 0))
        )

        val result = computeTodayReviewRecommendations(catalog, sessions, nowMillis, utc)

        assertEquals(listOf(p2.englishText, p3.englishText, p1.englishText), result.map { it.targetText })
    }

    @Test
    fun `graduated weak word no longer boosts mastered sentence into review list`() {
        val sessions = listOf(
            // p1 had weak word "clear" on Dec 1, mastered on Dec 2
            session(
                targetText = p1.englishText,
                transcript = "First clear sentence",
                overall = 74,
                weakWords = listOf("clear"),
                timeMillis = utcMillis(2026, 12, 1, 10, 0)
            ),
            session(
                targetText = p1.englishText,
                transcript = "First clear sentence",
                overall = 90,
                weakWords = emptyList(),
                timeMillis = utcMillis(2026, 12, 2, 10, 0)
            ),
            // Two more distinct sentences with "clear" correct -> graduates "clear" (3 distinct sentences)
            session(
                targetText = p2.englishText,
                transcript = "Second clear sentence",
                overall = 88,
                weakWords = emptyList(),
                timeMillis = utcMillis(2026, 12, 3, 10, 0)
            ),
            session(
                targetText = p3.englishText,
                transcript = "Third clear sentence",
                overall = 89,
                weakWords = emptyList(),
                timeMillis = utcMillis(2026, 12, 4, 10, 0)
            )
        )

        val result = computeTodayReviewRecommendations(catalog, sessions, nowMillis, utc)

        assertTrue(result.isEmpty())
    }

    @Test
    fun `custom sentence is supported with fallback topic and null phrase`() {
        val customText = "Let's align on the rollout timeline."
        val sessions = listOf(
            session(
                targetText = customText,
                title = "自定义句",
                overall = 73,
                rhythm = 61,
                timeMillis = utcMillis(2026, 12, 5, 14, 0)
            )
        )

        val result = computeTodayReviewRecommendations(catalog, sessions, nowMillis, utc)

        assertEquals(1, result.size)
        val item = result.single()
        assertEquals(customText, item.targetText)
        assertNull(item.phrase)
        assertEquals("自定义句", item.sourceTopic)
        assertTrue(item.lastIssueSummary.contains("重音节奏"))
    }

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

    private fun samplePhrase(
        id: String,
        level: PhraseLevel,
        titleZh: String,
        englishText: String
    ) = PracticePhrase(
        id = id,
        level = level,
        titleZh = titleZh,
        englishText = englishText,
        chineseMeaning = "",
        ipaUs = "",
        ipaUk = "",
        focusHintZh = ""
    )

    private fun session(
        mode: String = "ACCENT",
        title: String = "练习",
        targetText: String,
        transcript: String = targetText,
        overall: Int,
        accuracy: Int = overall,
        fluency: Int = overall,
        intonation: Int = overall,
        rhythm: Int = overall,
        weakWords: List<String> = emptyList(),
        timeMillis: Long?
    ) = PracticeSession(
        id = "s_${targetText.hashCode()}_${timeMillis ?: 0L}",
        mode = mode,
        title = title,
        targetText = targetText,
        transcript = transcript,
        overallScore = overall,
        accuracyScore = accuracy,
        fluencyScore = fluency,
        intonationScore = intonation,
        rhythmScore = rhythm,
        weakWords = weakWords,
        createdAt = timeMillis?.let { Timestamp(it / 1000L, 0) }
    )
}
