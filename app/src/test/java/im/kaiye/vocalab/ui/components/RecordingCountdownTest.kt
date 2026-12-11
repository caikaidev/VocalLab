package im.kaiye.vocalab.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordingCountdownTest {

    @Test
    fun `no countdown outside the final ten seconds`() {
        assertNull(recordingCountdownSecondsRemaining(elapsedSec = 0f, maxSec = 30f))
        assertNull(recordingCountdownSecondsRemaining(elapsedSec = 19.9f, maxSec = 30f))
        assertNull(recordingCountdownSecondsRemaining(elapsedSec = 100f, maxSec = 120f))
    }

    @Test
    fun `counts down whole seconds inside the warning window`() {
        assertEquals(10, recordingCountdownSecondsRemaining(elapsedSec = 20f, maxSec = 30f))
        assertEquals(10, recordingCountdownSecondsRemaining(elapsedSec = 110f, maxSec = 120f))
        assertEquals(5, recordingCountdownSecondsRemaining(elapsedSec = 25.2f, maxSec = 30f))
        assertEquals(1, recordingCountdownSecondsRemaining(elapsedSec = 29.5f, maxSec = 30f))
        assertEquals(0, recordingCountdownSecondsRemaining(elapsedSec = 31f, maxSec = 30f))
    }

    @Test
    fun `invalid inputs give no countdown`() {
        assertNull(recordingCountdownSecondsRemaining(elapsedSec = 5f, maxSec = 0f))
        assertNull(recordingCountdownSecondsRemaining(elapsedSec = Float.NaN, maxSec = 30f))
        assertNull(recordingCountdownSecondsRemaining(elapsedSec = 5f, maxSec = Float.POSITIVE_INFINITY))
    }

    @Test
    fun `label names the remaining seconds and the action`() {
        assertEquals("还剩 3 秒自动发送", recordingCountdownLabel(117f, 120f, "自动发送"))
        assertNull(recordingCountdownLabel(10f, 120f, "自动发送"))
    }
}
