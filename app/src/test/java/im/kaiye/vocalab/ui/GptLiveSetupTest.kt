package im.kaiye.vocalab.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.WebSocket
import okhttp3.WebSocketListener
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
class GptLiveSetupTest {
    @Test fun openSocketWaitsForSetupAndReportsRejectionBeforeAudioStarts() = runBlocking {
        val server = MockWebServer()
        val update = CompletableDeferred<WebSocket>()
        server.enqueue(MockResponse().setBody("""{"value":"synthetic-ephemeral"}"""))
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (JSONObject(text).optString("type") == "session.update") update.complete(webSocket)
            }
        }))
        server.start()
        try {
            val connector = GptLiveSessionConnector({ GptLiveConnection(server.url("/").toString(), "synthetic-key") })
            val result = async(Dispatchers.IO) {
                runCatching { connector.connectAndStart("test", "test", "alloy") { _, _ -> } }
            }
            val socket = withTimeout(5_000) { update.await() }
            assertFalse(result.isCompleted)
            socket.send("""{"type":"error"}""")
            assertEquals("GPT Live 会话配置被拒绝", withTimeout(5_000) { result.await() }.exceptionOrNull()?.message)
        } finally {
            server.shutdown()
        }
    }
}
