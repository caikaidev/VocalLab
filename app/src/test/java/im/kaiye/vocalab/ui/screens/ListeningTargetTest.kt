package im.kaiye.vocalab.ui.screens

import org.junit.Assert.*
import org.junit.Test

class ListeningTargetTest {
    private val daily = ListeningSource.DAILY
    private val phrases = ListeningSource.PHRASES

    @Test fun activeSourceWinsAndAmbiguousOrRecordingIsHidden() {
        assertEquals(phrases, listeningTarget(daily, null, true, false, false, true, true, false)?.source)
        assertEquals(daily, listeningTarget(phrases, null, false, true, true, false, true, false)?.source)
        assertNull(listeningTarget(daily, null, true, false, true, false, true, false))
        assertNull(listeningTarget(daily, null, false, false, true, false, true, true))
    }

    @Test fun pauseAndCompletionNeverExpand() {
        val paused = listeningTarget(null, daily, false, true, false, true, true, false)
        assertEquals(ListeningTarget(daily, false), paused)
        assertFalse(paused!!.expanded(null))
        assertNull(listeningTarget(null, daily, false, true, false, false, true, false))
        assertNull(listeningTarget(daily, null, false, false, false, false, false, false))
        assertNull(listeningTarget(phrases, null, false, false, false, false, true, false))
    }

    @Test fun foldingIsSourceSpecific() {
        assertFalse(ListeningTarget(daily, true).expanded(daily))
        assertTrue(ListeningTarget(phrases, true).expanded(daily))
    }
}
