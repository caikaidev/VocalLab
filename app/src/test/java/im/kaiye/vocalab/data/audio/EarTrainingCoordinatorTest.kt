package im.kaiye.vocalab.data.audio

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The coordinator logs skipped phrases via android.util.Log, which plain JVM tests do not provide.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@OptIn(ExperimentalCoroutinesApi::class)
class EarTrainingCoordinatorTest {

    private fun testPhrase(id: String, en: String) = PracticePhrase(
        id = id,
        level = PhraseLevel.DAILY,
        titleZh = id,
        englishText = en,
        chineseMeaning = "中文 $id",
        ipaUs = "",
        ipaUk = "",
        focusHintZh = ""
    )

    private class FakeBackend(
        private val failingIds: Set<String> = emptySet()
    ) : EarTrainingSpeechBackend {
        val resolveCalls = mutableListOf<String>()
        val playEvents = mutableListOf<Pair<String, Float>>()
        var cacheClearedCount = 0

        override suspend fun resolvePhraseAudio(phrase: PracticePhrase): ResolvedPhraseAudio {
            resolveCalls.add(phrase.id)
            if (phrase.id in failingIds) {
                throw IllegalStateException("Simulated TTS failure for ${phrase.id}")
            }
            return ResolvedPhraseAudio.Pcm(
                bytes = phrase.id.toByteArray(),
                text = phrase.englishText, chunks = phrase.effectiveChunks,
                mimeType = "audio/L16;codec=pcm;rate=24000"
            )
        }

        override suspend fun playResolvedAudio(audio: ResolvedPhraseAudio, speed: SpeechSpeed) {
            val id = String((audio as ResolvedPhraseAudio.Pcm).bytes)
            playEvents.add(id to speed.rate)
        }

        override fun stopActiveAudio() {}

        override fun clearSessionCache() {
            cacheClearedCount += 1
        }
    }

    @Test
    fun `plays each phrase with slow once, pause, normal twice and resolves TTS once per phrase`() = runTest {
        val phrases = listOf(
            testPhrase("p1", "First sentence."),
            testPhrase("p2", "Second sentence.")
        )
        val backend = FakeBackend()
        val delays = mutableListOf<Long>()
        var elapsedMs = 10_000L
        var recordedSeconds = 0L
        var endedCalls = 0

        val coordinator = EarTrainingPlaybackCoordinator(
            scope = this,
            backend = backend,
            phraseProvider = { phrases },
            onListeningSecondsElapsed = { recordedSeconds += it },
            rhythm = EarTrainingRhythmConfig(
                followAlongPauseMs = 3_000L,
                repeatGapMs = 600L,
                nextPhraseGapMs = 800L
            ),
            delayFn = { ms ->
                delays.add(ms)
                elapsedMs += ms
            },
            elapsedRealtimeMs = { elapsedMs }
        )
        coordinator.onSessionEnded = { endedCalls += 1 }

        coordinator.play()
        advanceUntilIdle()

        // Each phrase synthesized/resolved exactly once despite 3 playback passes
        assertEquals(listOf("p1", "p2"), backend.resolveCalls)
        assertEquals(
            listOf(
                "p1" to 0.9f,
                "p1" to 1.0f,
                "p1" to 1.0f,
                "p2" to 0.9f,
                "p2" to 1.0f,
                "p2" to 1.0f
            ),
            backend.playEvents
        )
        assertEquals(listOf(3_000L, 600L, 800L, 3_000L, 600L), delays)
        assertEquals(EarTrainingPlaybackStatus.COMPLETED, coordinator.state.value.status)
        assertEquals(1, endedCalls)
        assertEquals(1, backend.cacheClearedCount)
        assertEquals(8L, recordedSeconds)
    }

    @Test
    fun `tts failure skips failed phrase and continues remaining playlist`() = runTest {
        val phrases = listOf(
            testPhrase("p1", "Broken sentence."),
            testPhrase("p2", "Working sentence.")
        )
        val backend = FakeBackend(failingIds = setOf("p1"))
        val coordinator = EarTrainingPlaybackCoordinator(
            scope = this,
            backend = backend,
            phraseProvider = { phrases },
            onListeningSecondsElapsed = {},
            delayFn = {},
            elapsedRealtimeMs = { 0L }
        )

        coordinator.play()
        advanceUntilIdle()

        assertEquals(listOf("p1", "p2"), backend.resolveCalls)
        assertEquals(
            listOf("p2" to 0.9f, "p2" to 1.0f, "p2" to 1.0f),
            backend.playEvents
        )
        assertEquals(1, coordinator.state.value.skippedCount)
        assertTrue(coordinator.state.value.lastSkipMessage.orEmpty().contains("1"))
        assertEquals(EarTrainingPlaybackStatus.COMPLETED, coordinator.state.value.status)
    }

    private class FakeCheckpointStorage(
        initial: EarTrainingCheckpoint? = null
    ) : EarTrainingCheckpointStorage {
        var current: EarTrainingCheckpoint? = initial
        val savedHistory = mutableListOf<EarTrainingCheckpoint>()
        var clearCount = 0

        override fun loadCheckpoint(): EarTrainingCheckpoint? = current

        override fun saveCheckpoint(checkpoint: EarTrainingCheckpoint) {
            current = checkpoint
            savedHistory.add(checkpoint)
        }

        override fun clearCheckpoint() {
            current = null
            clearCount += 1
        }
    }

    @Test
    fun `stop resets state and invokes session end callback`() = runTest {
        val phrases = listOf(testPhrase("p1", "Sentence one."))
        val backend = FakeBackend()
        var endedCalls = 0
        val coordinator = EarTrainingPlaybackCoordinator(
            scope = this,
            backend = backend,
            phraseProvider = { phrases },
            onListeningSecondsElapsed = {},
            delayFn = {},
            elapsedRealtimeMs = { 0L }
        )
        coordinator.onSessionEnded = { endedCalls += 1 }
        coordinator.ensurePlaylistLoaded()
        coordinator.stop()

        assertEquals(EarTrainingPlaybackStatus.IDLE, coordinator.state.value.status)
        assertEquals(0, coordinator.state.value.currentIndex)
        assertEquals(1, endedCalls)
    }

    @Test
    fun `restores valid checkpoint and resumes playback from saved phrase start`() = runTest {
        val phrases = listOf(
            testPhrase("p1", "First."),
            testPhrase("p2", "Second."),
            testPhrase("p3", "Third.")
        )
        val fp = earTrainingPlaylistFingerprint(phrases)
        val storage = FakeCheckpointStorage(
            EarTrainingCheckpoint(
                category = EarTrainingCategory.ALL,
                shuffleEnabled = false,
                currentIndex = 1,
                playlistFingerprint = fp,
                currentPhraseId = "p2"
            )
        )
        val backend = FakeBackend()
        val coordinator = EarTrainingPlaybackCoordinator(
            scope = this,
            backend = backend,
            phraseProvider = { phrases },
            onListeningSecondsElapsed = {},
            delayFn = {},
            elapsedRealtimeMs = { 0L },
            checkpointStorage = storage
        )

        coordinator.ensurePlaylistLoaded()
        assertEquals(1, coordinator.state.value.currentIndex)
        assertTrue(coordinator.state.value.hasResumableCheckpoint)
        assertEquals(EarTrainingPlaybackStatus.IDLE, coordinator.state.value.status)

        // Pressing play resumes from p2 (index 1) from the beginning, skipping p1
        coordinator.play()
        advanceUntilIdle()

        assertEquals(listOf("p2", "p3"), backend.resolveCalls)
        assertEquals(EarTrainingPlaybackStatus.COMPLETED, coordinator.state.value.status)
        assertFalse(coordinator.state.value.hasResumableCheckpoint)
        // Round completion automatically clears checkpoint
        assertNull(storage.current)
        assertTrue(storage.clearCount >= 1)
    }

    @Test
    fun `rapid next skips are throttled and trailing write persists final index`() = runTest {
        val phrases = listOf(
            testPhrase("p1", "One."),
            testPhrase("p2", "Two."),
            testPhrase("p3", "Three."),
            testPhrase("p4", "Four."),
            testPhrase("p5", "Five.")
        )
        val storage = FakeCheckpointStorage()
        var clockMs = 1_000L
        val coordinator = EarTrainingPlaybackCoordinator(
            scope = this,
            backend = FakeBackend(),
            phraseProvider = { phrases },
            onListeningSecondsElapsed = {},
            delayFn = {},
            elapsedRealtimeMs = { clockMs },
            checkpointStorage = storage,
            checkpointThrottleMs = 1_500L
        )

        coordinator.ensurePlaylistLoaded()
        // 4 rapid skips within 300ms (< 1500ms throttle window)
        coordinator.next() // t=1000 -> leading write (index 1)
        clockMs += 100L
        coordinator.next() // t=1100 -> throttled
        clockMs += 100L
        coordinator.next() // t=1200 -> coalesced
        clockMs += 100L
        coordinator.next() // t=1300 -> coalesced

        assertEquals(1, storage.savedHistory.size)
        assertEquals(1, storage.current?.currentIndex)

        // Advance virtual time so trailing flush fires
        clockMs += 1_500L
        advanceUntilIdle()

        assertEquals(2, storage.savedHistory.size)
        assertEquals(4, storage.current?.currentIndex)
        assertEquals("p5", storage.current?.currentPhraseId)
    }

    @Test
    fun `invalid checkpoint on curriculum change falls back to index 0 without crashing`() = runTest {
        val oldPhrases = listOf(
            testPhrase("p1", "One."),
            testPhrase("p2", "Two."),
            testPhrase("p3", "Three.")
        )
        val newPhrases = listOf(
            testPhrase("p1", "One."),
            testPhrase("p4", "Four.")
        )
        val storage = FakeCheckpointStorage(
            EarTrainingCheckpoint(
                category = EarTrainingCategory.ALL,
                shuffleEnabled = false,
                currentIndex = 2,
                playlistFingerprint = earTrainingPlaylistFingerprint(oldPhrases),
                currentPhraseId = "p3"
            )
        )
        val coordinator = EarTrainingPlaybackCoordinator(
            scope = this,
            backend = FakeBackend(),
            phraseProvider = { newPhrases },
            onListeningSecondsElapsed = {},
            delayFn = {},
            elapsedRealtimeMs = { 0L },
            checkpointStorage = storage
        )

        coordinator.ensurePlaylistLoaded()
        assertEquals(0, coordinator.state.value.currentIndex)
        assertEquals("p1", coordinator.state.value.currentPhrase?.id)
        assertFalse(coordinator.state.value.hasResumableCheckpoint)
        assertNull(storage.current)
        assertEquals(1, storage.clearCount)
    }

    @Test
    fun `category switch clears old idle checkpoint and stop preserves checkpoint for tab re-entry`() = runTest {
        val phrases = listOf(
            PracticePhrase("d1", PhraseLevel.DAILY, "d1", "Daily 1", "日常1", "", "", ""),
            PracticePhrase("d2", PhraseLevel.DAILY, "d2", "Daily 2", "日常2", "", "", ""),
            PracticePhrase("w1", PhraseLevel.WORK, "w1", "Work 1", "工作1", "", "", "")
        )
        val storage = FakeCheckpointStorage()
        var clockMs = 1_000L
        val coordinator = EarTrainingPlaybackCoordinator(
            scope = this,
            backend = FakeBackend(),
            phraseProvider = { phrases },
            onListeningSecondsElapsed = {},
            delayFn = {},
            elapsedRealtimeMs = { clockMs },
            checkpointStorage = storage,
            checkpointThrottleMs = 1_500L
        )

        coordinator.ensurePlaylistLoaded()
        coordinator.next() // index 1 ("d2") -> saved
        assertEquals(1, storage.current?.currentIndex)

        // stop() keeps checkpoint persisted; restoreCheckpointIfIdle() brings it back on tab re-entry
        coordinator.stop()
        assertEquals(0, coordinator.state.value.currentIndex)
        assertEquals(1, storage.current?.currentIndex)

        coordinator.restoreCheckpointIfIdle()
        assertEquals(1, coordinator.state.value.currentIndex)
        assertTrue(coordinator.state.value.hasResumableCheckpoint)

        // Switching category while idle treats it as a new playlist and clears old checkpoint
        coordinator.selectCategory(EarTrainingCategory.WORK)
        assertEquals(EarTrainingCategory.WORK, coordinator.state.value.category)
        assertEquals(0, coordinator.state.value.currentIndex)
        assertFalse(coordinator.state.value.hasResumableCheckpoint)
        assertNull(storage.current)
    }
}
