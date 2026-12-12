package im.kaiye.vocalab.ui

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Base64
import android.util.Log
import im.kaiye.vocalab.data.ai.GPT_LIVE_NOT_CONFIGURED_MESSAGE
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "GptLiveConnector"
private const val SAMPLE_RATE = 24_000
private const val CONNECT_TIMEOUT_MS = 20_000L

/** CPA 连接信息（BYOK 自填，仅本机存储）。baseUrl 可带或不带 /v1 后缀。 */
data class GptLiveConnection(
    val baseUrl: String,
    val apiKey: String
) {
    /** 归一化为 https://host/v1 形态。 */
    val apiBase: String
        get() {
            val trimmed = baseUrl.trim().trimEnd('/')
            return if (trimmed.endsWith("/v1")) trimmed else "$trimmed/v1"
        }

    val wsBase: String
        get() = apiBase
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
}

/**
 * GPT Live 连接器：经 CPA Codex 中继的 OpenAI Realtime WebSocket。
 *
 * 流程（已在服务器端实测）：POST /v1/realtime/client_secrets 签发 ek_ 临时密钥 →
 * WS /v1/realtime?model=gpt-realtime-2.1 → session.update（server_vad）→
 * 麦克风 PCM16 24kHz 分片上行，模型语音 PCM 下行流式播放。
 * 打断：收到 speech_started 清空播放缓冲并取消进行中的 response。
 */
class GptLiveSessionConnector(
    private val connectionProvider: () -> GptLiveConnection?,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
) : LiveSessionConnector {

    override suspend fun connectAndStart(
        modelName: String,
        systemInstruction: String,
        voiceName: String,
        onTranscript: (inputText: String?, outputText: String?) -> Unit
    ): LiveSessionHandle {
        val connection = connectionProvider()
            ?: throw IllegalStateException(GPT_LIVE_NOT_CONFIGURED_MESSAGE)

        val sessionConfig = buildSessionConfig(modelName, systemInstruction, voiceName)
        val ephemeralKey = requestEphemeralKey(connection, sessionConfig)

        val handle = GptLiveSessionHandle(onTranscript)
        val request = Request.Builder()
            .url("${connection.wsBase}/realtime?model=$modelName")
            .header("Authorization", "Bearer $ephemeralKey")
            .build()

        val ready = kotlinx.coroutines.CompletableDeferred<Unit>()
        val socket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                handle.attach(webSocket)
                if (!webSocket.send(JSONObject().put("type", "session.update").put("session", sessionConfig).toString())) {
                    ready.completeExceptionally(java.io.IOException("GPT Live 无法发送会话配置"))
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                when (if (ready.isCompleted) null else runCatching { JSONObject(text).optString("type") }.getOrNull()) {
                    "session.updated" -> ready.complete(Unit)
                    "error" -> if (!ready.isCompleted) ready.completeExceptionally(java.io.IOException("GPT Live 会话配置被拒绝"))
                    else -> handle.onServerEvent(text)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ready.completeExceptionally(java.io.IOException("GPT Live 连接中断", t))
                handle.onTransportClosed()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                ready.completeExceptionally(java.io.IOException("GPT Live 会话已关闭"))
                handle.onTransportClosed()
            }
        })
        try {
            withTimeout(CONNECT_TIMEOUT_MS) { ready.await() }
        } catch (e: Throwable) {
            socket.cancel()
            throw e
        }

        try {
            handle.startAudio()
        } catch (e: Throwable) {
            handle.close()
            throw e
        }
        return handle
    }

    private fun buildSessionConfig(
        modelName: String,
        systemInstruction: String,
        voiceName: String
    ): JSONObject = JSONObject()
        .put("type", "realtime")
        .put("model", modelName)
        .put("instructions", systemInstruction)
        .put(
            "audio",
            JSONObject()
                .put(
                    "input",
                    JSONObject()
                        .put(
                            "format",
                            JSONObject().put("type", "audio/pcm").put("rate", SAMPLE_RATE)
                        )
                        .put(
                            "transcription",
                            JSONObject().put("model", "gpt-4o-mini-transcribe")
                        )
                        .put(
                            "turn_detection",
                            JSONObject()
                                .put("type", "server_vad")
                                .put("threshold", 0.5)
                                .put("silence_duration_ms", 600)
                        )
                )
                .put(
                    "output",
                    JSONObject()
                        .put(
                            "format",
                            JSONObject().put("type", "audio/pcm").put("rate", SAMPLE_RATE)
                        )
                        .put("voice", voiceName)
                )
        )

    private fun requestEphemeralKey(connection: GptLiveConnection, sessionConfig: JSONObject): String {
        val body = JSONObject()
            .put("session", sessionConfig)
            .toString()
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("${connection.apiBase}/realtime/client_secrets")
            .header("Authorization", "Bearer ${connection.apiKey}")
            .post(body)
            .build()
        httpClient.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(
                    "GPT Live 会话密钥签发失败（HTTP ${response.code}），请检查 CPA 地址与 Key。"
                )
            }
            val value = JSONObject(text).optString("value").trim()
            if (value.isEmpty()) {
                throw IllegalStateException("GPT Live 会话密钥签发失败：响应缺少 value 字段。")
            }
            return value
        }
    }
}

private class GptLiveSessionHandle(
    private val onTranscript: (inputText: String?, outputText: String?) -> Unit
) : LiveSessionHandle {

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var closed = false

    @Volatile
    private var responseActive = false

    private val playbackQueue = LinkedBlockingQueue<ByteArray>()
    private val inputDeltaItemIds = mutableSetOf<String>()

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var recordThread: Thread? = null
    private var playbackThread: Thread? = null

    fun attach(webSocket: WebSocket) {
        this.webSocket = webSocket
    }

    @SuppressLint("MissingPermission")
    fun startAudio() {
        val minRecordBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val recordBufferBytes = maxOf(minRecordBuffer, SAMPLE_RATE / 5) // ≥100ms
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            recordBufferBytes
        )
        check(record.state == AudioRecord.STATE_INITIALIZED) {
            "麦克风初始化失败，请检查录音权限。"
        }
        audioRecord = record

        val minTrackBuffer = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minTrackBuffer, SAMPLE_RATE * 2 / 10)) // device minimum or 100 ms of PCM16
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        audioTrack = track
        track.play()

        playbackThread = Thread({ playbackLoop(track) }, "gpt-live-playback").apply {
            isDaemon = true
            start()
        }

        record.startRecording()
        recordThread = Thread({ recordLoop(record) }, "gpt-live-record").apply {
            isDaemon = true
            start()
        }
    }

    private fun recordLoop(record: AudioRecord) {
        val chunk = ByteArray(SAMPLE_RATE * 2 / 50) // mono PCM16, 20 ms per uplink frame
        while (!closed) {
            val read = try {
                record.read(chunk, 0, chunk.size)
            } catch (e: Throwable) {
                Log.w(TAG, "AudioRecord read failed", e)
                break
            }
            if (read <= 0) {
                if (closed) break
                continue
            }
            val payload = if (read == chunk.size) chunk else chunk.copyOf(read)
            val event = JSONObject()
                .put("type", "input_audio_buffer.append")
                .put("audio", Base64.encodeToString(payload, Base64.NO_WRAP))
            webSocket?.send(event.toString())
        }
    }

    private fun playbackLoop(track: AudioTrack) {
        while (!closed) {
            val bytes = try {
                playbackQueue.take()
            } catch (e: InterruptedException) {
                break
            }
            if (closed) break
            runCatching { track.write(bytes, 0, bytes.size) }
        }
    }

    fun onServerEvent(text: String) {
        val event = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (event.optString("type")) {
            "input_audio_buffer.speech_started" -> onBargeIn()
            "response.created" -> responseActive = true
            "response.done" -> responseActive = false
            "response.output_audio.delta" -> {
                val delta = event.optString("delta")
                if (delta.isNotEmpty()) {
                    runCatching { Base64.decode(delta, Base64.DEFAULT) }
                        .onSuccess { playbackQueue.offer(it) }
                }
            }
            "response.output_audio_transcript.delta" -> {
                val delta = event.optString("delta")
                if (delta.isNotEmpty()) onTranscript(null, delta)
            }
            "conversation.item.input_audio_transcription.delta" -> {
                val delta = event.optString("delta")
                if (delta.isNotEmpty()) {
                    synchronized(inputDeltaItemIds) {
                        inputDeltaItemIds.add(event.optString("item_id"))
                    }
                    onTranscript(delta, null)
                }
            }
            "conversation.item.input_audio_transcription.completed" -> {
                // 仅当该条目没有增量转写时才补发全文，避免与 delta 重复计数。
                val itemId = event.optString("item_id")
                val hadDelta = synchronized(inputDeltaItemIds) { inputDeltaItemIds.remove(itemId) }
                val transcript = event.optString("transcript")
                if (!hadDelta && transcript.isNotBlank()) {
                    onTranscript(transcript, null)
                }
            }
            "error" -> {
                val message = event.optJSONObject("error")?.optString("message").orEmpty()
                Log.w(TAG, "GPT Live server error: $message")
            }
        }
    }

    private fun onBargeIn() {
        playbackQueue.clear()
        audioTrack?.let { track ->
            runCatching {
                track.pause()
                track.flush()
                track.play()
            }
        }
        if (responseActive) {
            responseActive = false
            webSocket?.send(JSONObject().put("type", "response.cancel").toString())
        }
    }

    @Volatile private var remoteClosed = false
    override val transportClosed: Boolean get() = remoteClosed

    fun onTransportClosed() {
        remoteClosed = true
        if (!closed) {
            Log.i(TAG, "GPT Live transport closed")
        }
    }

    override suspend fun close() {
        if (closed) return
        closed = true
        runCatching { webSocket?.close(1000, "session ended") }
        webSocket = null
        recordThread?.interrupt()
        playbackThread?.interrupt()
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        runCatching { audioTrack?.pause() }
        runCatching { audioTrack?.flush() }
        runCatching { audioTrack?.stop() }
        runCatching { audioTrack?.release() }
        audioTrack = null
        playbackQueue.clear()
    }
}
