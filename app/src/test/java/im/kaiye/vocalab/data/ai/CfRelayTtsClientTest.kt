package im.kaiye.vocalab.data.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import im.kaiye.vocalab.core.OFFICIAL_GEMINI_API_ORIGIN
import im.kaiye.vocalab.core.ServiceProfile
import im.kaiye.vocalab.core.ServiceProfileStore
import im.kaiye.vocalab.core.ServiceProfileType
import im.kaiye.vocalab.data.model.AccentType
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CfRelayTtsClientTest {

    @Test
    fun `resolveCfRelayTtsUrl strips trailing slashes and appends tts path`() {
        assertEquals(
            "https://my-worker.workers.dev/tts",
            resolveCfRelayTtsUrl("https://my-worker.workers.dev")
        )
        assertEquals(
            "https://my-worker.workers.dev/tts",
            resolveCfRelayTtsUrl("https://my-worker.workers.dev/")
        )
        assertEquals(
            "https://my-worker.workers.dev/tts",
            resolveCfRelayTtsUrl("  https://my-worker.workers.dev///  ")
        )
        assertEquals(
            "https://my-worker.workers.dev/proxy/tts",
            resolveCfRelayTtsUrl("https://my-worker.workers.dev/proxy/")
        )
    }

    @Test
    fun `resolveCfRelayTtsUrl throws readable configuration error when baseUrl is empty, blank, or official origin`() {
        for (raw in listOf(null, "", "   ", "///", OFFICIAL_GEMINI_API_ORIGIN, "$OFFICIAL_GEMINI_API_ORIGIN/")) {
            try {
                resolveCfRelayTtsUrl(raw)
                fail("Expected CfRelayTtsException for baseUrl='$raw'")
            } catch (e: CfRelayTtsException) {
                assertEquals(CF_RELAY_MISSING_BASE_URL_MESSAGE, e.message)
                assertTrue(e.isConfigurationError)
                assertNull(e.statusCode)
            }
        }
    }

    @Test
    fun `buildTtsRequest constructs POST url, JSON text body, and optional x-relay-token header`() {
        val client = CfRelayTtsClient()

        val withToken = client.buildTtsRequest(
            text = "Hello from CF Worker.",
            ttsProfile = ServiceProfile(
                baseUrl = "https://relay.example.workers.dev/",
                relayToken = "  cf-secret-123  "
            )
        )
        assertEquals("POST", withToken.method)
        assertEquals("https://relay.example.workers.dev/tts", withToken.url.toString())
        assertEquals("cf-secret-123", withToken.header(RELAY_TOKEN_HEADER))
        assertNull(withToken.header("x-goog-api-key"))

        val bodyBuffer = Buffer()
        withToken.body!!.writeTo(bodyBuffer)
        val parsedBody = JSONObject(bodyBuffer.readUtf8())
        assertEquals("Hello from CF Worker.", parsedBody.getString("text"))
        assertFalse(parsedBody.has("speaker"))

        val withoutToken = client.buildTtsRequest(
            text = "No token needed.",
            ttsProfile = ServiceProfile(
                baseUrl = "https://relay.example.workers.dev",
                relayToken = "   "
            )
        )
        assertEquals("POST", withoutToken.method)
        assertEquals("https://relay.example.workers.dev/tts", withoutToken.url.toString())
        assertNull(withoutToken.header(RELAY_TOKEN_HEADER))
    }

    @Test
    fun `buildTtsRequest includes speaker athena for UK accent and omits speaker for US accent`() {
        val client = CfRelayTtsClient()
        val profile = ServiceProfile(
            baseUrl = "https://relay.example.workers.dev/",
            relayToken = "cf-secret"
        )

        val ukRequest = client.buildTtsRequest(
            text = "Mind the gap.",
            accent = AccentType.UK,
            ttsProfile = profile
        )
        val ukBodyBuffer = Buffer()
        ukRequest.body!!.writeTo(ukBodyBuffer)
        val ukJson = JSONObject(ukBodyBuffer.readUtf8())
        assertEquals("Mind the gap.", ukJson.getString("text"))
        assertEquals(CF_RELAY_UK_SPEAKER, ukJson.getString("speaker"))

        val usRequest = client.buildTtsRequest(
            text = "Take it easy.",
            accent = AccentType.US,
            ttsProfile = profile
        )
        val usBodyBuffer = Buffer()
        usRequest.body!!.writeTo(usBodyBuffer)
        val usJson = JSONObject(usBodyBuffer.readUtf8())
        assertEquals("Take it easy.", usJson.getString("text"))
        assertFalse(usJson.has("speaker"))
    }

    @Test
    fun `synthesizeSpeech sends speaker athena for UK and omits speaker for US in HTTP request body`() = runTest {
        val capturedBodies = mutableListOf<JSONObject>()
        val mp3Bytes = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 5, 6)
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val buf = Buffer()
                req.body!!.writeTo(buf)
                capturedBodies.add(JSONObject(buf.readUtf8()))
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "audio/mpeg")
                    .body(mp3Bytes.toResponseBody("audio/mpeg".toMediaType()))
                    .build()
            }
            .build()

        val client = CfRelayTtsClient(
            ttsProfileProvider = {
                ServiceProfile(
                    baseUrl = "https://aura-tts.example.workers.dev",
                    relayToken = "tok-xyz"
                )
            },
            httpClientOverride = mockHttpClient
        )

        client.synthesizeSpeech("  British accent test.  ", AccentType.UK)
        client.synthesizeSpeech("  American accent test.  ", AccentType.US)

        assertEquals(2, capturedBodies.size)
        assertEquals("British accent test.", capturedBodies[0].getString("text"))
        assertEquals("athena", capturedBodies[0].getString("speaker"))
        assertEquals("American accent test.", capturedBodies[1].getString("text"))
        assertFalse(capturedBodies[1].has("speaker"))
    }

    @Test
    fun `synthesizeSpeech uses TEXT baseUrl and relayToken when linkTtsToText is enabled and switches to TTS profile when unlinked`() = runTest {
        val capturedRequests = mutableListOf<Request>()
        val mp3Bytes = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 5, 6)
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                capturedRequests.add(chain.request())
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "audio/mpeg")
                    .body(mp3Bytes.toResponseBody("audio/mpeg".toMediaType()))
                    .build()
            }
            .build()

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_cf_tts_linked_profile", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = ServiceProfileStore(prefs = prefs)
        store.saveTextProfile(
            rawBaseUrl = "https://shared-text-relay.workers.dev/",
            rawApiKey = "AIzaSyTextKey1234567890",
            rawModel = "",
            rawRelayToken = "shared-token"
        )

        val client = CfRelayTtsClient(
            ttsProfileProvider = { store.resolveProfile(ServiceProfileType.TTS) },
            httpClientOverride = mockHttpClient
        )

        // Linked (default ON): uses TEXT baseUrl + /tts and TEXT relayToken
        client.synthesizeSpeech("Linked sentence.")
        assertEquals("https://shared-text-relay.workers.dev/tts", capturedRequests[0].url.toString())
        assertEquals("shared-token", capturedRequests[0].header(RELAY_TOKEN_HEADER))

        // Unlinked (OFF): uses independent TTS baseUrl + /tts and TTS relayToken
        store.setLinkTtsToText(false)
        store.saveTtsProfile(
            rawBaseUrl = "https://dedicated-tts.workers.dev/",
            rawApiKey = "",
            rawModel = "",
            rawRelayToken = "tts-token"
        )
        client.synthesizeSpeech("Unlinked sentence.")
        assertEquals("https://dedicated-tts.workers.dev/tts", capturedRequests[1].url.toString())
        assertEquals("tts-token", capturedRequests[1].header(RELAY_TOKEN_HEADER))
    }

    @Test
    fun `synthesizeSpeech throws readable error without HTTP call when baseUrl is empty`() = runTest {
        var httpCalls = 0
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                httpCalls += 1
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(byteArrayOf(1, 2, 3).toResponseBody("audio/mpeg".toMediaType()))
                    .build()
            }
            .build()

        val client = CfRelayTtsClient(
            ttsProfileProvider = { ServiceProfile(baseUrl = "", relayToken = "ignored-token") },
            httpClientOverride = mockHttpClient
        )

        try {
            client.synthesizeSpeech("Hello world.")
            fail("Expected CfRelayTtsException when baseUrl is empty")
        } catch (e: CfRelayTtsException) {
            assertEquals(CF_RELAY_MISSING_BASE_URL_MESSAGE, e.message)
            assertTrue(e.isConfigurationError)
            assertEquals(0, httpCalls)
        }
    }

    @Test
    fun `synthesizeSpeech returns mp3 and wav bytes with detected mimeType on HTTP 200`() = runTest {
        val capturedRequests = mutableListOf<Request>()
        val mp3Bytes = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 5, 6)
        val wavBytes = byteArrayOf('R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(), 1, 2)
        var returnWav = false

        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                capturedRequests.add(chain.request())
                val (bytes, contentType) = if (returnWav) {
                    wavBytes to "application/octet-stream"
                } else {
                    mp3Bytes to "audio/mpeg"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", contentType)
                    .body(bytes.toResponseBody(contentType.toMediaType()))
                    .build()
            }
            .build()

        val client = CfRelayTtsClient(
            ttsProfileProvider = {
                ServiceProfile(
                    baseUrl = "https://aura-tts.example.workers.dev/",
                    relayToken = "tok-xyz"
                )
            },
            httpClientOverride = mockHttpClient
        )

        val mp3Result = client.synthesizeSpeech("First sentence.")
        assertArrayEquals(mp3Bytes, mp3Result.audioBytes)
        assertEquals("audio/mpeg", mp3Result.mimeType)

        returnWav = true
        val wavResult = client.synthesizeSpeech("Second sentence.")
        assertArrayEquals(wavBytes, wavResult.audioBytes)
        assertEquals("audio/wav", wavResult.mimeType)

        assertEquals(2, capturedRequests.size)
        assertEquals("https://aura-tts.example.workers.dev/tts", capturedRequests[0].url.toString())
        assertEquals("tok-xyz", capturedRequests[0].header(RELAY_TOKEN_HEADER))
    }

    @Test
    fun `synthesizeSpeech includes status code and body summary when Worker returns non-200`() = runTest {
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(502)
                    .message("Bad Gateway")
                    .body("Workers AI Aura error:\n  rate limit exceeded".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val client = CfRelayTtsClient(
            ttsProfileProvider = {
                ServiceProfile(
                    baseUrl = "https://aura-tts.example.workers.dev",
                    relayToken = null
                )
            },
            httpClientOverride = mockHttpClient
        )

        try {
            client.synthesizeSpeech("Test failure.")
            fail("Expected CfRelayTtsException on HTTP 502")
        } catch (e: CfRelayTtsException) {
            assertEquals(502, e.statusCode)
            assertFalse(e.isConfigurationError)
            assertTrue("Expected status code in message: ${e.message}", e.message.contains("502"))
            assertTrue(
                "Expected body summary in message: ${e.message}",
                e.message.contains("Workers AI Aura error: rate limit exceeded")
            )
        }
    }
}
