package im.kaiye.vocalab.data.audio

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.TtsEngineMode
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TtsAudioCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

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

    @Test
    fun `earTrainingPhraseCacheKey encodes engine phraseId accent and text hash and invalidates on text edit`() {
        val k1 = earTrainingPhraseCacheKey("p1", "US", "Hello world.")
        val k2 = earTrainingPhraseCacheKey(" p1 ", "us", "  Hello world.  ")
        assertEquals(k1, k2)
        assertTrue(k1.startsWith("engine:GEMINI_TTS|phrase:p1|US|"))
        assertNotEquals("engine:GEMINI_TTS|phrase:p1|US|aa3ec16e6acc809d", k1)

        // Different engine -> different key (Gemini vs CF Relay isolated)
        val cfKey = earTrainingPhraseCacheKey("p1", "US", "Hello world.", TtsEngineMode.CF_RELAY)
        assertEquals("engine:CF_RELAY|phrase:p1|US|aa3ec16e6acc809d", cfKey)
        assertNotEquals(k1, cfKey)

        // Different accent -> different key
        assertNotEquals(k1, earTrainingPhraseCacheKey("p1", "UK", "Hello world."))

        // Different phraseId -> different key
        assertNotEquals(k1, earTrainingPhraseCacheKey("p2", "US", "Hello world."))

        // Content edit -> invalidated (different key)
        assertNotEquals(k1, earTrainingPhraseCacheKey("p1", "US", "Hello brave new world."))
    }

    @Test
    fun `ttsSpeechCacheKey and disk cache isolate GEMINI_TTS and CF_RELAY entries`() = runTest {
        val geminiKey = ttsSpeechCacheKey(TtsEngineMode.GEMINI_TTS, "US", "Hello world.")
        val cfKey = ttsSpeechCacheKey(TtsEngineMode.CF_RELAY, "US", "Hello world.")
        assertEquals("engine:GEMINI_TTS|US|Hello world.", geminiKey)
        assertEquals("engine:CF_RELAY|US|Hello world.", cfKey)
        assertNotEquals(geminiKey, cfKey)

        val dir = File(tempFolder.root, TTS_AUDIO_CACHE_DIR_NAME)
        val cache = TtsAudioCache(
            cacheDir = dir,
            maxBytes = 1024L * 1024L,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        val geminiBytes = byteArrayOf(1, 2, 3, 4)
        val cfBytes = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 9, 9)

        cache.put(geminiKey, geminiBytes, "audio/L16;codec=pcm;rate=24000")
        assertTrue(cache.contains(geminiKey))
        assertFalse(cache.contains(cfKey))
        assertNull(cache.get(cfKey))

        cache.put(cfKey, cfBytes, "audio/mpeg")
        val geminiHit = cache.get(geminiKey)
        val cfHit = cache.get(cfKey)
        assertNotNull(geminiHit)
        assertNotNull(cfHit)
        assertArrayEquals(geminiBytes, geminiHit!!.bytes)
        assertEquals("audio/L16;codec=pcm;rate=24000", geminiHit.mimeType)
        assertArrayEquals(cfBytes, cfHit!!.bytes)
        assertEquals("audio/mpeg", cfHit.mimeType)
    }

    @Test
    fun `isCompressedAudio distinguishes mp3 from wav and raw pcm`() {
        val id3Mp3 = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 0x03)
        val syncMp3 = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00)
        val riffWav = byteArrayOf('R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(), 0, 0)
        val rawPcm = byteArrayOf(0x10, 0x20, 0x30, 0x40)

        assertTrue(isCompressedAudio(id3Mp3, "audio/mpeg"))
        assertTrue(isCompressedAudio(syncMp3, "application/octet-stream"))
        assertTrue(isCompressedAudio(rawPcm, "audio/mp3"))
        assertFalse(isCompressedAudio(riffWav, "audio/wav"))
        assertFalse(isCompressedAudio(rawPcm, "audio/L16;codec=pcm;rate=24000"))
    }

    @Test
    fun `planLruEvictions evicts oldest entries first until within budget`() {
        val entries = listOf(
            DiskCacheEntryMeta(id = "c", sizeBytes = 40L, lastAccessMs = 300L),
            DiskCacheEntryMeta(id = "a", sizeBytes = 40L, lastAccessMs = 100L),
            DiskCacheEntryMeta(id = "b", sizeBytes = 40L, lastAccessMs = 200L)
        )

        // Under or equal budget -> no evictions
        assertEquals(emptyList<String>(), planLruEvictions(entries, maxBytes = 120L))
        assertEquals(emptyList<String>(), planLruEvictions(entries, maxBytes = 200L))

        // Over budget by 40 -> evicts oldest ("a")
        assertEquals(listOf("a"), planLruEvictions(entries, maxBytes = 80L))

        // Over budget by 60 -> evicts "a" and "b", keeps "c" (40 <= 60)
        assertEquals(listOf("a", "b"), planLruEvictions(entries, maxBytes = 60L))

        // Non-positive budget -> evicts all in oldest-first order
        assertEquals(listOf("a", "b", "c"), planLruEvictions(entries, maxBytes = 0L))
    }

    @Test
    fun `planLruEvictions tie-breaks equal timestamps deterministically by id`() {
        val entries = listOf(
            DiskCacheEntryMeta(id = "entry_b", sizeBytes = 50L, lastAccessMs = 1_000L),
            DiskCacheEntryMeta(id = "entry_a", sizeBytes = 50L, lastAccessMs = 1_000L)
        )
        assertEquals(listOf("entry_a"), planLruEvictions(entries, maxBytes = 50L))
    }

    @Test
    fun `formatCacheSize formats zero KB and MB cleanly`() {
        assertEquals("0 MB", formatCacheSize(0L))
        assertEquals("0 MB", formatCacheSize(-10L))
        assertEquals("1 KB", formatCacheSize(512L))
        assertEquals("10 KB", formatCacheSize(10 * 1024L))
        assertEquals("1.0 MB", formatCacheSize(1024L * 1024L))
        assertEquals("100.0 MB", formatCacheSize(DEFAULT_TTS_CACHE_MAX_BYTES))
    }

    @Test
    fun `disk cache put get contains and clear work with LRU touch promotion`() = runTest {
        var nowMs = 1_000L
        val dir = File(tempFolder.root, TTS_AUDIO_CACHE_DIR_NAME)
        val mime = "audio/L16;codec=pcm;rate=24000"
        val payload = ByteArray(100) { it.toByte() }
        val entrySize = payload.size.toLong() + mime.toByteArray(Charsets.UTF_8).size.toLong()

        // Budget fits exactly 2 entries, triggers eviction on 3rd
        val cache = TtsAudioCache(
            cacheDir = dir,
            maxBytes = entrySize * 2L,
            clockMs = { nowMs },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        val key1 = earTrainingPhraseCacheKey("p1", "US", "One")
        val key2 = earTrainingPhraseCacheKey("p2", "US", "Two")
        val key3 = earTrainingPhraseCacheKey("p3", "US", "Three")

        assertFalse(cache.containsSync(key1))
        assertNull(cache.get(key1))

        nowMs = 1_000L
        cache.put(key1, payload, mime)
        nowMs = 2_000L
        cache.put(key2, payload, mime)

        assertTrue(cache.contains(key1))
        assertTrue(cache.contains(key2))
        assertEquals(setOf(key1, key2), cache.cachedKeys(listOf(key1, key2, key3)))
        assertEquals(entrySize * 2L, cache.totalSizeBytes.value)

        // Access key1 at t=3000 so key1 becomes newer than key2 (t=2000)
        nowMs = 3_000L
        val hit = cache.get(key1)
        assertNotNull(hit)
        assertArrayEquals(payload, hit!!.bytes)
        assertEquals(mime, hit.mimeType)

        // Insert key3 at t=4000 -> LRU should evict key2, keeping key1 and key3
        nowMs = 4_000L
        cache.put(key3, payload, mime)

        assertTrue(cache.containsSync(key1))
        assertFalse(cache.containsSync(key2))
        assertTrue(cache.containsSync(key3))
        assertEquals(entrySize * 2L, cache.totalSizeBytes.value)

        // Clear wipes everything and resets totalSizeBytes to 0
        val revBeforeClear = cache.cacheRevision.value
        cache.clear()
        assertFalse(cache.containsSync(key1))
        assertFalse(cache.containsSync(key3))
        assertEquals(0L, cache.totalSizeBytes.value)
        assertTrue(cache.cacheRevision.value > revBeforeClear)
    }

    @Test
    fun `empty payload is ignored and zero-byte bin file counts as miss`() = runTest {
        val dir = File(tempFolder.root, TTS_AUDIO_CACHE_DIR_NAME)
        val cache = TtsAudioCache(
            cacheDir = dir,
            maxBytes = 10_000L,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        val key = earTrainingPhraseCacheKey("p1", "US", "Empty test")

        cache.put(key, ByteArray(0), "audio/L16;codec=pcm;rate=24000")
        assertFalse(cache.containsSync(key))

        // Simulate a corrupted 0-byte file on disk
        dir.mkdirs()
        File(dir, "${ttsCacheKeyDigest(key)}.bin").writeBytes(ByteArray(0))
        assertFalse(cache.containsSync(key))
        assertNull(cache.get(key))
    }

    @Test
    fun `countCachedPhrases and filterUncachedPhrases evaluate hits accurately`() {
        val phrases = listOf(
            testPhrase("p1", "First."),
            testPhrase("p2", "Second."),
            testPhrase("p3", "Third."),
            testPhrase("p1", "First.") // duplicate id ignored
        )
        val cachedSet = setOf(
            earTrainingPhraseCacheKey("p1", "US", "First."),
            earTrainingPhraseCacheKey("p3", "US", "Third.")
        )

        assertEquals(2, countCachedPhrases(phrases, "US") { it in cachedSet })
        assertEquals(
            listOf("p2"),
            filterUncachedPhrases(phrases, "US") { it in cachedSet }.map { it.id }
        )
        // Different accent -> 0 cached
        assertEquals(0, countCachedPhrases(phrases, "UK") { it in cachedSet })
        // Different engine -> 0 cached
        assertEquals(0, countCachedPhrases(phrases, "US", TtsEngineMode.CF_RELAY) { it in cachedSet })
        assertEquals(
            listOf("p1", "p2", "p3"),
            filterUncachedPhrases(phrases, "US", TtsEngineMode.CF_RELAY) { it in cachedSet }.map { it.id }
        )
    }
}
