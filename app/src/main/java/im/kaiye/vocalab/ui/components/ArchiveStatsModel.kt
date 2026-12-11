package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

const val ARCHIVE_STATS_WINDOW_DAYS = 30

data class ScoreBandCount(
    val band: ScoreBand,
    val count: Int,
    val fraction: Float
)

data class DailyScoreTrendPoint(
    val dayKey: String,
    val dateLabel: String,
    val dayStartMillis: Long,
    val averageScore: Float,
    val roundedScore: Int,
    val sessionCount: Int,
    val representativeSession: PracticeSession,
    val daySessions: List<PracticeSession>
)

data class ArchiveStatsSummary(
    val recentSessionCount: Int = 0,
    val recentAverageScore: Int? = null,
    val masteredPhraseCount: Int = 0,
    val practicedPhraseCount: Int = 0,
    val totalCatalogPhrases: Int = 0,
    val scoreBandDistribution: List<ScoreBandCount> = ScoreBand.entries.map {
        ScoreBandCount(band = it, count = 0, fraction = 0f)
    },
    val dailyTrendPoints: List<DailyScoreTrendPoint> = emptyList()
) {
    val hasRecentData: Boolean get() = recentSessionCount > 0
}

/**
 * Pure, history-derived statistics for the Review/Archive screen (T11 / Issue #15).
 *
 * Strictly derived from ACCENT [PracticeSession] records without extra storage;
 * TYPING and DIALOGUE sessions are excluded.
 */
fun computeArchiveStats(
    phrases: List<PracticePhrase>,
    sessions: List<PracticeSession>,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
    windowDays: Int = ARCHIVE_STATS_WINDOW_DAYS
): ArchiveStatsSummary {
    val effectiveWindowDays = windowDays.coerceAtLeast(1)
    val startOfToday = startOfDayMillis(nowMillis, timeZone)
    val windowStartMillis = Calendar.getInstance(timeZone).apply {
        timeInMillis = startOfToday
        add(Calendar.DAY_OF_YEAR, -(effectiveWindowDays - 1))
    }.timeInMillis

    // 1. Catalog mastery progress (ACCENT-only via computePhraseProgressMap)
    val progressByText = computePhraseProgressMap(phrases, sessions)
    var masteredCount = 0
    var practicedCount = 0
    for (progress in progressByText.values) {
        if (progress.state != PhraseLearningState.UNLEARNED) {
            practicedCount += 1
            if (progress.state == PhraseLearningState.MASTERED) {
                masteredCount += 1
            }
        }
    }

    // 2. Filter formal Gemini ACCENT sessions within the last [windowDays] calendar days (inclusive of today)
    val recentAccentSessions = sessions.filter { session ->
        if (!session.isGeminiAccentSession()) return@filter false
        val ts = session.createdAt?.toDate()?.time
        ts == null || ts >= windowStartMillis
    }

    if (recentAccentSessions.isEmpty()) {
        return ArchiveStatsSummary(
            recentSessionCount = 0,
            recentAverageScore = null,
            masteredPhraseCount = masteredCount,
            practicedPhraseCount = practicedCount,
            totalCatalogPhrases = phrases.size,
            scoreBandDistribution = ScoreBand.entries.map {
                ScoreBandCount(band = it, count = 0, fraction = 0f)
            },
            dailyTrendPoints = emptyList()
        )
    }

    // 3. ScoreBand 5-tier distribution
    val countsByBand = LinkedHashMap<ScoreBand, Int>(ScoreBand.entries.size).apply {
        ScoreBand.entries.forEach { put(it, 0) }
    }
    var scoreSum = 0L
    for (session in recentAccentSessions) {
        val clamped = session.overallScore.coerceIn(0, 100)
        scoreSum += clamped
        val band = scoreBand(clamped)
        countsByBand[band] = (countsByBand[band] ?: 0) + 1
    }
    val totalRecent = recentAccentSessions.size
    val distribution = ScoreBand.entries.map { band ->
        val count = countsByBand[band] ?: 0
        ScoreBandCount(
            band = band,
            count = count,
            fraction = count.toFloat() / totalRecent.toFloat()
        )
    }

    // 4. Daily average score trend points
    val cal = Calendar.getInstance(timeZone)
    val groupedByDay = LinkedHashMap<Long, MutableList<PracticeSession>>()
    for (session in recentAccentSessions) {
        val effectiveMillis = session.createdAt?.toDate()?.time ?: nowMillis
        val dayStart = startOfDayMillis(effectiveMillis, timeZone)
        groupedByDay.getOrPut(dayStart) { mutableListOf() }.add(session)
    }

    val trendPoints = groupedByDay.entries
        .sortedBy { it.key }
        .map { (dayStart, dayList) ->
            cal.timeInMillis = dayStart
            val year = cal.get(Calendar.YEAR)
            val month = cal.get(Calendar.MONTH) + 1
            val day = cal.get(Calendar.DAY_OF_MONTH)
            val dayKey = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
            val dateLabel = String.format(Locale.US, "%02d/%02d", month, day)

            val newestFirst = dayList.sortedByDescending {
                it.createdAt?.toDate()?.time ?: nowMillis
            }
            val avg = dayList.map { it.overallScore.coerceIn(0, 100) }.average().toFloat()

            DailyScoreTrendPoint(
                dayKey = dayKey,
                dateLabel = dateLabel,
                dayStartMillis = dayStart,
                averageScore = avg,
                roundedScore = avg.roundToInt(),
                sessionCount = dayList.size,
                representativeSession = newestFirst.first(),
                daySessions = newestFirst
            )
        }

    return ArchiveStatsSummary(
        recentSessionCount = totalRecent,
        recentAverageScore = (scoreSum.toDouble() / totalRecent.toDouble()).roundToInt(),
        masteredPhraseCount = masteredCount,
        practicedPhraseCount = practicedCount,
        totalCatalogPhrases = phrases.size,
        scoreBandDistribution = distribution,
        dailyTrendPoints = trendPoints
    )
}
