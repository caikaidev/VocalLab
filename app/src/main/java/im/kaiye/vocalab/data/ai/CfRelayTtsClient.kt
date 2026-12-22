package im.kaiye.vocalab.data.ai

import im.kaiye.vocalab.core.OFFICIAL_GEMINI_API_ORIGIN
import im.kaiye.vocalab.core.ServiceProfile
import im.kaiye.vocalab.core.ServiceProfileType
import im.kaiye.vocalab.core.defaultServiceProfile
import im.kaiye.vocalab.data.model.AccentType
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
import java.util.Locale
import java.util.concurrent.TimeUnit

const val CF_RELAY_MISSING_BASE_URL_MESSAGE = "尚未填写中转地址，请到设置页填写"
internal const val CF_RELAY_TTS_PATH = "/tts"
internal const val CF_RELAY_UK_SPEAKER = "athena"
private const val CF_RELAY_TTS_TIMEOUT_MS = 30_000L
private const val CF_RELAY_ERROR_SUMMARY_MAX_CHARS = 180
private val CF_JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

data class CfRelayTtsAudio(
    val audioBytes: ByteArray,
    val mimeType: String
)

class CfRelayTtsException(
    override val message: String,
    val statusCode: Int? = null,
    val isConfigurationError: Boolean = false
) : Exception(message)

internal fun resolveCfRelayTtsUrl(rawBaseUrl: String?): String {
    val normalized = rawBaseUrl?.trim()?.trimEnd('/').orEmpty()
    if (normalized.isEmpty() || normalized.equals(OFFICIAL_GEMINI_API_ORIGIN, ignoreCase = true)) {
        throw CfRelayTtsException(
            message = CF_RELAY_MISSING_BASE_URL_MESSAGE,
            isConfigurationError = true
        )
    }
    return "$normalized$CF_RELAY_TTS_PATH"
}

internal fun buildCfRelayHttpErrorMessage(statusCode: Int, rawBody: String?): String {
    val compact = rawBody
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        .orEmpty()
    val summary = when {
        compact.isEmpty() -> ""
        compact.length > CF_RELAY_ERROR_SUMMARY_MAX_CHARS ->
            compact.take(CF_RELAY_ERROR_SUMMARY_MAX_CHARS) + "…"
        else -> compact
    }
    return if (summary.isNotEmpty()) {
        "CF 中转 TTS 请求失败 ($statusCode)：$summary"
    } else {
        "CF 中转 TTS 请求失败 ($statusCode)"
    }
}

internal fun detectCfRelayAudioMimeType(contentTypeHeader: String?, audioBytes: ByteArray): String {
    val cleanedHeader = contentTypeHeader
        ?.substringBefore(';')
        ?.trim()
        ?.lowercase(Locale.US)
        .orEmpty()
    if (cleanedHeader.startsWith("audio/")) {
        return cleanedHeader
    }
    if (audioBytes.size >= 4 &&
        audioBytes[0] == 'R'.code.toByte() &&
        audioBytes[1] == 'I'.code.toByte() &&
        audioBytes[2] == 'F'.code.toByte() &&
        audioBytes[3] == 'F'.code.toByte()
    ) {
        return "audio/wav"
    }
    return "audio/mpeg"
}

/**
 * HTTP TTS client for the user's own Cloudflare Worker (`/tts` backed by Workers AI Aura).
 * Completely decoupled from AI route mode (Firebase / Direct Gemini), T45 monthly cost cap,
 * and Gemini usage logging.
 */
class CfRelayTtsClient(
    private val ttsProfileProvider: () -> ServiceProfile = { defaultServiceProfile(ServiceProfileType.TTS) },
    private val httpClientOverride: OkHttpClient? = null
) {
    private val httpClient: OkHttpClient by lazy {
        httpClientOverride ?: OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    internal fun buildTtsRequest(
        text: String,
        accent: AccentType = AccentType.US,
        ttsProfile: ServiceProfile = ttsProfileProvider()
    ): Request {
        val url = resolveCfRelayTtsUrl(ttsProfile.baseUrl)
        val bodyJson = JSONObject().put("text", text)
        if (accent == AccentType.UK) {
            bodyJson.put("speaker", CF_RELAY_UK_SPEAKER)
        }
        val builder = Request.Builder()
            .url(url)
            .addHeader("Content-Type", "application/json")
        val token = ttsProfile.effectiveRelayToken
        if (token != null) {
            builder.addHeader(RELAY_TOKEN_HEADER, token)
        }
        return builder
            .post(bodyJson.toString().toRequestBody(CF_JSON_MEDIA_TYPE))
            .build()
    }

    suspend fun synthesizeSpeech(
        text: String,
        accent: AccentType = AccentType.US
    ): CfRelayTtsAudio {
        val cleanedText = text.trim()
        if (cleanedText.isEmpty()) {
            throw CfRelayTtsException("待合成文本为空")
        }
        val request = buildTtsRequest(cleanedText, accent = accent)
        return withContext(Dispatchers.IO) {
            withTimeout(CF_RELAY_TTS_TIMEOUT_MS) {
                val call = httpClient.newCall(request)
                try {
                    call.execute().use { response ->
                        if (response.code != 200) {
                            val errorText = runCatching { response.body?.string() }.getOrNull()
                            throw CfRelayTtsException(
                                message = buildCfRelayHttpErrorMessage(response.code, errorText),
                                statusCode = response.code
                            )
                        }
                        val bytes = response.body?.bytes() ?: ByteArray(0)
                        if (bytes.isEmpty()) {
                            throw CfRelayTtsException("CF 中转 TTS 返回空音频")
                        }
                        val mimeType = detectCfRelayAudioMimeType(
                            contentTypeHeader = response.header("Content-Type"),
                            audioBytes = bytes
                        )
                        CfRelayTtsAudio(
                            audioBytes = bytes,
                            mimeType = mimeType
                        )
                    }
                } catch (e: TimeoutCancellationException) {
                    call.cancel()
                    throw CfRelayTtsException("CF 中转 TTS 请求超时，请检查中转服务或网络")
                } catch (e: CancellationException) {
                    call.cancel()
                    throw e
                } catch (e: CfRelayTtsException) {
                    throw e
                } catch (e: IOException) {
                    throw CfRelayTtsException(
                        "CF 中转 TTS 网络请求失败：${e.localizedMessage ?: "请检查中转地址与网络"}"
                    )
                }
            }
        }
    }
}
