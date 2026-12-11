package im.kaiye.vocalab.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.core.ApiKeyStore
import im.kaiye.vocalab.core.ServiceProfile
import im.kaiye.vocalab.data.ai.DirectGeminiRestClient
import im.kaiye.vocalab.data.ai.GeminiAiService
import im.kaiye.vocalab.data.model.CurriculumCatalog
import im.kaiye.vocalab.data.model.UserSettings
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DialogueServiceContractTest {
    @Test fun manualTurnRetriesTheSameAudioAndReviewNeverCallsTheProvider() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val settings = UserSettings()
            val keys = ApiKeyStore(ApplicationProvider.getApplicationContext<Context>())
            keys.setRouteMode(AiRouteMode.AI_STUDIO_KEY)
            val profile = ServiceProfile(baseUrl = server.url("/").toString(), apiKey = "synthetic-test-key", model = "fake-model")
            val ai = GeminiAiService(keys, DirectGeminiRestClient(profileProvider = { profile }))
            val submission = DialogueSubmission<ByteArray>()
            val wav = "RIFF-test-WAVE".toByteArray()
            suspend fun send(audio: ByteArray) = ai.evaluateDialogueTurn(audio, 2.0, CurriculumCatalog.scenarios.first(),
                emptyList(), settings.accentEnum, settings)
            server.enqueue(MockResponse().setResponseCode(503))
            var limit: (() -> Unit)? = null
            onDialogueMicTap(false, finish = { error("Premature send") }) { limit = it }
            requireNotNull(limit).invoke()
            assertEquals(0, server.requestCount)
            try {
                submission.finish(null, { error("Unexpected review") }, { wav }) { send(it) }
                fail("Expected upstream failure")
            } catch (e: im.kaiye.vocalab.data.ai.DirectGeminiHttpException) {
                assertEquals(503, e.statusCode)
            }
            val first = server.takeRequest()
            assertEquals("synthetic-test-key", first.getHeader("x-goog-api-key"))
            val request = first.body.readUtf8()
            assertTrue(request.contains("mixed-language"))
            assertTrue(request.contains("simple English"))
            val reply = JSONObject().put("userTranscript", "想喝 tea").put("accentScore", 81)
                .put("coachReplyEn", "Would you like hot tea?").put("naturalAlternative", "I'd like tea.")
            val body = JSONObject("""{"candidates":[{"content":{"parts":[{}]}}]}""")
            body.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                .getJSONObject(0).put("text", reply.toString())
            server.enqueue(MockResponse().setBody(body.toString()))
            val result = send(requireNotNull(submission.pending))
            assertEquals(request, server.takeRequest().body.readUtf8())
            assertEquals("想喝 tea", result.userTranscript)
            submission.finish("turn-1", {}, { error("Review cannot create a scored turn") }) { send(it) }
            assertEquals(2, server.requestCount)
            assertEquals(81, result.accentScore)
        } finally {
            server.shutdown()
        }
    }
}
