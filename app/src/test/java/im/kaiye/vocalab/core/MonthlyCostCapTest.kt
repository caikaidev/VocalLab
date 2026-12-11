package im.kaiye.vocalab.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class MonthlyCostCapTest {

    private fun millisOf(
        year: Int,
        monthZeroBased: Int,
        day: Int,
        hour: Int = 12,
        minute: Int = 0,
        second: Int = 0,
        tz: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")
    ): Long = Calendar.getInstance(tz).apply {
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, monthZeroBased)
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, second)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun `computeLocalCalendarMonthCostUsd sums only current calendar month and resets across month boundary`() {
        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        val nowDec = millisOf(2026, Calendar.DECEMBER, 8, 13, 0, tz = tz)
        val entries = listOf(
            // Same month (Dec 2026)
            MonthlyCostEntry(millisOf(2026, Calendar.DECEMBER, 1, 0, 1, tz = tz), 0.25),
            MonthlyCostEntry(millisOf(2026, Calendar.DECEMBER, 8, 12, 30, tz = tz), 0.75),
            // Pending server timestamp (null -> treated as now)
            MonthlyCostEntry(null, 0.10),
            // Previous month (Nov 2026) -> excluded
            MonthlyCostEntry(millisOf(2026, Calendar.NOVEMBER, 30, 23, 59, tz = tz), 4.50),
            // Same month, previous year (Dec 2025) -> excluded
            MonthlyCostEntry(millisOf(2025, Calendar.DECEMBER, 8, 12, 0, tz = tz), 3.00),
            // Invalid costs -> ignored
            MonthlyCostEntry(nowDec, -1.0),
            MonthlyCostEntry(nowDec, Double.NaN),
            MonthlyCostEntry(nowDec, Double.POSITIVE_INFINITY)
        )

        val decTotal = computeLocalCalendarMonthCostUsd(entries, nowMillis = nowDec, timeZone = tz)
        assertEquals(1.10, decTotal, 1e-9)

        // Roll over to Jan 2027 -> previous Dec entries excluded, only null pending entry if present
        val nowJan = millisOf(2027, Calendar.JANUARY, 1, 0, 1, tz = tz)
        val timestampedOnly = entries.filter { it.timestampMillis != null }
        val janTotal = computeLocalCalendarMonthCostUsd(timestampedOnly, nowMillis = nowJan, timeZone = tz)
        assertEquals(0.0, janTotal, 1e-9)
    }

    @Test
    fun `computeLocalCalendarMonthCostUsd respects local timezone at month boundary`() {
        val shanghai = TimeZone.getTimeZone("Asia/Shanghai")
        val utc = TimeZone.getTimeZone("UTC")
        // 2026-12-01 00:30 Asia/Shanghai == 2026-11-30 16:30 UTC
        val boundaryMillis = millisOf(2026, Calendar.DECEMBER, 1, 0, 30, tz = shanghai)
        val nowShanghaiDec = millisOf(2026, Calendar.DECEMBER, 2, 10, 0, tz = shanghai)
        val entries = listOf(MonthlyCostEntry(boundaryMillis, 1.25))

        assertEquals(1.25, computeLocalCalendarMonthCostUsd(entries, nowShanghaiDec, shanghai), 1e-9)
        assertEquals(0.0, computeLocalCalendarMonthCostUsd(entries, nowShanghaiDec, utc), 1e-9)
    }

    @Test
    fun `evaluateMonthlyCostCap allows strictly below cap and blocks at or above cap`() {
        val allowed = evaluateMonthlyCostCap(monthSpentUsd = 5.999, capUsd = 6.0)
        assertTrue(allowed is MonthlyCostCapCheckResult.Allowed)

        val exactHit = evaluateMonthlyCostCap(monthSpentUsd = 6.0, capUsd = 6.0)
        assertTrue(exactHit is MonthlyCostCapCheckResult.Blocked)
        val exactMsg = (exactHit as MonthlyCostCapCheckResult.Blocked).violation.message
        assertTrue(exactMsg.contains("$6.00"))
        assertTrue(exactMsg.contains("$6"))
        assertTrue(exactMsg.contains("AI 生成已暂停"))

        val exceeded = evaluateMonthlyCostCap(monthSpentUsd = 0.015, capUsd = 0.01)
        assertTrue(exceeded is MonthlyCostCapCheckResult.Blocked)
        val exceededMsg = (exceeded as MonthlyCostCapCheckResult.Blocked).violation.message
        assertTrue(exceededMsg.contains("$0.015"))
        assertTrue(exceededMsg.contains("$0.01"))
    }

    @Test
    fun `MonthlyCostCapGuard blocks immediately on pending usage, deduplicates on sync, and resumes when cap raised`() {
        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        val now = millisOf(2026, Calendar.DECEMBER, 8, 13, 0, tz = tz)
        var cap = 0.01
        val guard = MonthlyCostCapGuard(
            capProvider = { cap },
            nowMillisProvider = { now },
            timeZoneProvider = { tz }
        )

        // Initially allowed
        guard.requireWithinCap()
        assertNull(guard.activeViolation.value)

        // Record pending usage that reaches cap
        guard.recordPendingUsage(id = "log-1", costUsd = 0.012, timestampMillis = now)
        assertEquals(0.012, guard.currentMonthSpentUsd(), 1e-9)

        try {
            guard.requireWithinCap()
            fail("Expected MonthlyCostCapExceededException")
        } catch (e: MonthlyCostCapExceededException) {
            assertEquals(0.012, e.monthSpentUsd, 1e-9)
            assertEquals(0.01, e.capUsd, 1e-9)
            assertTrue(e.message!!.contains("$0.012"))
            assertTrue(e.message!!.contains("$0.01"))
        }
        assertNotNull(guard.activeViolation.value)

        // Sync same log-1 from Firestore -> must NOT double-count
        guard.syncUsageLogs(listOf("log-1" to MonthlyCostEntry(now, 0.012)))
        assertEquals(0.012, guard.currentMonthSpentUsd(), 1e-9)

        // Raise cap back to default $6 -> allowed again
        cap = DEFAULT_MONTHLY_COST_CAP_USD
        guard.dismissViolation()
        guard.requireWithinCap()
        assertNull(guard.activeViolation.value)
    }

    @Test
    fun `input parsing and account hard cap warning threshold behave as specified`() {
        assertNull(parseMonthlyCostCapInput(""))
        assertNull(parseMonthlyCostCapInput("0"))
        assertNull(parseMonthlyCostCapInput("-5"))
        assertNull(parseMonthlyCostCapInput("abc"))
        assertEquals(0.01, parseMonthlyCostCapInput("0.01")!!, 1e-9)
        assertEquals(6.0, parseMonthlyCostCapInput("6")!!, 1e-9)
        assertEquals(12.5, parseMonthlyCostCapInput("12.5")!!, 1e-9)

        assertFalse(exceedsAccountHardCapHint(6.0))
        assertFalse(exceedsAccountHardCapHint(10.0))
        assertTrue(exceedsAccountHardCapHint(10.01))
        assertTrue(exceedsAccountHardCapHint(15.0))
    }

    @Test
    fun `localCalendarMonthStartMillis returns local midnight of the first day`() {
        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        val now = millisOf(2026, Calendar.DECEMBER, 9, 15, 30, 10, tz = tz)
        val expected = millisOf(2026, Calendar.DECEMBER, 1, 0, 0, 0, tz = tz)
        assertEquals(expected, localCalendarMonthStartMillis(now, tz))
        assertEquals(
            millisOf(2027, Calendar.JANUARY, 1, 0, 0, 0, tz = tz),
            localCalendarMonthStartMillis(millisOf(2027, Calendar.JANUARY, 1, 0, 0, 1, tz = tz), tz)
        )
    }

    @Test
    fun `mergeCostEntriesById counts overlapping logs once and keeps blank ids`() {
        val month = listOf(
            "a" to MonthlyCostEntry(1L, 0.1),
            "b" to MonthlyCostEntry(2L, 0.2)
        )
        val recent = listOf(
            "b" to MonthlyCostEntry(2L, 0.2),
            "c" to MonthlyCostEntry(3L, 0.3),
            "" to MonthlyCostEntry(4L, 0.4),
            "" to MonthlyCostEntry(5L, 0.5)
        )
        val merged = mergeCostEntriesById(month, recent)
        assertEquals(listOf("a", "b", "c", "", ""), merged.map { it.first })
        assertEquals(1.5, merged.sumOf { it.second.costUsd }, 1e-9)
    }

    @Test
    fun `month range ledger beyond the recent limit is fully counted`() {
        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        val now = millisOf(2026, Calendar.DECEMBER, 20, 12, 0, tz = tz)
        val monthLogs = (0 until 250).map { i ->
            "log-$i" to MonthlyCostEntry(millisOf(2026, Calendar.DECEMBER, 1 + i % 19, 8, 0, tz = tz), 0.01)
        }
        val recent = monthLogs.take(100)
        val merged = mergeCostEntriesById(monthLogs, recent)
        assertEquals(
            2.5,
            computeLocalCalendarMonthCostUsd(merged.map { it.second }, nowMillis = now, timeZone = tz),
            1e-9
        )
    }
}
