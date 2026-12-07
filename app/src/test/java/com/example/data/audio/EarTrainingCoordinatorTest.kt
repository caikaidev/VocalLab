package com.example.data.audio

import com.example.data.model.PhraseLevel
import com.example.data.model.PracticePhrase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
                mimeType = "audio/L16;codec=pcm;rate=24000"
            )
        }

        override suspend fun playResolvedAudio(audio: ResolvedPhraseAudio, speed: Float) {
            val id = String((audio as ResolvedPhraseAudio.Pcm).bytes)
            playEvents.add(id to speed)
        }

        override fun stopActiveAudio() {}

        override fun clearSessionCache() {
            cacheClearedCount += 1
        }
    }

    @Test
    fun `plays each phrase with 0_8x once, pause, 1_0x twice and resolves TTS once per phrase`() = runTest {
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
                slowSpeed = 0.8f,
                normalSpeed = 1.0f,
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
                "p1" to 0.8f,
                "p1" to 1.0f,
                "p1" to 1.0f,
                "p2" to 0.8f,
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
            listOf("p2" to 0.8f, "p2" to 1.0f, "p2" to 1.0f),
            backend.playEvents
        )
        assertEquals(1, coordinator.state.value.skippedCount)
        assertTrue(coordinator.state.value.lastSkipMessage.orEmpty().contains("1"))
        assertEquals(EarTrainingPlaybackStatus.COMPLETED, coordinator.state.value.status)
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
}
