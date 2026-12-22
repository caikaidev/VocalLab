package im.kaiye.vocalab.data.ai

import im.kaiye.vocalab.core.OFFICIAL_GEMINI_API_ORIGIN
import im.kaiye.vocalab.core.ServiceProfile
import im.kaiye.vocalab.core.ServiceProfileType
import im.kaiye.vocalab.core.defaultServiceProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

internal const val CF_RELAY_TRANSCRIBE_PATH = "/transcribe"
private const val CF_RELAY_TRANSCRIBE_TIMEOUT_MS = 30_000L
private const val CF_TRANSCRIBE_ERROR_SUMMARY_MAX_CHARS = 160
internal const val DEFAULT_CF_AUDIO_CONTENT_TYPE = "audio/wav"

data class CfTranscribeResult(
    val text: String,
    val model: String
)

class CfRelayTranscribeException(
    override val message: String,
    val statusCode: Int? = null,
    val isConfigurationError: Boolean = false
) : Exception(message)

internal fun resolveCfRelayTranscribeUrl(rawBaseUrl: String?): String {
    val normalized = rawBaseUrl?.trim()?.trimEnd('/').orEmpty()
    if (normalized.isEmpty() || normalized.equals(OFFICIAL_GEMINI_API_ORIGIN, ignoreCase = true)) {
        throw CfRelayTranscribeException(
            message = CF_RELAY_MISSING_BASE_URL_MESSAGE,
            isConfigurationError = true
        )
    }
    return "$normalized$CF_RELAY_TRANSCRIBE_PATH"
}

internal fun buildCfTranscribeHttpErrorMessage(statusCode: Int, rawBody: String?): String {
    return when (statusCode) {
        401 -> "CF 中转令牌无效或未授权 (401)，请检查设置页中转令牌"
        413 -> "录音文件过大 (413)，请缩短朗读时长后重试"
        502 -> "CF 识别服务暂时失败 (502)，请稍后再试"
        else -> {
            val compact = rawBody
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                .orEmpty()
            val summary = when {
                compact.isEmpty() -> ""
                compact.length > CF_TRANSCRIBE_ERROR_SUMMARY_MAX_CHARS ->
                    compact.take(CF_TRANSCRIBE_ERROR_SUMMARY_MAX_CHARS) + "…"
                else -> compact
            }
            if (summary.isNotEmpty()) {
                "CF 识别请求失败 ($statusCode)：$summary"
            } else {
                "CF 识别请求失败 ($statusCode)"
            }
        }
    }
}

internal fun parseCfTranscribeJson(rawBody: String): CfTranscribeResult {
    val trimmed = rawBody.trim()
    if (trimmed.isEmpty()) {
        throw CfRelayTranscribeException("CF 识别返回空响应")
    }
    val json = try {
        JSONObject(trimmed)
    } catch (e: Exception) {
        throw CfRelayTranscribeException("CF 识别返回格式异常，请检查中转服务")
    }
    val text = if (json.isNull("text")) "" else json.optString("text", "").trim()
    val model = if (json.isNull("model")) "" else json.optString("model", "").trim()
    if (text.isEmpty()) {
        throw CfRelayTranscribeException("未识别到有效语音内容，请靠近麦克风清晰朗读")
    }
    return CfTranscribeResult(
        text = text,
        model = model.ifBlank { "cf-whisper" }
    )
}

/**
 * HTTP speech-to-text client for the user's Cloudflare Worker (`/transcribe` backed by Workers AI Whisper).
 * Completely decoupled from Gemini API quota, T45 monthly cost cap, and usage logging.
 * Does not automatically retry failed requests.
 */
class CfRelayTranscribeClient(
    private val textProfileProvider: () -> ServiceProfile = { defaultServiceProfile(ServiceProfileType.TEXT) },
    private val httpClientOverride: OkHttpClient? = null
) {
    private val httpClient: OkHttpClient by lazy {
        httpClientOverride ?: OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    internal fun buildTranscribeRequest(
        audioBytes: ByteArray,
        contentType: String = DEFAULT_CF_AUDIO_CONTENT_TYPE,
        textProfile: ServiceProfile = textProfileProvider()
    ): Request {
        val url = resolveCfRelayTranscribeUrl(textProfile.baseUrl)
        val mediaType = contentType.trim().ifEmpty { DEFAULT_CF_AUDIO_CONTENT_TYPE }.toMediaType()
        val builder = Request.Builder()
            .url(url)
            .addHeader("Content-Type", mediaType.toString())
        val token = textProfile.effectiveRelayToken
        if (token != null) {
            builder.addHeader(RELAY_TOKEN_HEADER, token)
        }
        return builder
            .post(audioBytes.toRequestBody(mediaType))
            .build()
    }

    suspend fun transcribe(
        audioBytes: ByteArray,
        contentType: String = DEFAULT_CF_AUDIO_CONTENT_TYPE
    ): CfTranscribeResult {
        if (audioBytes.isEmpty()) {
            throw CfRelayTranscribeException("录音内容为空，请重新录制")
        }
        val request = buildTranscribeRequest(
            audioBytes = audioBytes,
            contentType = contentType
        )
        return withContext(Dispatchers.IO) {
            withTimeout(CF_RELAY_TRANSCRIBE_TIMEOUT_MS) {
                val call = httpClient.newCall(request)
                try {
                    call.execute().use { response ->
                        val responseText = runCatching { response.body?.string() }.getOrNull().orEmpty()
                        if (response.code != 200) {
                            throw CfRelayTranscribeException(
                                message = buildCfTranscribeHttpErrorMessage(response.code, responseText),
                                statusCode = response.code
                            )
                        }
                        parseCfTranscribeJson(responseText)
                    }
                } catch (e: TimeoutCancellationException) {
                    call.cancel()
                    throw CfRelayTranscribeException("CF 识别请求超时，请检查中转服务或网络")
                } catch (e: CancellationException) {
                    call.cancel()
                    throw e
                } catch (e: CfRelayTranscribeException) {
                    throw e
                } catch (e: IOException) {
                    throw CfRelayTranscribeException(
                        "CF 识别网络请求失败：${e.localizedMessage ?: "请检查中转地址与网络"}"
                    )
                }
            }
        }
    }
}
