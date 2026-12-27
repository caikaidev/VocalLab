package im.kaiye.vocalab.data.audio

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpeechSpeedTest {
    @Test
    fun onlyTwoSpeedsAndOldRecordsStillLoad() {
        assertEquals(listOf("正常速", "慢速"), SpeechSpeed.entries.map { it.label })
        assertEquals(listOf(1f, 0.9f), SpeechSpeed.entries.map { it.rate })
        assertEquals(SpeechSpeed.SLOW, SpeechSpeed.fromStored("SPEED_0_6"))
        assertEquals(SpeechSpeed.SLOW, SpeechSpeed.fromStored("0.8x"))
        assertEquals(SpeechSpeed.NORMAL, SpeechSpeed.fromStored("SPEED_1_2"))
        assertEquals(SpeechSpeed.NORMAL, SpeechSpeed.fromStored("1.2x"))
    }

    @Test
    fun usesMatchingChunksOrFallsBackToPunctuationAndClauses() {
        val tokens = tokenizeSentenceWords("Dr. Li called me after lunch.")
        assertEquals(listOf(0..3, 4..5), speechGroups(tokens, listOf("Dr. Li called me", "after lunch")))
        assertEquals(listOf(0..5), speechGroups(tokens, listOf("wrong", "sentence")))
        val long = tokenizeSentenceWords("We ran home because it started to rain again. Are you OK?")
        assertEquals(listOf(0..2, 3..8, 9..11), speechGroups(long))
        assertTrue(speechGroups(emptyList()).isEmpty())
    }

    @Test
    fun localOffsetsMapToOriginalWordsAndHoldDuringGap() = runTest {
        val calls = mutableListOf<Pair<String, Long>>()
        val words = mutableListOf<Pair<Int, Float>>()
        playSpeechGroups("Hi there,   good morning!", SpeechSpeed.SLOW,
            onProgress = { word, progress -> words.add(word to progress) }
        ) { text, tokens, report ->
            calls.add(text to currentTime)
            report(resolveWordIndexForCharRange(tokens, 0, 2)!!, 0f)
        }
        assertEquals(listOf("Hi there," to 0L, "good morning!" to 500L), calls)
        assertEquals(listOf(0 to 0f, 1 to 0.5f, 2 to 0.5f, 3 to 1f), words)
        assertEquals(500L, currentTime)
        playSpeechGroups("Hi there, good morning!", SpeechSpeed.NORMAL) { text, _, _ ->
            assertEquals("Hi there, good morning!", text)
        }
        assertEquals(500L, currentTime)
    }

    @Test
    fun cancellingDuringPauseNeverSpeaksNextGroup() = runTest {
        val parts = mutableListOf<String>()
        val job = launch {
            playSpeechGroups("Wait, stop.", SpeechSpeed.SLOW) { part, _, _ -> parts.add(part) }
        }
        advanceTimeBy(250)
        job.cancel()
        assertEquals(listOf("Wait,"), parts)
    }

    @Test
    fun stereoGapAndKaraokeShareFrameBoundariesWithoutMutatingCache() {
        val tokens = tokenizeSentenceWords("Wait now, wait now, wait now,")
        val source = ParsedPcm(ByteArray(3 * 8000 * 4), 8000, 2)
        assertSame(source, source.pace(tokens, emptyList(), SpeechSpeed.NORMAL).pcm)
        val (pcm, times) = source.pace(tokens, emptyList(), SpeechSpeed.SLOW)
        assertEquals(24000, source.frames)
        assertEquals(31200, pcm.frames)
        assertEquals(3900L, times.last().endMs)
        for ((i, end) in listOf(1450L, 2900L).withIndex()) {
            assertEquals(i * 2 + 1, resolveActiveWordIndex(times, end - 449))
            assertEquals(i * 2 + 1, resolveActiveWordIndex(times, end - 1))
            assertEquals(i * 2 + 2, resolveActiveWordIndex(times, end))
        }
    }

    @Test
    fun skipsVoicedCutAndSnapsToNearbySilence() {
        val tokens = tokenizeSentenceWords("Yes, yes,")
        val bytes = ByteArray(32000) { 32 }
        val source = ParsedPcm(bytes, 8000, 1)
        assertSame(source, source.pace(tokens, emptyList(), SpeechSpeed.SLOW).pcm)
        bytes.fill(0, 17600, 18240)
        val (pcm, times) = source.pace(tokens, emptyList(), SpeechSpeed.SLOW)
        assertEquals(19600, pcm.frames)
        assertTrue(times[1].startMs in 1560..1580)
        assertTrue(pcm.pcmBytes.sliceArray(17600 until 25440).all { it == 0.toByte() })
    }
}
