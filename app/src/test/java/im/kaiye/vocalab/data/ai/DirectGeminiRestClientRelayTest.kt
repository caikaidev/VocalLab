package im.kaiye.vocalab.data.ai

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import im.kaiye.vocalab.core.DEFAULT_TEXT_MODEL
import im.kaiye.vocalab.core.OFFICIAL_GEMINI_API_ORIGIN
import im.kaiye.vocalab.core.ServiceProfile
import im.kaiye.vocalab.core.ServiceProfileStore
import im.kaiye.vocalab.core.ServiceProfileType
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DirectGeminiRestClientRelayTest {

    @Test
    fun `save and reopened legacy profile reject malformed headers without sending the request`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_legacy_probe_headers", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = ServiceProfileStore(prefs)
        val base = "https://relay.invalid"
        val good = "synthetic-credential-for-settings"
        store.saveTextProfile(base, good, "", "synthetic-token")
        val http = OkHttpClient.Builder().addInterceptor { error("Unexpected network request") }.build()
        for (bad in listOf("synthetic\nvalue", "synthetic\u200Bvalue", "synthetic密钥")) {
            val rejected = store.saveTextProfile(base, bad, "", null)
            assertTrue(rejected is im.kaiye.vocalab.core.RelayBaseUrlValidation.Invalid)
            assertEquals(good, store.resolveProfile(ServiceProfileType.TEXT).apiKey)
            for (field in listOf(im.kaiye.vocalab.core.KEY_TEXT_API_KEY, im.kaiye.vocalab.core.KEY_TEXT_RELAY_TOKEN)) {
                prefs.edit().putString(im.kaiye.vocalab.core.KEY_TEXT_API_KEY, good)
                    .putString(im.kaiye.vocalab.core.KEY_TEXT_RELAY_TOKEN, "synthetic-token")
                    .putString(field, bad).commit()
                val reopened = ServiceProfileStore(prefs)
                val client = DirectGeminiRestClient(profileProvider = reopened::resolveProfile, httpClientOverride = http)
                val productionCalls: List<suspend () -> Unit> = listOf(
                    { client.generateStructuredAudioJson(5_000L, "score", byteArrayOf(1, 2), "evaluate", JSONObject()); Unit },
                    { client.synthesizeSpeechAudio(timeoutMs = 5_000L, promptText = "Hello"); Unit }
                )
                for (call in productionCalls) {
                    try {
                        call()
                        fail("Expected the saved credential to be rejected before transport")
                    } catch (error: IllegalArgumentException) {
                        assertEquals(im.kaiye.vocalab.core.INVALID_CREDENTIAL_MESSAGE, error.message)
                        // Coroutines may copy the exception when restoring a caller's stack.
                        // Every retained cause must still be the sanitized application error.
                        generateSequence(error.cause) { it.cause }.forEach { cause ->
                            assertEquals(IllegalArgumentException::class.java, cause.javaClass)
                            assertEquals(im.kaiye.vocalab.core.INVALID_CREDENTIAL_MESSAGE, cause.message)
                        }
                    }
                }
                assertEquals(bad, prefs.getString(field, null))
                val failure = client.verifyApiKey().exceptionOrNull()
                assertEquals(im.kaiye.vocalab.core.INVALID_CREDENTIAL_MESSAGE, failure?.message)
                assertNull(failure?.cause)
                for (type in ServiceProfileType.entries) {
                    val result = client.testProfileConnection(type)
                    assertEquals(im.kaiye.vocalab.core.INVALID_CREDENTIAL_MESSAGE, result.exceptionOrNull()?.message)
                }
            }
        }
        val editable = ServiceProfileStore(prefs)
        editable.saveTextProfile(base, good, "", null)
        val corrected = ServiceProfileStore(prefs).resolveProfile(ServiceProfileType.TEXT)
        assertEquals(good, corrected.apiKey)
        assertNull(corrected.effectiveRelayToken)
    }

    @Test
    fun `resolveGeminiEndpointUrl handles empty, trailing slash, and normal baseUrl`() {
        val generatePath = "$GEMINI_API_PATH_PREFIX/gemini-2.5-flash:generateContent"
        val ttsPath = "$GEMINI_API_PATH_PREFIX/gemini-2.5-flash-preview-tts:streamGenerateContent?alt=sse"

        // Empty / null / blank -> official endpoint
        assertEquals(
            "$OFFICIAL_GEMINI_API_ORIGIN$generatePath",
            resolveGeminiEndpointUrl(null, generatePath)
        )
        assertEquals(
            "$OFFICIAL_GEMINI_API_ORIGIN$generatePath",
            resolveGeminiEndpointUrl("", generatePath)
        )
        assertEquals(
            "$OFFICIAL_GEMINI_API_ORIGIN$ttsPath",
            resolveGeminiEndpointUrl("   ", ttsPath)
        )

        // Trailing slash(es) stripped without double slash
        assertEquals(
            "https://my-worker.workers.dev$generatePath",
            resolveGeminiEndpointUrl("https://my-worker.workers.dev/", generatePath)
        )
        assertEquals(
            "https://my-worker.workers.dev$ttsPath",
            resolveGeminiEndpointUrl("https://my-worker.workers.dev///", ttsPath)
        )

        // Normal baseUrl
        assertEquals(
            "https://my-worker.workers.dev$generatePath",
            resolveGeminiEndpointUrl("https://my-worker.workers.dev", generatePath)
        )
        assertEquals(
            "https://my-worker.workers.dev/proxy$generatePath",
            resolveGeminiEndpointUrl("https://my-worker.workers.dev/proxy/", generatePath)
        )
    }

    @Test
    fun `buildPostRequest injects x-relay-token only when relayToken is non-empty and keeps api key header`() {
        val client = DirectGeminiRestClient()
        val body = JSONObject().put("contents", "test")
        val path = "$GEMINI_API_PATH_PREFIX/gemini-2.5-flash:generateContent"

        val withToken = client.buildPostRequest(
            path = path,
            bodyJson = body,
            profile = ServiceProfile(
                baseUrl = "https://relay.example.workers.dev/",
                apiKey = "AIzaTestKey123",
                model = "gemini-2.5-flash",
                relayToken = "my-secret-token"
            )
        )
        assertEquals("https://relay.example.workers.dev$path", withToken.url.toString())
        assertEquals("AIzaTestKey123", withToken.header("x-goog-api-key"))
        assertEquals("my-secret-token", withToken.header(RELAY_TOKEN_HEADER))

        val withoutToken = client.buildPostRequest(
            path = path,
            bodyJson = body,
            profile = ServiceProfile(
                baseUrl = "https://relay.example.workers.dev",
                apiKey = "AIzaTestKey123",
                model = "gemini-2.5-flash",
                relayToken = "   "
            )
        )
        assertEquals("https://relay.example.workers.dev$path", withoutToken.url.toString())
        assertEquals("AIzaTestKey123", withoutToken.header("x-goog-api-key"))
        assertNull(withoutToken.header(RELAY_TOKEN_HEADER))
    }

    @Test
    fun `directClient selects TEXT profile and model for text calls and TTS profile and model for Gemini TTS`() = runBlocking {
        val capturedRequests = mutableListOf<Request>()
        val encodedAudio = Base64.encodeToString(byteArrayOf(1, 2, 3, 4), Base64.NO_WRAP)

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                capturedRequests.add(req)
                val body = if (req.url.toString().contains("streamGenerateContent")) {
                    """data: {"candidates":[{"content":{"parts":[{"inlineData":{"mimeType":"audio/L16;codec=pcm;rate=24000","data":"$encodedAudio"}}]}}]}"""
                } else {
                    """{"candidates":[{"content":{"parts":[{"text":"{\"ok\":true}"}]}}]}"""
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val textProfile = ServiceProfile(
            baseUrl = "https://text-relay.workers.dev",
            apiKey = "AIzaSyTextProfileKey123456",
            model = "custom-text-model-v1",
            relayToken = "tok-text"
        )
        val ttsProfile = ServiceProfile(
            baseUrl = "https://tts-relay.workers.dev",
            apiKey = "AIzaSyTtsProfileKey654321",
            model = "custom-tts-model-v2",
            relayToken = "tok-tts"
        )

        val restClient = DirectGeminiRestClient(
            profileProvider = { type ->
                when (type) {
                    ServiceProfileType.TEXT -> textProfile
                    ServiceProfileType.TTS -> ttsProfile
                }
            },
            httpClientOverride = mockClient
        )

        // 1. Audio scoring / dialogue turn -> TEXT profile
        val audioTextResult = restClient.generateStructuredAudioJson(
            timeoutMs = 5_000L,
            systemInstruction = "score",
            audioWavBytes = byteArrayOf(9, 8, 7),
            userPromptText = "evaluate",
            responseSchemaJson = DirectGeminiRestClient.pronunciationSchemaJson()
        )
        assertEquals("custom-text-model-v1", audioTextResult.modelName)
        assertEquals(
            "https://text-relay.workers.dev/v1beta/models/custom-text-model-v1:generateContent",
            capturedRequests[0].url.toString()
        )
        assertEquals("AIzaSyTextProfileKey123456", capturedRequests[0].header("x-goog-api-key"))
        assertEquals("tok-text", capturedRequests[0].header(RELAY_TOKEN_HEADER))

        // 2. Word lookup / dialogue opening -> TEXT profile
        val lookupResult = restClient.generateStructuredTextJson(
            timeoutMs = 5_000L,
            systemInstruction = "lookup",
            userPromptText = "define",
            responseSchemaJson = DirectGeminiRestClient.wordLookupSchemaJson()
        )
        assertEquals("custom-text-model-v1", lookupResult.modelName)
        assertEquals(
            "https://text-relay.workers.dev/v1beta/models/custom-text-model-v1:generateContent",
            capturedRequests[1].url.toString()
        )
        assertEquals("AIzaSyTextProfileKey123456", capturedRequests[1].header("x-goog-api-key"))
        assertEquals("tok-text", capturedRequests[1].header(RELAY_TOKEN_HEADER))

        // 3. Gemini TTS -> TTS profile
        val ttsResult = restClient.synthesizeSpeechAudio(
            timeoutMs = 5_000L,
            promptText = "Read aloud: hello"
        )
        assertEquals("custom-tts-model-v2", ttsResult.modelName)
        assertEquals(
            "https://tts-relay.workers.dev/v1beta/models/custom-tts-model-v2:streamGenerateContent?alt=sse",
            capturedRequests[2].url.toString()
        )
        assertEquals("AIzaSyTtsProfileKey654321", capturedRequests[2].header("x-goog-api-key"))
        assertEquals("tok-tts", capturedRequests[2].header(RELAY_TOKEN_HEADER))
    }

    @Test
    fun `relay 401 returns readable unauthorized message for generateContent and TTS requests`() = runBlocking {
        var capturedRequest: Request? = null
        val mock401Client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                capturedRequest = chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(401)
                    .message("Unauthorized")
                    .body("invalid relay token".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_direct_rest_linked_401", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = ServiceProfileStore(prefs = prefs)
        store.saveTextProfile(
            rawBaseUrl = "https://cf-relay.workers.dev/",
            rawApiKey = "AIzaSyTestKey1234567890",
            rawModel = "",
            rawRelayToken = "wrong-token"
        )
        store.saveTtsLinkedModel("gemini-3.8-flash-lite-tts")

        val restClient = DirectGeminiRestClient(
            profileProvider = { type -> store.resolveProfile(type) },
            httpClientOverride = mock401Client
        )

        // 1. Lightweight GET /v1beta/models path (verifyApiKey aligns with T59)
        val verifyResult = restClient.verifyApiKey()
        assertTrue(verifyResult.isFailure)
        val verifyErr = verifyResult.exceptionOrNull()
        assertTrue(verifyErr is DirectGeminiHttpException)
        assertEquals(401, (verifyErr as DirectGeminiHttpException).statusCode)
        assertEquals("Key 或中转令牌无效", verifyErr.message)
        assertEquals(
            "https://cf-relay.workers.dev$GEMINI_API_PATH_PREFIX",
            capturedRequest?.url?.toString()
        )
        assertEquals("GET", capturedRequest?.method)
        assertEquals("wrong-token", capturedRequest?.header(RELAY_TOKEN_HEADER))
        assertEquals("AIzaSyTestKey1234567890", capturedRequest?.header("x-goog-api-key"))

        // 2. TTS streamGenerateContent path (linked to TEXT baseUrl/key/token, using TTS model)
        try {
            restClient.synthesizeSpeechAudio(
                timeoutMs = 5_000L,
                promptText = "Hello world"
            )
            fail("Expected DirectGeminiHttpException(401) for TTS")
        } catch (e: DirectGeminiHttpException) {
            assertEquals(401, e.statusCode)
            assertTrue(
                "Expected readable relay 401 message for TTS, got: ${e.message}",
                e.message.contains("中转令牌不正确或中转未授权")
            )
        }
        assertEquals(
            "https://cf-relay.workers.dev/v1beta/models/gemini-3.8-flash-lite-tts:streamGenerateContent?alt=sse",
            capturedRequest?.url?.toString()
        )
        assertEquals("wrong-token", capturedRequest?.header(RELAY_TOKEN_HEADER))
        assertEquals("AIzaSyTestKey1234567890", capturedRequest?.header("x-goog-api-key"))
    }

    @Test
    fun `official endpoint 401 keeps api key unauthorized message`() {
        val message = buildHttpErrorMessage(
            statusCode = 401,
            errorDetail = "API key not valid",
            isUsingRelay = false
        )
        assertTrue(message.contains("AI Studio API Key 无效或未授权"))
    }

    @Test
    fun `testProfileConnection maps 200, 401, 403, 404 and IO error to T59 messages and respects linked TTS`() = runBlocking {
        val capturedRequests = mutableListOf<Request>()
        var nextStatusCode = 200
        var throwIo = false

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                capturedRequests.add(req)
                if (throwIo) {
                    throw java.io.IOException("simulated network unreachable")
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(nextStatusCode)
                    .message("status-$nextStatusCode")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_t59_connection_check", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = ServiceProfileStore(prefs = prefs)
        store.saveTextProfile(
            rawBaseUrl = "https://relay-t59.workers.dev/",
            rawApiKey = "AIzaSyTextKeyT59",
            rawModel = "gemini-3.5-flash-lite",
            rawRelayToken = "relay-tok-59"
        )
        store.setLinkTtsToText(true)

        val restClient = DirectGeminiRestClient(
            profileProvider = { type -> store.resolveProfile(type) },
            httpClientOverride = mockClient
        )

        // 200 on linked TTS resolves TEXT baseUrl/key/token
        nextStatusCode = 200
        val okRes = restClient.testProfileConnection(ServiceProfileType.TTS)
        assertTrue(okRes.isSuccess)
        assertEquals(false, okRes.getOrNull()?.isRelayOnly)
        assertNull(okRes.getOrNull()?.message)
        assertEquals("GET", capturedRequests.last().method)
        assertEquals("https://relay-t59.workers.dev/v1beta/models", capturedRequests.last().url.toString())
        assertEquals("AIzaSyTextKeyT59", capturedRequests.last().header("x-goog-api-key"))
        assertEquals("relay-tok-59", capturedRequests.last().header(RELAY_TOKEN_HEADER))

        // 403 -> Key 或中转令牌无效
        nextStatusCode = 403
        val err403 = restClient.testProfileConnection(ServiceProfileType.TEXT)
        assertTrue(err403.isFailure)
        assertEquals("Key 或中转令牌无效", err403.exceptionOrNull()?.message)

        // 404 -> 地址不对
        nextStatusCode = 404
        val err404 = restClient.testProfileConnection(ServiceProfileType.TEXT)
        assertTrue(err404.isFailure)
        assertEquals("地址不对", err404.exceptionOrNull()?.message)

        // IOException -> 网络不通或地址不可达
        throwIo = true
        val errNet = restClient.testProfileConnection(ServiceProfileType.TEXT)
        assertTrue(errNet.isFailure)
        assertEquals("网络不通或地址不可达", errNet.exceptionOrNull()?.message)

        // Saved profile remains completely unchanged after failures
        assertEquals("https://relay-t59.workers.dev", store.currentConfig().text.baseUrl)
        assertEquals("AIzaSyTextKeyT59", store.currentConfig().text.apiKey)
        assertEquals("relay-tok-59", store.currentConfig().text.relayToken)
    }

    @Test
    fun `testConnection relay-only branch sends x-relay-token without api key and maps 401, other HTTP codes, and IO errors`() = runBlocking {
        val capturedRequests = mutableListOf<Request>()
        var nextStatusCode = 400
        var throwIo = false

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                capturedRequests.add(req)
                if (throwIo) {
                    throw java.io.IOException("simulated timeout")
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(nextStatusCode)
                    .message("status-$nextStatusCode")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val relayOnlyProfile = ServiceProfile(
            baseUrl = "https://cf-relay-only.workers.dev/",
            apiKey = "",
            model = DEFAULT_TEXT_MODEL,
            relayToken = "relay-secret-token"
        )
        val restClient = DirectGeminiRestClient(
            profileProvider = { relayOnlyProfile },
            httpClientOverride = mockClient
        )

        // 401 -> 令牌无效（失败）
        nextStatusCode = 401
        val err401 = restClient.testConnection(relayOnlyProfile)
        assertTrue(err401.isFailure)
        val ex401 = err401.exceptionOrNull()
        assertTrue(ex401 is DirectGeminiHttpException)
        assertEquals(401, (ex401 as DirectGeminiHttpException).statusCode)
        assertEquals(RELAY_TOKEN_INVALID_MESSAGE, ex401.message)
        assertEquals("GET", capturedRequests.last().method)
        assertEquals("https://cf-relay-only.workers.dev/v1beta/models", capturedRequests.last().url.toString())
        assertNull(capturedRequests.last().header("x-goog-api-key"))
        assertEquals("relay-secret-token", capturedRequests.last().header(RELAY_TOKEN_HEADER))

        // 200 / 400 / 404 -> 中转可达且令牌有效（成功，带提示文案）
        for (status in listOf(200, 400, 404)) {
            nextStatusCode = status
            val okRes = restClient.testConnection(relayOnlyProfile)
            assertTrue("Expected success for relay-only HTTP $status", okRes.isSuccess)
            val data = okRes.getOrNull()
            assertEquals(true, data?.isRelayOnly)
            assertEquals(RELAY_ONLY_CONNECTION_SUCCESS_MESSAGE, data?.message)
            assertNull(capturedRequests.last().header("x-goog-api-key"))
            assertEquals("relay-secret-token", capturedRequests.last().header(RELAY_TOKEN_HEADER))
        }

        // verifyApiKey(null) with relay-only profile also routes through relay-only probe
        nextStatusCode = 400
        val verifyRelayOnly = restClient.verifyApiKey(apiKey = null)
        assertTrue(verifyRelayOnly.isSuccess)
        assertEquals(true, verifyRelayOnly.getOrNull()?.isRelayOnly)
        assertEquals(RELAY_ONLY_CONNECTION_SUCCESS_MESSAGE, verifyRelayOnly.getOrNull()?.message)
        assertNull(capturedRequests.last().header("x-goog-api-key"))

        // IOException -> 网络不通
        throwIo = true
        val errIo = restClient.testConnection(relayOnlyProfile)
        assertTrue(errIo.isFailure)
        assertEquals(CONNECTION_TEST_NETWORK_ERROR_MESSAGE, errIo.exceptionOrNull()?.message)
    }

    @Test
    fun `testConnection rejects blank apiKey when custom relay config is missing or incomplete`() = runBlocking {
        var requestCount = 0
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requestCount++
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val restClient = DirectGeminiRestClient(httpClientOverride = mockClient)

        val invalidProfiles = listOf(
            // Both empty
            ServiceProfile(baseUrl = "", apiKey = "", relayToken = null),
            // Official endpoint with token but no key
            ServiceProfile(baseUrl = OFFICIAL_GEMINI_API_ORIGIN, apiKey = "   ", relayToken = "tok"),
            // Custom baseUrl without relayToken and no key
            ServiceProfile(baseUrl = "https://cf-relay-only.workers.dev", apiKey = "", relayToken = "   ")
        )

        for (profile in invalidProfiles) {
            val res = restClient.testConnection(profile)
            assertTrue(res.isFailure)
            assertTrue(res.exceptionOrNull() is IllegalArgumentException)
            assertEquals("API Key 不能为空", res.exceptionOrNull()?.message)
        }
        assertEquals(0, requestCount)
    }
}
