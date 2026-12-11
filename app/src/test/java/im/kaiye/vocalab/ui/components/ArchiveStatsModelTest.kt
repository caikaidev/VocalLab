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
import java.util.Calendar
import java.util.TimeZone

class ArchiveStatsModelTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")
    private val nowMillis: Long = utcMillis(2026, 12, 7, 16, 0)

    private val p1 = samplePhrase("p1", "Catalog sentence one.")
    private val p2 = samplePhrase("p2", "Catalog sentence two.")
    private val p3 = samplePhrase("p3", "Catalog sentence three.")
    private val catalog = listOf(p1, p2, p3)

    @Test
    fun `empty sessions returns zeroed five-band distribution and catalog counts`() {
        val stats = computeArchiveStats(catalog, emptyList(), nowMillis, utc)

        assertFalse(stats.hasRecentData)
        assertEquals(0, stats.recentSessionCount)
        assertNull(stats.recentAverageScore)
        assertEquals(0, stats.masteredPhraseCount)
        assertEquals(0, stats.practicedPhraseCount)
        assertEquals(3, stats.totalCatalogPhrases)
        assertEquals(5, stats.scoreBandDistribution.size)
        assertTrue(stats.scoreBandDistribution.all { it.count == 0 && it.fraction == 0f })
        assertTrue(stats.dailyTrendPoints.isEmpty())
    }

    @Test
    fun `excludes typing and dialogue sessions from all archive stats`() {
        val sessions = listOf(
            session(id = "t1", mode = TYPING_MODE, targetText = p1.englishText, overall = 100, timeMillis = utcMillis(2026, 12, 7, 10, 0)),
            session(id = "d1", mode = "DIALOGUE", targetText = p2.englishText, overall = 92, timeMillis = utcMillis(2026, 12, 6, 10, 0))
        )

        val stats = computeArchiveStats(catalog, sessions, nowMillis, utc)

        assertFalse(stats.hasRecentData)
        assertEquals(0, stats.recentSessionCount)
        assertEquals(0, stats.masteredPhraseCount)
        assertEquals(0, stats.practicedPhraseCount)
        assertTrue(stats.dailyTrendPoints.isEmpty())
    }

    @Test
    fun `computes 30-day five-band distribution and excludes sessions older than 30 days`() {
        val sessions = listOf(
            // 35 days ago (Nov 2) -> outside 30-day window for distribution/trend, still counts for catalog mastery
            session(id = "old", targetText = p1.englishText, overall = 90, timeMillis = utcMillis(2026, 11, 2, 10, 0)),
            // Within 30 days: one in each of the 5 ScoreBands
            session(id = "n", targetText = p1.englishText, overall = 94, timeMillis = utcMillis(2026, 12, 1, 9, 0)),
            session(id = "e", targetText = p2.englishText, overall = 82, timeMillis = utcMillis(2026, 12, 2, 9, 0)),
            session(id = "g", targetText = p2.englishText, overall = 75, timeMillis = utcMillis(2026, 12, 3, 9, 0)),
            session(id = "p", targetText = p3.englishText, overall = 64, timeMillis = utcMillis(2026, 12, 4, 9, 0)),
            session(id = "i", targetText = "Custom sentence.", overall = 52, timeMillis = utcMillis(2026, 12, 5, 9, 0))
        )

        val stats = computeArchiveStats(catalog, sessions, nowMillis, utc)

        assertTrue(stats.hasRecentData)
        assertEquals(5, stats.recentSessionCount)
        assertEquals(73, stats.recentAverageScore) // (94+82+75+64+52)/5 = 73.4 -> 73

        // Catalog mastery: p1 mastered (90 & 94), p2 practiced (82 then 75, no streak, <85), p3 practiced (64); custom excluded
        assertEquals(1, stats.masteredPhraseCount)
        assertEquals(3, stats.practicedPhraseCount)
        assertEquals(3, stats.totalCatalogPhrases)

        val byBand = stats.scoreBandDistribution.associateBy { it.band }
        assertEquals(1, byBand.getValue(ScoreBand.NATIVE).count)
        assertEquals(1, byBand.getValue(ScoreBand.EXCELLENT).count)
        assertEquals(1, byBand.getValue(ScoreBand.GOOD).count)
        assertEquals(1, byBand.getValue(ScoreBand.PASS).count)
        assertEquals(1, byBand.getValue(ScoreBand.IMPROVE).count)
        assertEquals(0.2f, byBand.getValue(ScoreBand.NATIVE).fraction, 0.001f)
    }

    @Test
    fun `aggregates daily average trend chronologically and picks latest session as representative`() {
        val sDay1Early = session(id = "d1_early", targetText = p1.englishText, overall = 70, timeMillis = utcMillis(2026, 12, 5, 9, 0))
        val sDay1Late = session(id = "d1_late", targetText = p2.englishText, overall = 90, timeMillis = utcMillis(2026, 12, 5, 19, 30))
        val sDay2 = session(id = "d2", targetText = p1.englishText, overall = 84, timeMillis = utcMillis(2026, 12, 7, 11, 0))

        // Deliberately pass out of order (Firestore returns newest first)
        val stats = computeArchiveStats(catalog, listOf(sDay2, sDay1Late, sDay1Early), nowMillis, utc)

        assertEquals(2, stats.dailyTrendPoints.size)

        val firstDay = stats.dailyTrendPoints[0]
        assertEquals("2026-12-05", firstDay.dayKey)
        assertEquals("12/05", firstDay.dateLabel)
        assertEquals(80, firstDay.roundedScore)
        assertEquals(2, firstDay.sessionCount)
        assertEquals("d1_late", firstDay.representativeSession.id)
        assertEquals(listOf("d1_late", "d1_early"), firstDay.daySessions.map { it.id })

        val secondDay = stats.dailyTrendPoints[1]
        assertEquals("2026-12-07", secondDay.dayKey)
        assertEquals("12/07", secondDay.dateLabel)
        assertEquals(84, secondDay.roundedScore)
        assertEquals(1, secondDay.sessionCount)
        assertEquals("d2", secondDay.representativeSession.id)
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

    private fun samplePhrase(id: String, englishText: String) = PracticePhrase(
        id = id,
        level = PhraseLevel.ANCHOR,
        titleZh = "示例",
        englishText = englishText,
        chineseMeaning = "",
        ipaUs = "",
        ipaUk = "",
        focusHintZh = ""
    )

    private fun session(
        id: String,
        mode: String = "ACCENT",
        targetText: String,
        overall: Int,
        timeMillis: Long?
    ) = PracticeSession(
        id = id,
        mode = mode,
        title = "练习",
        targetText = targetText,
        transcript = targetText,
        overallScore = overall,
        accuracyScore = overall,
        fluencyScore = overall,
        intonationScore = overall,
        rhythmScore = overall,
        createdAt = timeMillis?.let { Timestamp(it / 1000L, 0) }
    )
}
