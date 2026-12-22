package im.kaiye.vocalab.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import im.kaiye.vocalab.data.audio.DailyPassageSpeed
import im.kaiye.vocalab.data.model.PracticeSession
import im.kaiye.vocalab.ui.components.DAILY_PASSAGE_SESSION_MARKER
import im.kaiye.vocalab.ui.components.computeArchiveStats
import im.kaiye.vocalab.ui.components.isDailyPassageSession
import im.kaiye.vocalab.ui.components.isGeminiAccentSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DailyPassageStoreTest {

    @Test
    fun `store persists listen passes sentence position and check-ins across reloads`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_daily_passage_prefs_1", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        val day1 = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 22, 10, 0, 0)
        }.timeInMillis

        val store = DailyPassageStore(prefs, clockMs = { day1 }, timeZoneProvider = { tz })
        store.recordPassCompleted("work_standup_sprint", DailyPassageSpeed.SPEED_0_8)
        store.recordPassCompleted("work_standup_sprint", DailyPassageSpeed.SPEED_1_0)
        store.updateSentencePosition("work_standup_sprint", 4)
        store.recordCheckIn(
            passageId = "work_standup_sprint",
            passageTitleZh = "每日站会与迭代同步",
            listenPasses = 2,
            speedsUsed = setOf(DailyPassageSpeed.SPEED_0_8, DailyPassageSpeed.SPEED_1_0),
            hasShadowRecording = true,
            hasRetellRecording = true,
            comprehensionPercent = 95
        )

        val reloaded = DailyPassageStore(prefs, clockMs = { day1 }, timeZoneProvider = { tz })
        val snap = reloaded.snapshot.value
        assertTrue(snap.todayCheckedIn)
        assertEquals(1, snap.streakDays)
        assertEquals(1, snap.totalCheckInDays)
        assertEquals(2, snap.recordFor("work_standup_sprint").listenPasses)
        assertEquals(4, snap.recordFor("work_standup_sprint").lastSentenceIndex)
        assertEquals(
            setOf(DailyPassageSpeed.SPEED_0_8, DailyPassageSpeed.SPEED_1_0),
            snap.recordFor("work_standup_sprint").speedsUsed
        )
        assertEquals(1, snap.checkIns.size)
        assertEquals(95, snap.checkIns.first().comprehensionPercent)
        assertTrue(snap.checkIns.first().hasShadowRecording)
        assertTrue(snap.checkIns.first().hasRetellRecording)
    }

    @Test
    fun `computeDailyPassageStreakDays counts consecutive days including yesterday grace`() {
        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        val today = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 22, 14, 0, 0)
        }.timeInMillis

        assertEquals(
            3,
            computeDailyPassageStreakDays(
                setOf("2026-12-20", "2026-12-21", "2026-12-22"),
                nowMillis = today,
                timeZone = tz
            )
        )
        // Not checked in today yet, but checked in yesterday & day before -> streak still 2
        assertEquals(
            2,
            computeDailyPassageStreakDays(
                setOf("2026-12-20", "2026-12-21"),
                nowMillis = today,
                timeZone = tz
            )
        )
        // Gap on Dec 21 -> streak resets to 1 (today only)
        assertEquals(
            1,
            computeDailyPassageStreakDays(
                setOf("2026-12-19", "2026-12-20", "2026-12-22"),
                nowMillis = today,
                timeZone = tz
            )
        )
    }

    @Test
    fun `daily passage check-in session is recognized and excluded from Gemini accent averages`() {
        val checkInSession = PracticeSession(
            id = "dp-1",
            mode = "ACCENT",
            accent = "US",
            title = "每日精听 · 每日站会与迭代同步",
            targetText = "Every morning at nine...",
            overallScore = 95,
            summaryFeedback = "$DAILY_PASSAGE_SESSION_MARKER 每日站会与迭代同步 · 已精听 2 遍"
        )
        assertTrue(checkInSession.isDailyPassageSession())
        assertFalse(checkInSession.isGeminiAccentSession())

        val stats = computeArchiveStats(phrases = emptyList(), sessions = listOf(checkInSession))
        assertEquals(0, stats.recentSessionCount)
    }
}
