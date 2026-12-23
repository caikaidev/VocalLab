package im.kaiye.vocalab.data.ai

import android.util.Base64
import im.kaiye.vocalab.core.INVALID_CREDENTIAL_MESSAGE
import im.kaiye.vocalab.core.isValidCredential
import im.kaiye.vocalab.core.OFFICIAL_GEMINI_API_ORIGIN
import im.kaiye.vocalab.core.ServiceProfile
import im.kaiye.vocalab.core.ServiceProfileType
import im.kaiye.vocalab.core.defaultModelFor
import im.kaiye.vocalab.core.defaultServiceProfile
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

internal const val GEMINI_API_PATH_PREFIX = "/v1beta/models"
internal const val RELAY_TOKEN_HEADER = "x-relay-token"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

internal fun resolveGeminiEndpointUrl(baseUrl: String?, path: String): String {
    val origin = baseUrl?.trim()?.trimEnd('/').takeUnless { it.isNullOrEmpty() }
        ?: OFFICIAL_GEMINI_API_ORIGIN
    val normalizedPath = if (path.startsWith("/")) path else "/$path"
    return "$origin$normalizedPath"
}

internal fun buildConnectionTestHttpErrorMessage(statusCode: Int): String = when (statusCode) {
    401, 403 -> "Key 或中转令牌无效"
    404 -> "地址不对"
    else -> "连接失败 (HTTP $statusCode)"
}

internal const val CONNECTION_TEST_NETWORK_ERROR_MESSAGE = "网络不通或地址不可达"
internal const val RELAY_TOKEN_INVALID_MESSAGE = "中转令牌无效"
internal const val RELAY_ONLY_CONNECTION_SUCCESS_MESSAGE =
    "中转可达、令牌有效；未填 Gemini Key，Gemini 模型调用不可用"

data class ConnectionTestResult(
    val latencyMs: Long,
    val isRelayOnly: Boolean = false,
    val message: String? = null
)

internal fun buildHttpErrorMessage(
    statusCode: Int,
    errorDetail: String,
    isUsingRelay: Boolean
): String {
    val detailSuffix = errorDetail.trim().let { if (it.isNotEmpty()) "：$it" else "" }
    return when (statusCode) {
        400 -> "AI Studio 请求参数或密钥格式错误 (400)$detailSuffix"
        401 -> if (isUsingRelay) {
            "中转令牌不正确或中转未授权，请检查中转令牌与中转服务配置 (401)$detailSuffix"
        } else {
            "AI Studio API Key 无效或未授权 (401)$detailSuffix"
        }
        403 -> "AI Studio API Key 无效或无权访问该模型 (403)$detailSuffix"
        429 -> "AI Studio API 配额/频率受限 (429)$detailSuffix"
        else -> "AI Studio 接口错误 ($statusCode)$detailSuffix"
    }
}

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

class DirectGeminiRestClient(
    private val profileProvider: (ServiceProfileType) -> ServiceProfile = { type ->
        defaultServiceProfile(type)
    },
    private val httpClientOverride: OkHttpClient? = null
) {
    private val httpClient: OkHttpClient by lazy {
        httpClientOverride ?: OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun resolveProfile(type: ServiceProfileType): ServiceProfile {
        val raw = profileProvider(type)
        return ServiceProfile(
            baseUrl = raw.effectiveBaseUrl,
            apiKey = raw.apiKey.trim(),
            model = raw.model.trim().ifEmpty { defaultModelFor(type) },
            relayToken = raw.effectiveRelayToken
        )
    }

    fun hasApiKey(type: ServiceProfileType): Boolean = resolveProfile(type).hasApiKey

    internal fun buildPostRequest(
        path: String,
        bodyJson: JSONObject,
        profile: ServiceProfile
    ): Request {
        return requestBuilder(profile, path, includeEmptyKey = true)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    internal fun buildListModelsRequest(profile: ServiceProfile): Request =
        requestBuilder(profile, GEMINI_API_PATH_PREFIX, includeEmptyKey = false).get().build()

    private fun requestBuilder(profile: ServiceProfile, path: String, includeEmptyKey: Boolean): Request.Builder {
        val key = profile.apiKey.trim()
        val token = profile.effectiveRelayToken
        require(isValidCredential(key) && isValidCredential(token.orEmpty())) { INVALID_CREDENTIAL_MESSAGE }
        val builder = try {
            Request.Builder().url(resolveGeminiEndpointUrl(profile.baseUrl, path))
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("请求地址无效，请检查中转地址和模型配置。")
        }
        if (key.isNotEmpty() || includeEmptyKey) builder.addHeader("x-goog-api-key", key)
        if (token != null) builder.addHeader(RELAY_TOKEN_HEADER, token)
        return builder
    }

    /**
     * Lightweight connection check (`GET {baseUrl}/v1beta/models`) for T59.
     * Supports relay-only probe when `apiKey` is blank but custom `baseUrl` and `relayToken` are configured.
     * Does not consume generation tokens, does not count toward T45 monthly cost cap,
     * and never mutates saved profiles.
     */
    suspend fun testConnection(profile: ServiceProfile): Result<ConnectionTestResult> {
        val cleanedKey = profile.apiKey.trim()
        val isRelayOnlyProbe = cleanedKey.isBlank() && profile.hasCustomRelayConfig
        if (cleanedKey.isBlank() && !isRelayOnlyProbe) {
            return Result.failure(IllegalArgumentException("API Key 不能为空"))
        }
        val effectiveProfile = profile.copy(apiKey = cleanedKey)
        val request = try {
            buildListModelsRequest(effectiveProfile)
        } catch (e: IllegalArgumentException) {
            return Result.failure(e)
        }
        val startMs = System.currentTimeMillis()
        return try {
            withTimeout(15_000L) {
                withContext(Dispatchers.IO) {
                    val call = httpClient.newCall(request)
                    try {
                        call.execute().use { response ->
                            val latencyMs = System.currentTimeMillis() - startMs
                            if (isRelayOnlyProbe) {
                                if (response.code == 401) {
                                    Result.failure(
                                        DirectGeminiHttpException(
                                            statusCode = response.code,
                                            message = RELAY_TOKEN_INVALID_MESSAGE
                                        )
                                    )
                                } else {
                                    Result.success(
                                        ConnectionTestResult(
                                            latencyMs = latencyMs,
                                            isRelayOnly = true,
                                            message = RELAY_ONLY_CONNECTION_SUCCESS_MESSAGE
                                        )
                                    )
                                }
                            } else if (response.code == 200) {
                                Result.success(
                                    ConnectionTestResult(
                                        latencyMs = latencyMs,
                                        isRelayOnly = false,
                                        message = null
                                    )
                                )
                            } else {
                                Result.failure(
                                    DirectGeminiHttpException(
                                        statusCode = response.code,
                                        message = buildConnectionTestHttpErrorMessage(response.code)
                                    )
                                )
                            }
                        }
                    } catch (e: CancellationException) {
                        call.cancel()
                        throw e
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(IOException(CONNECTION_TEST_NETWORK_ERROR_MESSAGE, e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(IOException(CONNECTION_TEST_NETWORK_ERROR_MESSAGE, e))
        } catch (e: Exception) {
            Result.failure(IOException(CONNECTION_TEST_NETWORK_ERROR_MESSAGE, e))
        }
    }

    suspend fun testProfileConnection(profileType: ServiceProfileType): Result<ConnectionTestResult> =
        testConnection(resolveProfile(profileType))

    suspend fun verifyApiKey(
        apiKey: String? = null,
        profileType: ServiceProfileType = ServiceProfileType.TEXT
    ): Result<ConnectionTestResult> {
        val baseProfile = resolveProfile(profileType)
        val cleaned = apiKey?.trim()?.ifBlank { null } ?: baseProfile.apiKey.trim()
        return testConnection(baseProfile.copy(apiKey = cleaned))
    }

    suspend fun generateStructuredAudioJson(
        timeoutMs: Long,
        systemInstruction: String,
        audioWavBytes: ByteArray,
        userPromptText: String,
        responseSchemaJson: JSONObject,
        thinkingLevel: String = "LOW"
    ): RestTextResult {
        val profile = resolveProfile(ServiceProfileType.TEXT)
        if (!profile.hasApiKey) {
            throw IllegalStateException("未配置文本模型 API Key")
        }
        val encodedAudio = Base64.encodeToString(audioWavBytes, Base64.NO_WRAP)

        val payload = JSONObject().apply {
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

        val responseJson = withTimeout(timeoutMs) {
            executePost(profile = profile, bodyJson = payload)
        }

        val text = extractTextFromResponse(responseJson)
        val tokens = extractTokenCounts(responseJson.optJSONObject("usageMetadata"))
        return RestTextResult(
            text = text,
            modelName = profile.model,
            tokens = tokens
        )
    }

    suspend fun generateStructuredTextJson(
        timeoutMs: Long,
        systemInstruction: String,
        userPromptText: String,
        responseSchemaJson: JSONObject,
        maxOutputTokens: Int = 512,
        thinkingLevel: String = "MINIMAL"
    ): RestTextResult {
        val profile = resolveProfile(ServiceProfileType.TEXT)
        if (!profile.hasApiKey) {
            throw IllegalStateException("未配置文本模型 API Key")
        }
        val payload = JSONObject().apply {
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

        val responseJson = withTimeout(timeoutMs) {
            executePost(profile = profile, bodyJson = payload)
        }

        val text = extractTextFromResponse(responseJson)
        val tokens = extractTokenCounts(responseJson.optJSONObject("usageMetadata"))
        return RestTextResult(
            text = text,
            modelName = profile.model,
            tokens = tokens
        )
    }

    suspend fun synthesizeSpeechAudio(
        timeoutMs: Long,
        promptText: String,
        voiceName: String = "Kore",
        onAudioChunk: (suspend (ByteArray, String) -> Unit)? = null
    ): RestAudioResult {
        val profile = resolveProfile(ServiceProfileType.TTS)
        if (!profile.hasApiKey) {
            throw IllegalStateException("未配置朗读 TTS API Key")
        }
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
                val request = buildPostRequest(
                    path = "$GEMINI_API_PATH_PREFIX/${profile.model}:streamGenerateContent?alt=sse",
                    bodyJson = payload,
                    profile = profile
                )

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
                            val friendly = buildHttpErrorMessage(
                                statusCode = response.code,
                                errorDetail = errorDetail,
                                isUsingRelay = profile.hasCustomBaseUrl
                            )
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
                    modelName = profile.model,
                    tokens = extractTokenCounts(lastUsage)
                )
            }
        }
    }

    private suspend fun executePost(
        profile: ServiceProfile,
        bodyJson: JSONObject
    ): JSONObject = withContext(Dispatchers.IO) {
        val request = buildPostRequest(
            path = "$GEMINI_API_PATH_PREFIX/${profile.model}:generateContent",
            bodyJson = bodyJson,
            profile = profile
        )

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errorDetail = try {
                    JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
                } catch (_: Exception) {
                    rawBody.take(200)
                }
                val friendly = buildHttpErrorMessage(
                    statusCode = response.code,
                    errorDetail = errorDetail,
                    isUsingRelay = profile.hasCustomBaseUrl
                )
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

        fun wordPronunciationSchemaJson(): JSONObject = JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject().apply {
                    put("heardText", JSONObject().put("type", "STRING"))
                    put("score", JSONObject().put("type", "INTEGER"))
                    put("expectedIpa", JSONObject().put("type", "STRING"))
                    put(
                        "rating",
                        JSONObject().apply {
                            put("type", "STRING")
                            put("enum", JSONArray(listOf("GOOD", "FAIR", "NEEDS_WORK")))
                        }
                    )
                    put("tipZh", JSONObject().put("type", "STRING"))
                }
            )
            put(
                "required",
                JSONArray(listOf("heardText", "score", "expectedIpa", "rating", "tipZh"))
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
