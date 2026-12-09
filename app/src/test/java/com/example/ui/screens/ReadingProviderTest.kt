package com.example.ui.screens

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.core.ServiceProfile
import com.example.data.ai.DirectGeminiRestClient
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@Config(sdk = [36])
@RunWith(RobolectricTestRunner::class)
class ReadingProviderTest {
    private val open = MockWebServer()
    private val xai = MockWebServer()
    private val google = MockWebServer()
    private val wav = "RIFFsynthetic-WAVE".toByteArray()
    private val store = ReadingStore(ApplicationProvider.getApplicationContext<Context>(), UUID.randomUUID().toString())
    private val reading = store.save("""{"format":"shiju-lesson-v1","text":"The library reopened.","lesson":{"speaking":[{"question":"What changed?"}]}}""")
    private val success = """{"choices":[{"message":{"content":"意思清楚"}}]}"""
    private lateinit var client: ReadingProviderClient

    @Before fun start() {
        listOf(open, xai, google).forEach { it.start() }
        client = ReadingProviderClient(open.url("/v1/"), xai.url("/v1/"))
    }
    @After fun stop() { listOf(open, xai, google).forEach { it.shutdown() } }

    @Test fun openAiRetainsAudioOnFailureAndRetriesSameQuestion() = runBlocking {
        val profile = ReadingProfile(ReadingProvider.OPENAI, "open-test", "audio-model")
        store.keepAudio(reading.id, wav)
        open.enqueue(MockResponse().setResponseCode(503))
        open.enqueue(MockResponse().setBody(success))
        assertTrue(runCatching { client.feedback(profile, wav, reading) }.isFailure)
        val saved = store.audio(reading.id).readFully()
        assertArrayEquals(wav, saved)
        assertEquals("意思清楚", client.feedback(profile, saved, store.list().single()))
        repeat(2) {
            val request = open.takeRequest()
            assertEquals("/v1/chat/completions", request.path)
            assertEquals("Bearer open-test", request.getHeader("Authorization"))
            assertNull(request.getHeader("x-goog-api-key"))
            val payload = JSONObject(request.body.readUtf8())
            val content = payload.getJSONArray("messages").getJSONObject(1).getJSONArray("content")
            assertEquals(reading.question, JSONObject(content.getJSONObject(0).getString("text")).getString("question"))
            assertEquals(Base64.encodeToString(wav, Base64.NO_WRAP), content.getJSONObject(1).getJSONObject("input_audio").getString("data"))
            assertEquals("audio-model", payload.getString("model"))
        }
        assertEquals(0, xai.requestCount + google.requestCount)
    }

    @Test fun xaiTranscribesAndEvaluatesOnlyOnXai() = runBlocking {
        val profile = ReadingProfile(ReadingProvider.XAI, "xai-test", "text-model")
        xai.enqueue(MockResponse().setBody("""{"text":"The library opened again."}"""))
        xai.enqueue(MockResponse().setBody(success))
        assertEquals("意思清楚", client.feedback(profile, wav, reading))
        val speech = xai.takeRequest()
        assertEquals("/v1/stt", speech.path)
        assertEquals("Bearer xai-test", speech.getHeader("Authorization"))
        assertTrue(speech.body.readUtf8().contains("RIFFsynthetic-WAVE"))
        val reply = xai.takeRequest()
        assertEquals("/v1/chat/completions", reply.path)
        assertEquals("Bearer xai-test", reply.getHeader("Authorization"))
        val payload = JSONObject(reply.body.readUtf8())
        assertEquals("text-model", payload.getString("model"))
        val data = JSONObject(payload.getJSONArray("messages").getJSONObject(1).getString("content"))
        assertEquals("The library opened again.", data.getString("transcript"))
        assertEquals(reading.question, data.getString("question"))
        assertEquals(0, open.requestCount + google.requestCount)
    }

    @Test fun defaultGeminiUsesExistingAudioAndGoogleHeader() = runBlocking {
        assertEquals(ReadingProvider.GEMINI, store.selectedProvider())
        val gemini = DirectGeminiRestClient(profileProvider = {
            ServiceProfile(google.url("/").toString(), "google-test", "gemini-test")
        })
        google.enqueue(MockResponse().setBody("""{"candidates":[{"content":{"parts":[{"text":"feedback"}]}}]}"""))
        gemini.generateStructuredAudioJson(10000, "feedback", wav, reading.question, JSONObject())
        val request = google.takeRequest()
        assertEquals("google-test", request.getHeader("x-goog-api-key"))
        assertNull(request.getHeader("Authorization"))
        val parts = JSONObject(request.body.readUtf8()).getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals("audio/wav", parts.getJSONObject(0).getJSONObject("inlineData").getString("mimeType"))
        assertEquals(reading.question, parts.getJSONObject(1).getString("text"))
        assertEquals(0, open.requestCount + xai.requestCount)
    }

    @Test fun selectionKeepsSeparateKeysAndModelCheckOnlyReadsList() = runBlocking {
        val a = ReadingProfile(ReadingProvider.OPENAI, "open-test", "audio-model")
        val b = ReadingProfile(ReadingProvider.XAI, "xai-test", "text-model")
        store.select(a)
        store.select(b)
        assertEquals(a, store.profile(a.provider))
        assertEquals(b, store.profile(store.selectedProvider()))
        xai.enqueue(MockResponse().setBody("""{"data":[{"id":"text-model"}]}"""))
        client.checkModel(b)
        val req = xai.takeRequest()
        assertEquals("/v1/models", req.path)
        assertEquals("GET", req.method)
        assertEquals("Bearer xai-test", req.getHeader("Authorization"))
        assertEquals(1, xai.requestCount)
        assertEquals(0, open.requestCount + google.requestCount)
    }
}
