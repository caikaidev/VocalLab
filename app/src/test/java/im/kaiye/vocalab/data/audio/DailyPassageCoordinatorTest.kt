package im.kaiye.vocalab.data.audio

import im.kaiye.vocalab.data.model.DailyPassage
import im.kaiye.vocalab.data.model.DailyPassageCategory
import im.kaiye.vocalab.data.model.PassageKeyPhrase
import im.kaiye.vocalab.data.model.PassageSentence
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DailyPassageCoordinatorTest {

    private val samplePassage = DailyPassage(
        id = "test_passage",
        category = DailyPassageCategory.WORK,
        level = "A2-B1",
        titleZh = "测试精听段落",
        titleEn = "Test Passage",
        summaryZh = "用于验证播放、语速与循环状态机。",
        retellPromptZh = "复述一下这两句话。",
        keyPhrases = listOf(PassageKeyPhrase("stay on track", "保持进度正常")),
        sentences = listOf(
            PassageSentence(0, "Every morning we meet briefly.", "每天早上我们简短碰头。"),
            PassageSentence(1, "This helps the whole sprint stay on track.", "这让整个迭代保持进度正常。")
        )
    )

    private class FakeDailyBackend(
        private val gatePerPlay: Boolean = false
    ) : DailyPassageSpeechBackend {
        val playedSentenceIndices = mutableListOf<Int>()
        val liveSpeedUpdates = mutableListOf<Float>()
        var nextGate: CompletableDeferred<Unit>? = null

        override suspend fun resolveSentenceAudio(
            passageId: String,
            sentence: PassageSentence
        ): ResolvedSentenceAudio {
            return ResolvedSentenceAudio.TimedVisual(sentence.english, "test")
        }

        override suspend fun playSentenceAudio(
            audio: ResolvedSentenceAudio,
            tokens: List<KaraokeWordToken>,
            speedProvider: () -> Float,
            onWordProgress: (wordIndex: Int, sentenceProgress: Float) -> Unit
        ) {
            val idx = if (audio is ResolvedSentenceAudio.TimedVisual && audio.text.startsWith("Every")) 0 else 1
            playedSentenceIndices.add(idx)
            onWordProgress(0, 0.25f)
            if (gatePerPlay) {
                val gate = CompletableDeferred<Unit>()
                nextGate = gate
                gate.await()
            }
            onWordProgress(tokens.lastIndex, 1.0f)
        }

        override fun updateLiveSpeed(speed: Float) {
            liveSpeedUpdates.add(speed)
        }

        override fun stopActiveAudio() {
            nextGate?.cancel()
            nextGate = null
        }
    }

    @Test
    fun `passage once mode completes all sentences increments pass count and records listening time`() =
        runTest(StandardTestDispatcher()) {
            val backend = FakeDailyBackend()
            var nowMs = 10_000L
            var elapsedSeconds = 0L
            val completedPasses = mutableListOf<Pair<String, DailyPassageSpeed>>()

            val coordinator = DailyPassagePlaybackCoordinator(
                scope = this,
                backend = backend,
                onListeningSecondsElapsed = { elapsedSeconds += it },
                onPassagePassCompleted = { id, spd -> completedPasses.add(id to spd) },
                sentenceGapMs = 0L,
                loopGapMs = 0L,
                delayFn = { nowMs += 1_000L },
                elapsedRealtimeMs = { nowMs }
            )

            coordinator.selectPassage(samplePassage)
            coordinator.setLoopMode(DailyPassageLoopMode.PASSAGE_ONCE)
            coordinator.setSpeed(DailyPassageSpeed.SPEED_0_8)
            coordinator.play()
            nowMs += 4_000L
            advanceUntilIdle()

            assertEquals(listOf(0, 1), backend.playedSentenceIndices)
            assertEquals(DailyPassagePlaybackStatus.COMPLETED, coordinator.state.value.status)
            assertEquals(1, coordinator.state.value.completedPasses)
            assertEquals(1, completedPasses.size)
            assertEquals(DailyPassageSpeed.SPEED_0_8, completedPasses.first().second)
            assertTrue(elapsedSeconds >= 4L)
        }

    @Test
    fun `sentence loop mode repeats current sentence and live speed switch notifies backend`() =
        runTest(StandardTestDispatcher()) {
            val backend = FakeDailyBackend(gatePerPlay = true)
            val coordinator = DailyPassagePlaybackCoordinator(
                scope = this,
                backend = backend,
                sentenceGapMs = 0L,
                loopGapMs = 0L,
                delayFn = {},
                elapsedRealtimeMs = { 0L }
            )

            coordinator.selectPassage(samplePassage)
            coordinator.setLoopMode(DailyPassageLoopMode.SENTENCE_LOOP)
            coordinator.play()
            advanceUntilIdle()

            assertEquals(listOf(0), backend.playedSentenceIndices)
            assertTrue(coordinator.state.value.isPlaying)

            coordinator.setSpeed(DailyPassageSpeed.SPEED_1_2)
            assertEquals(DailyPassageSpeed.SPEED_1_2, coordinator.state.value.speed)
            assertEquals(listOf(1.2f), backend.liveSpeedUpdates)

            // Finish first loop iteration -> stays on sentence 0
            backend.nextGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf(0, 0), backend.playedSentenceIndices)
            assertEquals(0, coordinator.state.value.currentSentenceIndex)

            coordinator.pause()
            advanceUntilIdle()
            assertEquals(DailyPassagePlaybackStatus.PAUSED, coordinator.state.value.status)
        }

    @Test
    fun `passage loop mode wraps to sentence 0 and increments pass counter`() =
        runTest(StandardTestDispatcher()) {
            val backend = FakeDailyBackend(gatePerPlay = true)
            val coordinator = DailyPassagePlaybackCoordinator(
                scope = this,
                backend = backend,
                sentenceGapMs = 0L,
                loopGapMs = 0L,
                delayFn = {},
                elapsedRealtimeMs = { 0L }
            )

            coordinator.selectPassage(samplePassage)
            coordinator.setLoopMode(DailyPassageLoopMode.PASSAGE_LOOP)
            coordinator.play()
            advanceUntilIdle()

            // Complete sentence 0
            backend.nextGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, coordinator.state.value.currentSentenceIndex)

            // Complete sentence 1 -> wraps to sentence 0 with pass count = 1
            backend.nextGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(0, coordinator.state.value.currentSentenceIndex)
            assertEquals(1, coordinator.state.value.completedPasses)
            assertEquals(listOf(0, 1, 0), backend.playedSentenceIndices)

            coordinator.stop()
            advanceUntilIdle()
        }

    @Test
    fun `isCompressedAudio never misclassifies raw PCM starting with 0xFF 0xFF as MP3`() {
        val rawNegativePcm = byteArrayOf(
            0xFF.toByte(), 0xFF.toByte(),
            0xFE.toByte(), 0xFF.toByte(),
            0x01, 0x00, 0x02, 0x00
        )
        assertFalse(isCompressedAudio(rawNegativePcm, "audio/L16;codec=pcm;rate=24000"))
        assertFalse(isCompressedAudio(rawNegativePcm, "audio/wav"))

        val mp3WithId3 = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 0x03)
        assertTrue(isCompressedAudio(mp3WithId3, "audio/mpeg"))

        val oggHeader = byteArrayOf('O'.code.toByte(), 'g'.code.toByte(), 'g'.code.toByte(), 'S'.code.toByte())
        assertTrue(isCompressedAudio(oggHeader, "application/octet-stream"))
    }
}
