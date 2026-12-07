package com.example.data.ai

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val REST_TAG = "DirectGeminiRest"
private const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

data class RestTokenCounts(
    val promptTokens: Long,
    val candidatesTokens: Long,
    val thoughtsTokens: Long,
    val totalTokens: Long
)

data class RestTextResult(
    val text: String,
    val modelName: String,
    val tokens: RestTokenCounts
)

data class RestAudioResult(
    val audioBytes: ByteArray,
    val mimeType: String,
    val modelName: String,
    val tokens: RestTokenCounts
)

class DirectGeminiHttpException(
    val statusCode: Int,
    override val message: String
) : Exception(message)

class DirectGeminiRestClient {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    suspend fun verifyApiKey(apiKey: String): Result<Long> {
        val cleaned = apiKey.trim()
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("API Key 不能为空"))
        }
        val startMs = System.currentTimeMillis()
        return try {
            val bodyJson = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", "Reply OK"))
                        )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("maxOutputTokens", 16)
                        put("thinkingConfig", JSONObject().put("thinkingLevel", "MINIMAL"))
                    }
                )
            }
            withTimeout(15_000L) {
                executePost(
                    apiKey = cleaned,
                    modelName = "gemini-3.5-flash-lite",
                    bodyJson = bodyJson
                )
            }
            Result.success(System.currentTimeMillis() - startMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateStructuredAudioJson(
        apiKey: String,
        primaryModel: String,
        fallbackModel: String,
        primaryTimeoutMs: Long,
        fallbackTimeoutMs: Long,
        systemInstruction: String,
        audioWavBytes: ByteArray,
        userPromptText: String,
        responseSchemaJson: JSONObject
    ): RestTextResult {
        val encodedAudio = Base64.encodeToString(audioWavBytes, Base64.NO_WRAP)

        fun buildPayload(thinkingLevel: String): JSONObject = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemInstruction))
                )
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put(
                            "parts",
                            JSONArray().apply {
                                put(
                                    JSONObject().put(
                                        "inlineData",
                                        JSONObject().apply {
                                            put("mimeType", "audio/wav")
                                            put("data", encodedAudio)
                                        }
                                    )
                                )
                                put(JSONObject().put("text", userPromptText))
                            }
                        )
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("responseSchema", responseSchemaJson)
                    put("maxOutputTokens", 4096)
                    put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))
                }
            )
        }

        val (responseJson, executedModel) = try {
            val json = withTimeout(primaryTimeoutMs) {
                executePost(apiKey, primaryModel, buildPayload("LOW"))
            }
            json to primaryModel
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(REST_TAG, "Direct primary model timed out; failing over to $fallbackModel", e)
            val json = withTimeout(fallbackTimeoutMs) {
                executePost(apiKey, fallbackModel, buildPayload("MINIMAL"))
            }
            json to fallbackModel
        } catch (e: CancellationException) {
            throw e
        } catch (e: DirectGeminiHttpException) {
            if (e.statusCode in listOf(429, 503, 504)) {
                Log.w(REST_TAG, "Direct primary model returned ${e.statusCode}; failing over", e)
                val json = withTimeout(fallbackTimeoutMs) {
                    executePost(apiKey, fallbackModel, buildPayload("MINIMAL"))
                }
                json to fallbackModel
            } else {
                throw e
            }
        }

        val text = extractTextFromResponse(responseJson)
        val tokens = extractTokenCounts(responseJson.optJSONObject("usageMetadata"))
        return RestTextResult(
            text = text,
            modelName = executedModel,
            tokens = tokens
        )
    }

    suspend fun generateStructuredTextJson(
        apiKey: String,
        primaryModel: String,
        fallbackModel: String,
        primaryTimeoutMs: Long,
        fallbackTimeoutMs: Long,
        systemInstruction: String,
        userPromptText: String,
        responseSchemaJson: JSONObject,
        maxOutputTokens: Int = 512,
        primaryThinkingLevel: String = "MINIMAL",
        fallbackThinkingLevel: String = "LOW"
    ): RestTextResult {
        fun buildPayload(thinkingLevel: String): JSONObject = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemInstruction))
                )
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", userPromptText))
                        )
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("responseSchema", responseSchemaJson)
                    put("maxOutputTokens", maxOutputTokens)
                    put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))
                }
            )
        }

        val (responseJson, executedModel) = try {
            val json = withTimeout(primaryTimeoutMs) {
                executePost(apiKey, primaryModel, buildPayload(primaryThinkingLevel))
            }
            json to primaryModel
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(REST_TAG, "Direct text model $primaryModel timed out; failing over to $fallbackModel", e)
            val json = withTimeout(fallbackTimeoutMs) {
                executePost(apiKey, fallbackModel, buildPayload(fallbackThinkingLevel))
            }
            json to fallbackModel
        } catch (e: CancellationException) {
            throw e
        } catch (e: DirectGeminiHttpException) {
            if (e.statusCode in listOf(429, 503, 504)) {
                Log.w(REST_TAG, "Direct text model $primaryModel returned ${e.statusCode}; failing over", e)
                val json = withTimeout(fallbackTimeoutMs) {
                    executePost(apiKey, fallbackModel, buildPayload(fallbackThinkingLevel))
                }
                json to fallbackModel
            } else {
                throw e
            }
        }

        val text = extractTextFromResponse(responseJson)
        val tokens = extractTokenCounts(responseJson.optJSONObject("usageMetadata"))
        return RestTextResult(
            text = text,
            modelName = executedModel,
            tokens = tokens
        )
    }

    suspend fun synthesizeSpeechAudio(
        apiKey: String,
        ttsModel: String,
        timeoutMs: Long,
        promptText: String,
        voiceName: String = "Kore",
        onAudioChunk: (suspend (ByteArray, String) -> Unit)? = null
    ): RestAudioResult {
        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", promptText)))
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("responseModalities", JSONArray().put("AUDIO"))
                    put(
                        "speechConfig",
                        JSONObject().put(
                            "voiceConfig",
                            JSONObject().put(
                                "prebuiltVoiceConfig",
                                JSONObject().put("voiceName", voiceName)
                            )
                        )
                    )
                }
            )
        }

        return withTimeout(timeoutMs) {
            withContext(Dispatchers.IO) {
                val url = "$GEMINI_API_BASE/$ttsModel:streamGenerateContent?alt=sse"
                val request = Request.Builder()
                    .url(url)
                    .addHeader("x-goog-api-key", apiKey)
                    .addHeader("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                val allBytes = ByteArrayOutputStream()
                var detectedMimeType = "audio/L16;codec=pcm;rate=24000"
                var lastUsage: JSONObject? = null

                val call = httpClient.newCall(request)
                try {
                    call.execute().use { response ->
                        if (!response.isSuccessful) {
                            val rawBody = response.body?.string().orEmpty()
                            val errorDetail = try {
                                JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
                            } catch (_: Exception) {
                                rawBody.take(200)
                            }
                            val friendly = when (response.code) {
                                400 -> "AI Studio 请求参数或密钥格式错误 (400)：$errorDetail"
                                401, 403 -> "AI Studio API Key 无效或无权访问该模型 (${response.code})：$errorDetail"
                                429 -> "AI Studio API 配额/频率受限 (429)：$errorDetail"
                                else -> "AI Studio 接口错误 (${response.code})：$errorDetail"
                            }
                            throw DirectGeminiHttpException(response.code, friendly)
                        }

                        val reader = response.body?.charStream()?.buffered()
                            ?: throw IOException("AI Studio 返回了空响应流")

                        val rawFallback = StringBuilder()
                        var sawSseEvent = false
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            currentCoroutineContext().ensureActive()
                            val trimmed = line?.trim().orEmpty()
                            if (trimmed.isEmpty()) continue
                            if (trimmed.startsWith("data:")) {
                                sawSseEvent = true
                                val jsonText = trimmed.removePrefix("data:").trim()
                                if (jsonText.isEmpty() || jsonText == "[DONE]") continue
                                val chunkJson = try {
                                    JSONObject(jsonText)
                                } catch (_: Exception) {
                                    continue
                                }
                                chunkJson.optJSONObject("usageMetadata")?.let { lastUsage = it }
                                val parts = chunkJson.optJSONArray("candidates")
                                    ?.optJSONObject(0)
                                    ?.optJSONObject("content")
                                    ?.optJSONArray("parts") ?: continue
                                for (i in 0 until parts.length()) {
                                    val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                                    val mime = inline.optString("mimeType")
                                    val data = inline.optString("data")
                                    if (mime.startsWith("audio/", ignoreCase = true) && data.isNotEmpty()) {
                                        detectedMimeType = mime
                                        val decoded = Base64.decode(data, Base64.DEFAULT)
                                        if (decoded.isNotEmpty()) {
                                            allBytes.write(decoded)
                                            onAudioChunk?.invoke(decoded, mime)
                                        }
                                    }
                                }
                            } else if (!sawSseEvent) {
                                rawFallback.append(trimmed)
                            }
                        }

                        if (!sawSseEvent && rawFallback.isNotEmpty()) {
                            val responseJson = JSONObject(rawFallback.toString())
                            responseJson.optJSONObject("usageMetadata")?.let { lastUsage = it }
                            val parts = responseJson.optJSONArray("candidates")
                                ?.optJSONObject(0)
                                ?.optJSONObject("content")
                                ?.optJSONArray("parts")
                            if (parts != null) {
                                for (i in 0 until parts.length()) {
                                    val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                                    val mime = inline.optString("mimeType")
                                    val data = inline.optString("data")
                                    if (mime.startsWith("audio/", ignoreCase = true) && data.isNotEmpty()) {
                                        detectedMimeType = mime
                                        val decoded = Base64.decode(data, Base64.DEFAULT)
                                        if (decoded.isNotEmpty()) {
                                            allBytes.write(decoded)
                                            onAudioChunk?.invoke(decoded, mime)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    call.cancel()
                    throw e
                }

                val finalBytes = allBytes.toByteArray()
                if (finalBytes.isEmpty()) {
                    throw IllegalStateException("AI Studio TTS 未返回音频数据，请检查 Key 权限或稍后重试。")
                }
                RestAudioResult(
                    audioBytes = finalBytes,
                    mimeType = detectedMimeType,
                    modelName = ttsModel,
                    tokens = extractTokenCounts(lastUsage)
                )
            }
        }
    }

    private suspend fun executePost(
        apiKey: String,
        modelName: String,
        bodyJson: JSONObject
    ): JSONObject = withContext(Dispatchers.IO) {
        val url = "$GEMINI_API_BASE/$modelName:generateContent"
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errorDetail = try {
                    JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
                } catch (_: Exception) {
                    rawBody.take(200)
                }
                val friendly = when (response.code) {
                    400 -> "AI Studio 请求参数或密钥格式错误 (400)：$errorDetail"
                    401, 403 -> "AI Studio API Key 无效或无权访问该模型 (${response.code})：$errorDetail"
                    429 -> "AI Studio API 配额/频率受限 (429)：$errorDetail"
                    else -> "AI Studio 接口错误 (${response.code})：$errorDetail"
                }
                throw DirectGeminiHttpException(response.code, friendly)
            }
            if (rawBody.isBlank()) {
                throw IOException("AI Studio 返回了空响应体")
            }
            JSONObject(rawBody)
        }
    }

    private fun extractTextFromResponse(json: JSONObject): String {
        val parts = json.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            val text = part.optString("text", "")
            if (text.isNotEmpty()) sb.append(text)
        }
        return sb.toString()
    }

    private fun extractTokenCounts(usage: JSONObject?): RestTokenCounts {
        if (usage == null) return RestTokenCounts(0L, 0L, 0L, 0L)
        val prompt = usage.optLong("promptTokenCount", 0L).coerceAtLeast(0L)
        val candidates = usage.optLong("candidatesTokenCount", 0L).coerceAtLeast(0L)
        val thoughts = usage.optLong("thoughtsTokenCount", 0L).coerceAtLeast(0L)
        val rawTotal = usage.optLong("totalTokenCount", 0L)
        val total = if (rawTotal > 0L) rawTotal else prompt + candidates + thoughts
        return RestTokenCounts(prompt, candidates, thoughts, total)
    }

    companion object {
        fun pronunciationSchemaJson(): JSONObject = JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("transcript", JSONObject().put("type", "STRING"))
                    put("overallScore", JSONObject().put("type", "INTEGER"))
                    put("accuracyScore", JSONObject().put("type", "INTEGER"))
                    put("fluencyScore", JSONObject().put("type", "INTEGER"))
                    put("intonationScore", JSONObject().put("type", "INTEGER"))
                    put("rhythmScore", JSONObject().put("type", "INTEGER"))
                    put("summaryFeedback", JSONObject().put("type", "STRING"))
                    put(
                        "wordFeedbacks",
                        JSONObject().apply {
                            put("type", "ARRAY")
                            put(
                                "items",
                                JSONObject().apply {
                                    put("type", "OBJECT")
                                    put(
                                        "properties",
                                        JSONObject().apply {
                                            put("word", JSONObject().put("type", "STRING"))
                                            put("expectedIpa", JSONObject().put("type", "STRING"))
                                            put(
                                                "rating",
                                                JSONObject().apply {
                                                    put("type", "STRING")
                                                    put("enum", JSONArray(listOf("GOOD", "FAIR", "NEEDS_WORK")))
                                                }
                                            )
                                            put("tip", JSONObject().put("type", "STRING"))
                                        }
                                    )
                                    put("required", JSONArray(listOf("word", "expectedIpa", "rating", "tip")))
                                }
                            )
                        }
                    )
                }
            )
            put(
                "required",
                JSONArray(
                    listOf(
                        "transcript", "overallScore", "accuracyScore", "fluencyScore",
                        "intonationScore", "rhythmScore", "summaryFeedback", "wordFeedbacks"
                    )
                )
            )
        }

        fun dialogueSchemaJson(): JSONObject = JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("userTranscript", JSONObject().put("type", "STRING"))
                    put("accentScore", JSONObject().put("type", "INTEGER"))
                    put("accuracyScore", JSONObject().put("type", "INTEGER"))
                    put("fluencyScore", JSONObject().put("type", "INTEGER"))
                    put("intonationScore", JSONObject().put("type", "INTEGER"))
                    put("rhythmScore", JSONObject().put("type", "INTEGER"))
                    put("pronunciationTip", JSONObject().put("type", "STRING"))
                    put("naturalAlternative", JSONObject().put("type", "STRING"))
                    put("coachReplyEn", JSONObject().put("type", "STRING"))
                    put("coachReplyZh", JSONObject().put("type", "STRING"))
                    put(
                        "weakWords",
                        JSONObject().apply {
                            put("type", "ARRAY")
                            put("items", JSONObject().put("type", "STRING"))
                        }
                    )
                }
            )
            put(
                "required",
                JSONArray(
                    listOf(
                        "userTranscript", "accentScore", "accuracyScore", "fluencyScore",
                        "intonationScore", "rhythmScore", "pronunciationTip",
                        "naturalAlternative", "coachReplyEn", "coachReplyZh", "weakWords"
                    )
                )
            )
        }

        fun wordLookupSchemaJson(): JSONObject = JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("ipa", JSONObject().put("type", "STRING"))
                    put("meaningZh", JSONObject().put("type", "STRING"))
                    put("tipZh", JSONObject().put("type", "STRING"))
                }
            )
            put("required", JSONArray(listOf("ipa", "meaningZh", "tipZh")))
        }

        fun dialogueOpeningSchemaJson(): JSONObject = JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("coachReplyEn", JSONObject().put("type", "STRING"))
                    put("coachReplyZh", JSONObject().put("type", "STRING"))
                }
            )
            put("required", JSONArray(listOf("coachReplyEn", "coachReplyZh")))
        }
    }
}
