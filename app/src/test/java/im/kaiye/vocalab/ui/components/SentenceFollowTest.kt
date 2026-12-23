package im.kaiye.vocalab.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceFollowTest {
    private fun delta(top: Int, height: Int = 120, busy: Boolean = false) =
        sentenceScrollDelta(top, height, viewport = 640, bottomInset = 100, margin = 20, scrolling = busy)

    @Test fun visibleSentenceDoesNotMove() {
        assertEquals(0, delta(20))
        assertEquals(0, delta(400))
    }

    @Test fun lastSentenceClearsGlassAndPreviousSentenceClearsTop() {
        assertEquals(110, delta(510))
        assertEquals(-80, delta(-60))
    }

    @Test fun longSentenceShowsStartAndDoesNotDrift() {
        assertEquals(380, delta(400, 900))
        assertEquals(0, delta(20, 900))
    }

    @Test fun leavesDragAndUnmeasuredViewAlone() {
        assertEquals(0, delta(720, busy = true))
        assertEquals(0, delta(720, 0))
        assertEquals(0, sentenceScrollDelta(500, 40, 0, 0, 20, false))
    }
}
