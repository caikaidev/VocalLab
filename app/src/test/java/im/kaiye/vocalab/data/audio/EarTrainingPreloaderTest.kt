package im.kaiye.vocalab.data.audio

import im.kaiye.vocalab.core.MonthlyCostCapGuard
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class EarTrainingPreloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun testPhrase(id: String, en: String) = PracticePhrase(
        id = id,
        level = PhraseLevel.WORK,
        titleZh = id,
        englishText = en,
        chineseMeaning = "中文 $id",
        ipaUs = "",
        ipaUk = "",
        focusHintZh = ""
    )

    @Test
    fun `skips cached phrases and downloads remaining serially without exceeding concurrency 1`() = runTest {
        val cache = TtsAudioCache(
            cacheDir = File(tempFolder.root, "tts_audio_cache"),
            maxBytes = 10L * 1024L * 1024L,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        val phrases = listOf(
            testPhrase("p1", "Already cached."),
            testPhrase("p2", "Needs download one."),
            testPhrase("p3", "Needs download two.")
        )
        // Pre-populate p1 in disk cache
        cache.put(
            earTrainingPhraseCacheKey("p1", AccentType.US.code, "Already cached."),
            byteArrayOf(1, 2, 3, 4),
            "audio/L16;codec=pcm;rate=24000"
        )

        val synthesizedIds = mutableListOf<String>()
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)

        val preloader = EarTrainingPreloader(
            scope = this,
            ttsCache = cache,
            synthesizePhrase = { phrase, _ ->
                val current = inFlight.incrementAndGet()
                maxInFlight.updateAndGet { maxOf(it, current) }
                synthesizedIds.add(phrase.id)
                inFlight.decrementAndGet()
                CachedAudioEntry(
                    bytes = phrase.id.toByteArray(),
                    mimeType = "audio/L16;codec=pcm;rate=24000"
                )
            }
        )

        preloader.startPreload(EarTrainingCategory.WORK, AccentType.US, phrases)
        advanceUntilIdle()

        assertEquals(listOf("p2", "p3"), synthesizedIds)
        assertEquals(1, maxInFlight.get())
        val state = preloader.state.value
        assertEquals(EarTrainingPreloadStatus.COMPLETED, state.status)
        assertEquals(3, state.totalCount)
        assertEquals(3, state.cachedCount)
        assertTrue(state.isAllCached)
        assertTrue(state.failedPhraseIds.isEmpty())
    }

    @Test
    fun `single phrase failure does not abort batch and retryFailed retries only failed phrases`() = runTest {
        val cache = TtsAudioCache(
            cacheDir = File(tempFolder.root, "tts_audio_cache"),
            maxBytes = 10L * 1024L * 1024L,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        val phrases = listOf(
            testPhrase("p1", "Sentence one."),
            testPhrase("p2", "Sentence two."),
            testPhrase("p3", "Sentence three.")
        )

        var failP2 = true
        val calls = mutableListOf<String>()
        val preloader = EarTrainingPreloader(
            scope = this,
            ttsCache = cache,
            synthesizePhrase = { phrase, _ ->
                calls.add(phrase.id)
                if (phrase.id == "p2" && failP2) {
                    throw IllegalStateException("Network timeout")
                }
                CachedAudioEntry(
                    bytes = phrase.id.toByteArray(),
                    mimeType = "audio/L16;codec=pcm;rate=24000"
                )
            }
        )

        preloader.startPreload(EarTrainingCategory.WORK, AccentType.US, phrases)
        advanceUntilIdle()

        assertEquals(listOf("p1", "p2", "p3"), calls)
        val partial = preloader.state.value
        assertEquals(EarTrainingPreloadStatus.PARTIAL_FAILED, partial.status)
        assertEquals(2, partial.cachedCount)
        assertEquals(3, partial.totalCount)
        assertEquals(listOf("p2"), partial.failedPhraseIds)
        assertFalse(partial.isAllCached)
        assertTrue(partial.hasFailures)

        // Now fix p2 and retry failed only
        failP2 = false
        calls.clear()
        preloader.retryFailed(EarTrainingCategory.WORK, AccentType.US, phrases)
        advanceUntilIdle()

        assertEquals(listOf("p2"), calls)
        val done = preloader.state.value
        assertEquals(EarTrainingPreloadStatus.COMPLETED, done.status)
        assertEquals(3, done.cachedCount)
        assertTrue(done.failedPhraseIds.isEmpty())
        assertTrue(done.isAllCached)
    }

    @Test
    fun `cancel stops remaining downloads while preserving already cached phrases`() = runTest {
        val cache = TtsAudioCache(
            cacheDir = File(tempFolder.root, "tts_audio_cache"),
            maxBytes = 10L * 1024L * 1024L,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        val phrases = listOf(
            testPhrase("p1", "First."),
            testPhrase("p2", "Second."),
            testPhrase("p3", "Third.")
        )

        val p2Started = CompletableDeferred<Unit>()
        val p2Gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()

        val preloader = EarTrainingPreloader(
            scope = this,
            ttsCache = cache,
            synthesizePhrase = { phrase, _ ->
                calls.add(phrase.id)
                if (phrase.id == "p2") {
                    p2Started.complete(Unit)
                    p2Gate.await()
                }
                CachedAudioEntry(
                    bytes = phrase.id.toByteArray(),
                    mimeType = "audio/L16;codec=pcm;rate=24000"
                )
            }
        )

        preloader.startPreload(EarTrainingCategory.WORK, AccentType.US, phrases)
        advanceUntilIdle()
        assertTrue(p2Started.isCompleted)

        preloader.cancel()
        advanceUntilIdle()

        assertEquals(listOf("p1", "p2"), calls)
        assertEquals(EarTrainingPreloadStatus.CANCELLED, preloader.state.value.status)
        assertEquals(1, preloader.state.value.cachedCount)
        assertTrue(cache.containsSync(earTrainingPhraseCacheKey("p1", AccentType.US.code, "First.")))
        assertFalse(cache.containsSync(earTrainingPhraseCacheKey("p3", AccentType.US.code, "Third.")))
    }

    @Test
    fun `refreshStatus reflects disk hits and resets after cache clear`() = runTest {
        val cache = TtsAudioCache(
            cacheDir = File(tempFolder.root, "tts_audio_cache"),
            maxBytes = 10L * 1024L * 1024L,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        val phrases = listOf(
            testPhrase("p1", "Alpha."),
            testPhrase("p2", "Beta.")
        )
        val preloader = EarTrainingPreloader(
            scope = this,
            ttsCache = cache,
            synthesizePhrase = { phrase, _ ->
                CachedAudioEntry(phrase.id.toByteArray(), "audio/L16;codec=pcm;rate=24000")
            }
        )

        preloader.refreshStatus(EarTrainingCategory.WORK, AccentType.US, phrases)
        advanceUntilIdle()
        assertEquals(0, preloader.state.value.cachedCount)
        assertFalse(preloader.state.value.isAllCached)

        cache.put(earTrainingPhraseCacheKey("p1", "US", "Alpha."), byteArrayOf(1, 2), "audio/L16;codec=pcm;rate=24000")
        cache.put(earTrainingPhraseCacheKey("p2", "US", "Beta."), byteArrayOf(3, 4), "audio/L16;codec=pcm;rate=24000")
        preloader.refreshStatus(EarTrainingCategory.WORK, AccentType.US, phrases)
        advanceUntilIdle()
        assertEquals(2, preloader.state.value.cachedCount)
        assertTrue(preloader.state.value.isAllCached)
        assertEquals(EarTrainingPreloadStatus.COMPLETED, preloader.state.value.status)

        cache.clear()
        preloader.refreshStatus(EarTrainingCategory.WORK, AccentType.US, phrases)
        advanceUntilIdle()
        assertEquals(0, preloader.state.value.cachedCount)
        assertFalse(preloader.state.value.isAllCached)
        assertEquals(EarTrainingPreloadStatus.IDLE, preloader.state.value.status)
    }

    @Test
    fun `stops at current phrase when monthly cost cap is exceeded, preserves cached audio, and resumes after cap raised`() = runTest {
        val cache = TtsAudioCache(
            cacheDir = File(tempFolder.root, "tts_audio_cache"),
            maxBytes = 10L * 1024L * 1024L,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        val phrases = listOf(
            testPhrase("p1", "Already cached."),
            testPhrase("p2", "Downloads and hits cap."),
            testPhrase("p3", "Blocked by cap."),
            testPhrase("p4", "Never attempted.")
        )
        cache.put(
            earTrainingPhraseCacheKey("p1", AccentType.US.code, "Already cached."),
            byteArrayOf(1, 2, 3),
            "audio/L16;codec=pcm;rate=24000"
        )

        var capUsd = 0.01
        val guard = MonthlyCostCapGuard(capProvider = { capUsd })
        val calls = mutableListOf<String>()

        val preloader = EarTrainingPreloader(
            scope = this,
            ttsCache = cache,
            synthesizePhrase = { phrase, _ ->
                calls.add(phrase.id)
                guard.requireWithinCap()
                // p2 succeeds and incurs $0.015, pushing month spend over $0.01 cap
                guard.recordPendingUsage(id = "usage_${phrase.id}", costUsd = 0.015)
                CachedAudioEntry(
                    bytes = phrase.id.toByteArray(),
                    mimeType = "audio/L16;codec=pcm;rate=24000"
                )
            }
        )

        preloader.startPreload(EarTrainingCategory.WORK, AccentType.US, phrases)
        advanceUntilIdle()

        // p1 was cached (skipped), p2 downloaded and pushed over cap, p3 triggered guard and stopped loop; p4 never called
        assertEquals(listOf("p2", "p3"), calls)
        val paused = preloader.state.value
        assertEquals(EarTrainingPreloadStatus.PAUSED_BY_COST_CAP, paused.status)
        assertTrue(paused.isPausedByCostCap)
        assertEquals(4, paused.totalCount)
        assertEquals(2, paused.cachedCount)
        assertTrue(paused.failedPhraseIds.isEmpty())
        assertTrue(paused.lastErrorMessage.orEmpty().contains("$0.015"))
        assertTrue(paused.lastErrorMessage.orEmpty().contains("$0.01"))
        // Already cached phrases remain on disk
        assertTrue(cache.containsSync(earTrainingPhraseCacheKey("p1", AccentType.US.code, "Already cached.")))
        assertTrue(cache.containsSync(earTrainingPhraseCacheKey("p2", AccentType.US.code, "Downloads and hits cap.")))
        assertFalse(cache.containsSync(earTrainingPhraseCacheKey("p3", AccentType.US.code, "Blocked by cap.")))
        assertFalse(cache.containsSync(earTrainingPhraseCacheKey("p4", AccentType.US.code, "Never attempted.")))

        // Raise cap and resume -> only p3 and p4 are downloaded
        capUsd = 6.0
        preloader.clearCostCapPause()
        assertEquals(EarTrainingPreloadStatus.IDLE, preloader.state.value.status)

        calls.clear()
        preloader.startPreload(EarTrainingCategory.WORK, AccentType.US, phrases)
        advanceUntilIdle()

        assertEquals(listOf("p3", "p4"), calls)
        val completed = preloader.state.value
        assertEquals(EarTrainingPreloadStatus.COMPLETED, completed.status)
        assertEquals(4, completed.cachedCount)
        assertTrue(completed.isAllCached)
    }
}
