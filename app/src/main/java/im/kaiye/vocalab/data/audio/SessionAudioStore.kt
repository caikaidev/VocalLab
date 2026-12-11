package im.kaiye.vocalab.data.audio

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException

private const val STORE_TAG = "SessionAudioStore"
private const val RECORDINGS_DIR_NAME = "session_recordings"
private const val DEFAULT_KEEP_LATEST = 300

/**
 * Local file store for ACCENT practice session WAV recordings.
 * Persists files at `<filesDir>/session_recordings/<sessionId>.wav` and prunes
 * the oldest recordings to bound local disk usage.
 */
class SessionAudioStore internal constructor(
    private val recordingsDir: File
) {
    constructor(context: Context) : this(
        File(context.applicationContext.filesDir, RECORDINGS_DIR_NAME)
    )

    private val ioLock = Any()

    fun file(sessionId: String): File {
        require(isValidSessionId(sessionId)) { "Invalid sessionId: $sessionId" }
        return File(recordingsDir, "$sessionId.wav")
    }

    fun exists(sessionId: String): Boolean {
        if (!isValidSessionId(sessionId)) return false
        val target = file(sessionId)
        return target.isFile && target.length() > 0L
    }

    @Throws(IOException::class)
    fun save(sessionId: String, wavBytes: ByteArray) {
        require(isValidSessionId(sessionId)) { "Invalid sessionId: $sessionId" }
        if (wavBytes.isEmpty()) return

        synchronized(ioLock) {
            if (!recordingsDir.exists() && !recordingsDir.mkdirs() && !recordingsDir.isDirectory) {
                throw IOException("Unable to create session recordings directory: ${recordingsDir.absolutePath}")
            }
            val target = file(sessionId)
            val temp = File(recordingsDir, "$sessionId.wav.tmp")
            temp.writeBytes(wavBytes)
            if (!temp.renameTo(target)) {
                target.writeBytes(wavBytes)
                temp.delete()
            }
            runCatching {
                prune(DEFAULT_KEEP_LATEST)
            }.onFailure { err ->
                Log.w(STORE_TAG, "Failed to prune session recordings", err)
            }
        }
    }

    fun delete(sessionId: String): Boolean {
        if (!isValidSessionId(sessionId)) return false
        synchronized(ioLock) {
            val target = file(sessionId)
            return if (target.exists()) target.delete() else false
        }
    }

    fun prune(keepLatest: Int = DEFAULT_KEEP_LATEST) {
        synchronized(ioLock) {
            val limit = keepLatest.coerceAtLeast(0)
            val wavFiles = recordingsDir.listFiles { f -> f.isFile && f.name.endsWith(".wav") } ?: return
            if (wavFiles.size <= limit) return
            val sortedOldestFirst = wavFiles.sortedWith(
                compareBy<File> { it.lastModified() }.thenBy { it.name }
            )
            val toDeleteCount = sortedOldestFirst.size - limit
            for (i in 0 until toDeleteCount) {
                sortedOldestFirst[i].delete()
            }
        }
    }

    private fun isValidSessionId(sessionId: String): Boolean =
        sessionId.isNotBlank() &&
            !sessionId.contains('/') &&
            !sessionId.contains('\\') &&
            !sessionId.contains("..")
}
