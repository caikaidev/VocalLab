package im.kaiye.vocalab.data.ai

import im.kaiye.vocalab.core.OFFICIAL_GEMINI_API_ORIGIN
import im.kaiye.vocalab.core.ServiceProfile
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
class CfRelayTranscribeClientTest {

    @Test
    fun `resolveCfRelayTranscribeUrl rejects empty or official Gemini origin and appends transcribe path`() {
        listOf(null, "", "   ", OFFICIAL_GEMINI_API_ORIGIN, "$OFFICIAL_GEMINI_API_ORIGIN/").forEach { raw ->
            try {
                resolveCfRelayTranscribeUrl(raw)
                fail("Expected CfRelayTranscribeException for rawBaseUrl=$raw")
            } catch (e: CfRelayTranscribeException) {
                assertTrue(e.isConfigurationError)
                assertEquals(CF_RELAY_MISSING_BASE_URL_MESSAGE, e.message)
            }
        }

        assertEquals(
            "https://my-worker.workers.dev/transcribe",
            resolveCfRelayTranscribeUrl("https://my-worker.workers.dev/")
        )
    }

    @Test
    fun `transcribe posts raw audio bytes with Content-Type and optional x-relay-token and parses 200 JSON`() = runTest {
        var capturedRequest: Request? = null
        var attemptCount = 0
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                attemptCount += 1
                capturedRequest = chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(
                        """{"text":"Hello world from whisper","model":"@cf/openai/whisper-large-v3-turbo"}"""
                            .toResponseBody("application/json".toMediaType())
                    )
                    .build()
            }
            .build()

        val client = CfRelayTranscribeClient(
            textProfileProvider = {
                ServiceProfile(
                    baseUrl = "https://cf-relay.workers.dev/",
                    relayToken = "secret-cf-token"
                )
            },
            httpClientOverride = mockClient
        )

        val result = client.transcribe(
            audioBytes = byteArrayOf(0x52, 0x49, 0x46, 0x46),
            contentType = DEFAULT_CF_AUDIO_CONTENT_TYPE
        )

        assertEquals(1, attemptCount)
        assertEquals("Hello world from whisper", result.text)
        assertEquals("@cf/openai/whisper-large-v3-turbo", result.model)
        assertEquals("https://cf-relay.workers.dev/transcribe", capturedRequest?.url?.toString())
        assertEquals("POST", capturedRequest?.method)
        assertEquals("secret-cf-token", capturedRequest?.header(RELAY_TOKEN_HEADER))
        assertTrue(capturedRequest?.header("Content-Type")?.startsWith("audio/wav") == true)
    }

    @Test
    fun `buildTranscribeRequest omits x-relay-token when blank`() {
        val client = CfRelayTranscribeClient()
        val req = client.buildTranscribeRequest(
            audioBytes = byteArrayOf(1, 2, 3),
            textProfile = ServiceProfile(baseUrl = "https://cf-relay.workers.dev", relayToken = "  ")
        )
        assertNull(req.header(RELAY_TOKEN_HEADER))
    }

    @Test
    fun `transcribe maps 401, 413, 502 to readable Chinese errors without auto retry`() = runTest {
        val cases = listOf(
            401 to "401",
            413 to "413",
            502 to "502"
        )
        for ((code, expectedSub) in cases) {
            var calls = 0
            val mockClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    calls += 1
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("err")
                        .body("error".toResponseBody("text/plain".toMediaType()))
                        .build()
                }
                .build()

            val client = CfRelayTranscribeClient(
                textProfileProvider = { ServiceProfile(baseUrl = "https://cf-relay.workers.dev") },
                httpClientOverride = mockClient
            )
            try {
                client.transcribe(byteArrayOf(1, 2, 3, 4))
                fail("Expected CfRelayTranscribeException for HTTP $code")
            } catch (e: CfRelayTranscribeException) {
                assertEquals(1, calls)
                assertEquals(code, e.statusCode)
                assertTrue("Expected $expectedSub in ${e.message}", e.message.contains(expectedSub))
            }
        }
    }
}
