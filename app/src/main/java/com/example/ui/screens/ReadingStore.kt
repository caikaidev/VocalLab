package com.example.ui.screens

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

internal data class Reading(val title: String, val source: String, val article: String, val question: String,
    val hint: String, val reference: String) {
    val id: String get() = MessageDigest.getInstance("SHA-256")
        .digest(listOf(title, source, article, question).joinToString("\u0000").toByteArray())
        .joinToString("") { "%02x".format(it) }

    companion object {
        fun parse(raw: String): Reading {
            require(raw.length <= 1_000_000) { "练习包超过大小限制" }
            val root = JSONObject(raw)
            require(root.optString("format") == "shiju-lesson-v1") { "需要 shiju-lesson-v1 练习包" }
            val lesson = root.optJSONObject("lesson")
            val speaking = lesson?.optJSONArray("speaking")?.optJSONObject(0)
            val quotes = lesson?.optJSONArray("words")
            val excerpts = (0 until (quotes?.length() ?: 0)).mapNotNull {
                quotes?.optJSONObject(it)?.optString("quote")?.trim()?.takeIf(String::isNotEmpty)
            }.distinct().joinToString("\n")
            val article = root.optString("text").trim().ifBlank { excerpts }
            require(article.isNotBlank() && article.length <= 100_000) { "需要文章原文或原句，最多十万字符" }
            val source = root.optString("source_url").trim()
            require(source.isEmpty() || source.startsWith("https://") || source.startsWith("http://")) { "来源链接须使用 http(s)" }
            return Reading(root.optString("title").trim().ifBlank { article.take(48) }, source, article,
                speaking?.optString("question")?.trim().orEmpty().ifBlank { "What is the main idea, and why does it matter?" },
                speaking?.optString("hint").orEmpty(), lesson?.optJSONArray("expressions")?.optJSONObject(0)?.optString("example").orEmpty())
        }
    }
}

internal class ReadingStore(context: Context, user: String) {
    private val root = File(context.noBackupFilesDir, "retelling/" + android.net.Uri.encode(user)).apply { mkdirs() }
    fun list(): List<Reading> = root.listFiles().orEmpty().filter { it.name.endsWith(".json") }
        .sortedByDescending { it.lastModified() }.mapNotNull { runCatching { Reading.parse(AtomicFile(it).openRead().bufferedReader().use { r -> r.readText() }) }.getOrNull() }
    fun save(raw: String): Reading = Reading.parse(raw).also { write(it.id + ".json", raw.toByteArray()) }
    fun audio(id: String) = AtomicFile(File(root, id + ".wav"))
    fun keepAudio(id: String, wav: ByteArray) = write(id + ".wav", wav)
    fun feedback(id: String, wav: ByteArray): String {
        val obj = runCatching { JSONObject(AtomicFile(File(root, id + ".feedback")).openRead().bufferedReader().use { it.readText() }) }.getOrNull()
        return if (obj?.optString("audio") == fingerprint(wav)) obj.optString("text") else ""
    }
    fun keepFeedback(id: String, wav: ByteArray, text: String) =
        write(id + ".feedback", JSONObject().put("audio", fingerprint(wav)).put("text", text).toString().toByteArray())
    private fun fingerprint(bytes: ByteArray) = android.util.Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes), android.util.Base64.NO_WRAP)
    private fun write(name: String, bytes: ByteArray) {
        val file = AtomicFile(File(root, name))
        val stream = file.startWrite()
        try { stream.write(bytes); file.finishWrite(stream) } catch (e: Exception) { file.failWrite(stream); throw e }
    }
}