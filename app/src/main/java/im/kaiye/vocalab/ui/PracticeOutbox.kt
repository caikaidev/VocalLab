package im.kaiye.vocalab.ui

import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class PendingSessionSave(
    val mode: String,
    val accent: String,
    val title: String,
    val targetText: String,
    val transcript: String,
    val overallScore: Int,
    val accuracyScore: Int,
    val fluencyScore: Int,
    val intonationScore: Int,
    val rhythmScore: Int,
    val summaryFeedback: String,
    val weakWords: List<String>,
    val id: String = UUID.randomUUID().toString()
)

/**
 * One immutable record per file, scoped to the account. Audio stays in SessionAudioStore.
 * Calls originate on the ViewModel's main dispatcher. Only file access runs on IO.
 */
internal class PracticeOutbox(root: File, userId: String) {
    private val directory = File(root, "practice-v1/" + android.util.Base64.encodeToString(
        userId.toByteArray(), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP
    ))
    private val pending = linkedMapOf<String, PendingSessionSave>()
    private val inFlight = mutableSetOf<String>()
    private val discarded = mutableSetOf<String>()
    private var readError = false
    private val volatileIds = mutableSetOf<String>()

    val warning: String?
        get() = when {
            readError -> "部分本地练习记录读取失败，请重试同步"
            volatileIds.isNotEmpty() -> "练习未能写入本机，请保持应用开启并重试同步"
            pending.keys.any { it !in inFlight } -> "练习已保存在本机，待同步"
            else -> null
        }

    private fun file(id: String) = File(directory, "$id.json")

    suspend fun restore() {
        var failed = false
        val restored = withContext(Dispatchers.IO) {
            val files = directory.listFiles()
            if (files == null && directory.exists()) failed = true
            files.orEmpty().filter { it.extension == "json" }.mapNotNull { file ->
                try {
                    val data = JSONObject(file.readText())
                    val words = data.getJSONArray("weakWords")
                    PendingSessionSave(
                        data.getString("mode"), data.getString("accent"), data.getString("title"),
                        data.getString("targetText"), data.getString("transcript"), data.getInt("overallScore"),
                        data.getInt("accuracyScore"), data.getInt("fluencyScore"), data.getInt("intonationScore"),
                        data.getInt("rhythmScore"), data.getString("summaryFeedback"),
                        List(words.length()) { words.getString(it) }, file.nameWithoutExtension
                    )
                } catch (_: java.io.FileNotFoundException) {
                    // A concurrent acknowledgement may have removed the file after listing.
                    if (file.exists()) failed = true
                    null
                } catch (_: IOException) {
                    failed = true
                    null
                } catch (_: JSONException) {
                    failed = true
                    null
                }
            }
        }
        readError = failed
        for (item in restored) {
            if (item.id !in discarded) pending.putIfAbsent(item.id, item)
        }
    }

    private suspend fun persist(item: PendingSessionSave) = withContext(NonCancellable + Dispatchers.IO) {
        val data = JSONObject().apply {
            put("mode", item.mode)
            put("accent", item.accent)
            put("title", item.title)
            put("targetText", item.targetText)
            put("transcript", item.transcript)
            put("overallScore", item.overallScore)
            put("accuracyScore", item.accuracyScore)
            put("fluencyScore", item.fluencyScore)
            put("intonationScore", item.intonationScore)
            put("rhythmScore", item.rhythmScore)
            put("summaryFeedback", item.summaryFeedback)
            put("weakWords", JSONArray(item.weakWords))
        }
        val target = AtomicFile(file(item.id))
        val stream = target.startWrite()
        try {
            stream.write(data.toString().toByteArray())
            target.finishWrite(stream)
            if (!file(item.id).isFile) throw IOException("Outbox commit failed")
        } catch (e: IOException) {
            target.failWrite(stream)
            throw e
        }
    }

    suspend fun submit(item: PendingSessionSave, send: suspend (PendingSessionSave) -> Boolean) {
        if (item.id in discarded || !inFlight.add(item.id)) return
        try {
            if (pending.put(item.id, item) == null || item.id in volatileIds) {
                try {
                    persist(item)
                    volatileIds.remove(item.id)
                } catch (_: IOException) {
                    volatileIds.add(item.id)
                }
            }
            if (send(item)) acknowledge(item.id)
        } finally {
            inFlight.remove(item.id)
        }
    }

    suspend fun acknowledge(id: String) {
        val removed = withContext(Dispatchers.IO) { file(id).delete() || !file(id).exists() }
        if (removed) {
            discarded.add(id)
            pending.remove(id)
            volatileIds.remove(id)
        } else {
            readError = true
        }
    }

    suspend fun retry(send: suspend (PendingSessionSave) -> Boolean) {
        restore()
        for (item in pending.values.toList()) submit(item, send)
    }
}
