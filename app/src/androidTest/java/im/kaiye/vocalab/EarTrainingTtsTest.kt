package im.kaiye.vocalab

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import im.kaiye.vocalab.core.ApiKeyStore
import im.kaiye.vocalab.core.ServiceProfile
import im.kaiye.vocalab.data.ai.DirectGeminiRestClient
import im.kaiye.vocalab.data.ai.GeminiAiService
import im.kaiye.vocalab.data.audio.AndroidEarTrainingSpeechBackend
import im.kaiye.vocalab.data.audio.ResolvedPhraseAudio
import im.kaiye.vocalab.data.audio.TtsAudioCache
import im.kaiye.vocalab.data.firestore.UsageLogRecorder
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.CurriculumCatalog
import im.kaiye.vocalab.data.model.UserSettings
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EarTrainingTtsTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun legacyAudioIsReplacedWithRawPhraseForBothAccents() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cache = TtsAudioCache(folder.newFolder())
        val requests = mutableListOf<JSONObject>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val buffer = Buffer()
            chain.request().body!!.writeTo(buffer)
            requests += JSONObject(buffer.readUtf8())
            val audio = """data: {"candidates":[{"content":{"parts":[{"inlineData":{"mimeType":"audio/L16","data":"AQIDBA=="}}]}}]}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(audio.toResponseBody()).build()
        }.build()
        val client = DirectGeminiRestClient({ ServiceProfile(apiKey = "test-only") }, http)
        val keys = ApiKeyStore(context.getSharedPreferences("ear-tts-test", Context.MODE_PRIVATE))
        val backend = AndroidEarTrainingSpeechBackend(
            context, cache, GeminiAiService(keys, client),
            UsageLogRecorder({ _, _ -> Result.success(Unit) }, null, { "test" }), this
        )
        val phrase = CurriculumCatalog.phrases.first().copy(id = "p1", englishText = "Hello world.")
        for ((accent, voice) in listOf(AccentType.US to "Kore", AccentType.UK to "Aoede")) {
            backend.updateSettings(UserSettings(targetAccent = accent.code))
            // The unversioned key predates removal of the spoken instructions.
            cache.put("engine:GEMINI_TTS|phrase:p1|${accent.code}|aa3ec16e6acc809d", byteArrayOf(9), "audio/L16")
            repeat(2) {
                val result = backend.resolvePhraseAudio(phrase) as ResolvedPhraseAudio.Pcm
                assertArrayEquals(byteArrayOf(1, 2, 3, 4), result.bytes)
            }
            val request = requests.last()
            val parts = request.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
            assertEquals(1, parts.length())
            assertEquals(phrase.englishText, parts.getJSONObject(0).getString("text"))
            assertEquals(voice, request.getJSONObject("generationConfig").getJSONObject("speechConfig")
                .getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName"))
        }
        assertEquals(2, requests.size)
    }
}
