package im.kaiye.vocalab.data.audio

import android.content.Context
import android.util.Log
import im.kaiye.vocalab.data.model.TtsEngineMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale

private const val CACHE_TAG = "TtsAudioCache"
private const val DEFAULT_PCM_MIME_TYPE = "audio/L16;codec=pcm;rate=24000"

const val TTS_AUDIO_CACHE_DIR_NAME = "tts_audio_cache"
const val DEFAULT_TTS_CACHE_MAX_BYTES: Long = 100L * 1024L * 1024L

data class CachedAudioEntry(
    val bytes: ByteArray,
    val mimeType: String
)

data class DiskCacheEntryMeta(
    val id: String,
    val sizeBytes: Long,
    val lastAccessMs: Long
)

/**
 * Pure LRU eviction planner.
 * Returns entry IDs to evict (oldest [DiskCacheEntryMeta.lastAccessMs] first, tie-broken by [DiskCacheEntryMeta.id])
 * until remaining total bytes <= [maxBytes].
 */
fun planLruEvictions(
    entries: List<DiskCacheEntryMeta>,
    maxBytes: Long
): List<String> {
    if (entries.isEmpty()) return emptyList()
    val sortedOldestFirst = entries.sortedWith(
        compareBy<DiskCacheEntryMeta> { it.lastAccessMs }.thenBy { it.id }
    )
    if (maxBytes <= 0L) {
        return sortedOldestFirst.map { it.id }
    }
    var remainingBytes = sortedOldestFirst.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    if (remainingBytes <= maxBytes) return emptyList()

    val evicted = mutableListOf<String>()
    for (entry in sortedOldestFirst) {
        if (remainingBytes <= maxBytes) break
        evicted.add(entry.id)
        remainingBytes -= entry.sizeBytes.coerceAtLeast(0L)
    }
    return evicted
}

fun formatCacheSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val oneMb = 1024L * 1024L
    if (bytes < oneMb) {
        val kb = ((bytes + 1023L) / 1024L).coerceAtLeast(1L)
        return "$kb KB"
    }
    return String.format(Locale.US, "%.1f MB", bytes.toDouble() / oneMb.toDouble())
}

fun ttsCacheKeyDigest(cacheKey: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(cacheKey.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }.take(32)
}

/**
 * Engine-scoped persistent disk cache key for general TTS playback (Accent Studio,
 * Dialogue Coach, Word Lookup, Vocabulary Study):
 * `engine:<ENGINE>|<ACCENT>|<trimmedText>`
 *
 * Isolates Gemini TTS and CF Relay audio so switching engines never cross-serves cached audio.
 */
fun ttsSpeechCacheKey(
    engine: TtsEngineMode,
    accentCode: String,
    text: String
): String {
    val normalizedEngine = engine.code.trim().uppercase(Locale.US)
    val normalizedAccent = accentCode.trim().uppercase(Locale.US)
    return "engine:$normalizedEngine|$normalizedAccent|${text.trim()}"
}

/**
 * Single-layer persistent disk LRU cache under `<filesDir>/tts_audio_cache` for synthesized TTS audio.
 * Shared across Ear Training (including offline pre-download) and Accent Studio / Dialogue playback
 * with a bounded 100 MB budget.
 */
class TtsAudioCache internal constructor(
    private val cacheDir: File,
    private val maxBytes: Long = DEFAULT_TTS_CACHE_MAX_BYTES,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    constructor(context: Context) : this(
        cacheDir = File(context.applicationContext.filesDir, TTS_AUDIO_CACHE_DIR_NAME)
    )

    private val ioLock = Any()

    private val _totalSizeBytes = MutableStateFlow(0L)
    val totalSizeBytes: StateFlow<Long> = _totalSizeBytes.asStateFlow()

    private val _cacheRevision = MutableStateFlow(0L)
    val cacheRevision: StateFlow<Long> = _cacheRevision.asStateFlow()

    internal val directory: File
        get() = cacheDir

    fun containsSync(cacheKey: String): Boolean {
        if (cacheKey.isBlank()) return false
        synchronized(ioLock) {
            val hash = ttsCacheKeyDigest(cacheKey)
            val dataFile = File(cacheDir, "$hash.bin")
            return dataFile.isFile && dataFile.length() > 0L
        }
    }

    suspend fun contains(cacheKey: String): Boolean = withContext(ioDispatcher) {
        containsSync(cacheKey)
    }

    suspend fun cachedKeys(keys: Collection<String>): Set<String> = withContext(ioDispatcher) {
        if (keys.isEmpty()) return@withContext emptySet()
        synchronized(ioLock) {
            val hits = HashSet<String>(keys.size)
            for (key in keys) {
                if (key.isBlank()) continue
                val hash = ttsCacheKeyDigest(key)
                val dataFile = File(cacheDir, "$hash.bin")
                if (dataFile.isFile && dataFile.length() > 0L) {
                    hits.add(key)
                }
            }
            hits
        }
    }

    suspend fun get(cacheKey: String): CachedAudioEntry? {
        if (cacheKey.isBlank()) return null
        return withContext(ioDispatcher) {
            synchronized(ioLock) {
                try {
                    val hash = ttsCacheKeyDigest(cacheKey)
                    val dataFile = File(cacheDir, "$hash.bin")
                    val metaFile = File(cacheDir, "$hash.meta")
                    if (!dataFile.isFile || dataFile.length() <= 0L) return@synchronized null
                    val bytes = dataFile.readBytes()
                    if (bytes.isEmpty()) return@synchronized null
                    val mimeType = if (metaFile.isFile) {
                        metaFile.readText().trim().ifBlank { DEFAULT_PCM_MIME_TYPE }
                    } else {
                        DEFAULT_PCM_MIME_TYPE
                    }
                    dataFile.setLastModified(clockMs())
                    CachedAudioEntry(bytes = bytes, mimeType = mimeType)
                } catch (e: Exception) {
                    runCatching { Log.w(CACHE_TAG, "Failed reading cached TTS audio", e) }
                    null
                }
            }
        }
    }

    suspend fun put(cacheKey: String, bytes: ByteArray, mimeType: String) {
        if (cacheKey.isBlank() || bytes.isEmpty()) return
        withContext(ioDispatcher) {
            synchronized(ioLock) {
                try {
                    if (!cacheDir.exists()) cacheDir.mkdirs()
                    val hash = ttsCacheKeyDigest(cacheKey)
                    val tmpData = File(cacheDir, "$hash.tmp")
                    val dataFile = File(cacheDir, "$hash.bin")
                    val metaFile = File(cacheDir, "$hash.meta")
                    tmpData.writeBytes(bytes)
                    if (!tmpData.renameTo(dataFile)) {
                        dataFile.writeBytes(bytes)
                        tmpData.delete()
                    }
                    metaFile.writeText(mimeType.ifBlank { DEFAULT_PCM_MIME_TYPE })
                    val now = clockMs()
                    dataFile.setLastModified(now)
                    metaFile.setLastModified(now)
                    pruneDiskLruLocked()
                    _totalSizeBytes.value = computeTotalSizeBytesLocked()
                    _cacheRevision.value += 1L
                } catch (e: Exception) {
                    runCatching { Log.w(CACHE_TAG, "Failed persisting TTS audio to disk cache", e) }
                }
            }
        }
    }

    suspend fun refreshTotalSizeBytes(): Long = withContext(ioDispatcher) {
        totalSizeBytesSync()
    }

    fun totalSizeBytesSync(): Long = synchronized(ioLock) {
        val total = computeTotalSizeBytesLocked()
        _totalSizeBytes.value = total
        total
    }

    suspend fun clear() {
        withContext(ioDispatcher) {
            synchronized(ioLock) {
                try {
                    cacheDir.listFiles()?.forEach { file ->
                        if (file.isFile) {
                            file.delete()
                        }
                    }
                } catch (e: Exception) {
                    runCatching { Log.w(CACHE_TAG, "Failed clearing TTS disk cache", e) }
                } finally {
                    _totalSizeBytes.value = computeTotalSizeBytesLocked()
                    _cacheRevision.value += 1L
                }
            }
        }
    }

    private fun pruneDiskLruLocked() {
        val binFiles = cacheDir.listFiles { f -> f.isFile && f.name.endsWith(".bin") } ?: return
        if (binFiles.isEmpty()) return
        val entries = binFiles.map { binFile ->
            val id = binFile.name.removeSuffix(".bin")
            val metaFile = File(cacheDir, "$id.meta")
            val metaLen = if (metaFile.isFile) metaFile.length().coerceAtLeast(0L) else 0L
            DiskCacheEntryMeta(
                id = id,
                sizeBytes = binFile.length().coerceAtLeast(0L) + metaLen,
                lastAccessMs = binFile.lastModified()
            )
        }
        val toEvict = planLruEvictions(entries, maxBytes)
        for (id in toEvict) {
            File(cacheDir, "$id.bin").delete()
            File(cacheDir, "$id.meta").delete()
        }
    }

    private fun computeTotalSizeBytesLocked(): Long {
        if (!cacheDir.isDirectory) return 0L
        val files = cacheDir.listFiles { f ->
            f.isFile && (f.name.endsWith(".bin") || f.name.endsWith(".meta"))
        } ?: return 0L
        return files.sumOf { it.length().coerceAtLeast(0L) }
    }
}
