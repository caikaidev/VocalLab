package com.example.data.audio

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

private const val CACHE_TAG = "TtsAudioCache"
private const val MAX_MEMORY_ENTRIES = 32
private const val MAX_DISK_FILES = 64

data class CachedAudioEntry(
    val bytes: ByteArray,
    val mimeType: String
)

/**
 * Two-tier (RAM + local cacheDir) LRU cache for synthesized Gemini TTS audio.
 * Ensures repeated listens, phrase revisits, and 0.8x/1.0x speed switches play instantaneously
 * across app restarts with zero network latency or extra token consumption.
 */
class TtsAudioCache(context: Context) {
    private val cacheDir: File = File(context.applicationContext.cacheDir, "tts_pcm_cache").apply {
        if (!exists()) mkdirs()
    }

    private val memoryCache = object : LinkedHashMap<String, CachedAudioEntry>(
        MAX_MEMORY_ENTRIES,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAudioEntry>?): Boolean {
            return size > MAX_MEMORY_ENTRIES
        }
    }

    suspend fun get(cacheKey: String): CachedAudioEntry? {
        synchronized(memoryCache) {
            memoryCache[cacheKey]?.let { return it }
        }
        return withContext(Dispatchers.IO) {
            try {
                val hash = sha256Hex(cacheKey)
                val dataFile = File(cacheDir, "$hash.bin")
                val metaFile = File(cacheDir, "$hash.meta")
                if (!dataFile.exists() || dataFile.length() <= 0L) return@withContext null
                val bytes = dataFile.readBytes()
                val mimeType = if (metaFile.exists()) {
                    metaFile.readText().trim().ifBlank { "audio/L16;codec=pcm;rate=24000" }
                } else {
                    "audio/L16;codec=pcm;rate=24000"
                }
                dataFile.setLastModified(System.currentTimeMillis())
                val entry = CachedAudioEntry(bytes = bytes, mimeType = mimeType)
                synchronized(memoryCache) {
                    memoryCache[cacheKey] = entry
                }
                entry
            } catch (e: Exception) {
                Log.w(CACHE_TAG, "Failed reading cached TTS audio", e)
                null
            }
        }
    }

    suspend fun put(cacheKey: String, bytes: ByteArray, mimeType: String) {
        if (bytes.isEmpty()) return
        val entry = CachedAudioEntry(bytes = bytes, mimeType = mimeType)
        synchronized(memoryCache) {
            memoryCache[cacheKey] = entry
        }
        withContext(Dispatchers.IO) {
            try {
                if (!cacheDir.exists()) cacheDir.mkdirs()
                val hash = sha256Hex(cacheKey)
                val tmpData = File(cacheDir, "$hash.tmp")
                val dataFile = File(cacheDir, "$hash.bin")
                val metaFile = File(cacheDir, "$hash.meta")
                tmpData.writeBytes(bytes)
                if (!tmpData.renameTo(dataFile)) {
                    dataFile.writeBytes(bytes)
                    tmpData.delete()
                }
                metaFile.writeText(mimeType)
                pruneDiskIfNeeded()
            } catch (e: Exception) {
                Log.w(CACHE_TAG, "Failed persisting TTS audio to disk cache", e)
            }
        }
    }

    private fun pruneDiskIfNeeded() {
        val binFiles = cacheDir.listFiles { f -> f.isFile && f.name.endsWith(".bin") } ?: return
        if (binFiles.size <= MAX_DISK_FILES) return
        val sorted = binFiles.sortedBy { it.lastModified() }
        val toRemove = sorted.size - MAX_DISK_FILES
        for (i in 0 until toRemove) {
            val f = sorted[i]
            val meta = File(cacheDir, f.name.removeSuffix(".bin") + ".meta")
            f.delete()
            meta.delete()
        }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }
}
