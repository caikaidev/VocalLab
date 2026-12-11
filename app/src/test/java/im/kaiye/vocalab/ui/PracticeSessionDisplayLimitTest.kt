package im.kaiye.vocalab.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PracticeSessionDisplayLimitTest {

    @Test
    fun `display list is trimmed while the full history stays available`() {
        val full = SyncState.Ready((1..120).toList())
        val display = limitPracticeSessionsForDisplay(full)
        assertEquals(PRACTICE_SESSION_DISPLAY_LIMIT, (display as SyncState.Ready).data.size)
        assertEquals((1..50).toList(), display.data)
        assertEquals(120, full.data.size)
    }

    @Test
    fun `short lists and non ready states pass through unchanged`() {
        val short = SyncState.Ready(listOf(1, 2, 3))
        assertSame(short, limitPracticeSessionsForDisplay(short))
        assertSame(SyncState.Loading, limitPracticeSessionsForDisplay<Int>(SyncState.Loading))
        val error = SyncState.Error("x")
        assertSame(error, limitPracticeSessionsForDisplay<Int>(error))
    }
}
