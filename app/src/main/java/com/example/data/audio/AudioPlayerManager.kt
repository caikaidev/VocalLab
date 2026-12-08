package com.example.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.core.MonthlyCostCapExceededException
import com.example.data.model.AccentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

private const val TAG = "AudioPlayerManager"

class AudioPlayerManager(
    context: Context,
    val ttsCache: TtsAudioCache = TtsAudioCache(context.applicationContext)
) {
    private val appContext = context.applicationContext

    private val _playingKey = MutableStateFlow<String?>(null)
    val playingKey: StateFlow<String?> = _playingKey.asStateFlow()

    private var playJob: Job? = null
    @Volatile
    private var activeTrack: AudioTrack? = null

    private var deviceTts: TextToSpeech? = null
    @Volatile
    private var ttsReady = false

    init {
        deviceTts = TextToSpeech(appContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            deviceTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    if (_playingKey.value == utteranceId) {
                        _playingKey.value = null
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (_playingKey.value == utteranceId) {
                        _playingKey.value = null
                    }
                }
            })
        }
    }

    fun playPcmOrWav(
        scope: CoroutineScope,
        key: String,
        audioBytes: ByteArray,
        mimeType: String,
        slowMode: Boolean,
        onError: (String) -> Unit
    ) {
        stop()
        if (audioBytes.isEmpty()) {
            onError("音频内容为空，无法播放。")
            return
        }
        _playingKey.value = key

        playJob = scope.launch(Dispatchers.IO) {
            var track: AudioTrack? = null
            try {
                val parsed = extractPcmPayload(audioBytes, mimeType)
                val (builtTrack, chunkSize) = buildStartedTrack(
                    sampleRate = parsed.sampleRate,
                    channels = parsed.channels,
                    slowMode = slowMode
                )
                track = builtTrack
                activeTrack = track

                val pcm = parsed.pcmBytes
                var offset = 0
                while (offset < pcm.size && currentCoroutineContext().isActive) {
                    val toWrite = minOf(chunkSize, pcm.size - offset)
                    val written = track.write(pcm, offset, toWrite)
                    if (written <= 0) break
                    offset += written
                }

                if (currentCoroutineContext().isActive) {
                    delay(180L)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AudioTrack playback error", e)
                onError("语音播放失败：${e.localizedMessage ?: "音频解码异常"}")
            } finally {
                releaseTrackQuietly(track, key)
            }
        }
    }

    /**
     * Streams incoming PCM/WAV audio chunks directly into an AudioTrack so playback begins
     * immediately upon receiving the first chunk instead of waiting for full TTS generation.
     */
    fun playPcmStream(
        scope: CoroutineScope,
        key: String,
        slowMode: Boolean,
        onFirstChunkPlaying: () -> Unit,
        onError: (String) -> Unit,
        onFinally: () -> Unit = {},
        streamProducer: suspend (emitChunk: suspend (ByteArray, String) -> Unit) -> Unit
    ) {
        stop()
        _playingKey.value = key

        playJob = scope.launch(Dispatchers.IO) {
            var track: AudioTrack? = null
            var notifiedFirstChunk = false
            try {
                streamProducer { rawChunk, mimeType ->
                    if (rawChunk.isEmpty() || !currentCoroutineContext().isActive) return@streamProducer
                    val pcmBytes = if (track == null) {
                        val parsed = extractPcmPayload(rawChunk, mimeType)
                        val (builtTrack, _) = buildStartedTrack(
                            sampleRate = parsed.sampleRate,
                            channels = parsed.channels,
                            slowMode = slowMode
                        )
                        track = builtTrack
                        activeTrack = builtTrack
                        if (!notifiedFirstChunk) {
                            notifiedFirstChunk = true
                            onFirstChunkPlaying()
                        }
                        parsed.pcmBytes
                    } else {
                        stripRiffHeaderIfPresent(rawChunk)
                    }

                    val active = track ?: return@streamProducer
                    var offset = 0
                    while (offset < pcmBytes.size && currentCoroutineContext().isActive) {
                        val toWrite = minOf(4096, pcmBytes.size - offset)
                        val written = active.write(pcmBytes, offset, toWrite)
                        if (written <= 0) break
                        offset += written
                    }
                }

                if (track != null && currentCoroutineContext().isActive) {
                    delay(180L)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: MonthlyCostCapExceededException) {
                Log.i(TAG, "Streaming TTS blocked by monthly cost cap: ${e.message}")
            } catch (e: Exception) {
                Log.e(TAG, "Streaming AudioTrack playback error", e)
                onError("Gemini TTS 合成失败：${e.localizedMessage ?: "请检查网络或切换系统朗读"}")
            } finally {
                releaseTrackQuietly(track, key)
                onFinally()
            }
        }
    }

    private fun buildStartedTrack(
        sampleRate: Int,
        channels: Int,
        slowMode: Boolean
    ): Pair<AudioTrack, Int> {
        val channelMask = if (channels >= 2) {
            AudioFormat.CHANNEL_OUT_STEREO
        } else {
            AudioFormat.CHANNEL_OUT_MONO
        }
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(channelMask)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(minBuf * 2)
            .build()

        if (slowMode) {
            // Preserve natural vocal pitch while slowing playback locally (zero extra API call)
            runCatching {
                track.playbackParams = PlaybackParams()
                    .setSpeed(0.82f)
                    .setPitch(1.0f)
            }.onFailure { err ->
                Log.w(TAG, "PlaybackParams slow speed unavailable; falling back to sample rate", err)
                runCatching {
                    track.playbackRate = (sampleRate * 0.84f).toInt().coerceAtLeast(8000)
                }
            }
        }
        track.play()
        return track to minBuf
    }

    private fun releaseTrackQuietly(track: AudioTrack?, key: String) {
        try {
            track?.stop()
        } catch (_: Exception) {
        }
        try {
            track?.release()
        } catch (_: Exception) {
        }
        if (activeTrack === track) {
            activeTrack = null
        }
        if (_playingKey.value == key) {
            _playingKey.value = null
        }
    }

    fun speakWithDeviceTts(
        key: String,
        text: String,
        accent: AccentType,
        slowMode: Boolean,
        onError: (String) -> Unit
    ) {
        stop()
        val engine = deviceTts
        if (engine == null || !ttsReady) {
            onError("系统本地语音引擎尚未就绪，请稍后再试。")
            return
        }
        val locale = if (accent == AccentType.UK) Locale.UK else Locale.US
        engine.language = locale
        engine.setSpeechRate(if (slowMode) 0.78f else 0.96f)
        _playingKey.value = key
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, key)
        if (result == TextToSpeech.ERROR) {
            _playingKey.value = null
            onError("系统本地朗读启动失败。")
        }
    }

    fun stop() {
        playJob?.cancel()
        playJob = null
        try {
            activeTrack?.pause()
            activeTrack?.flush()
            activeTrack?.stop()
        } catch (_: Exception) {
        }
        try {
            deviceTts?.stop()
        } catch (_: Exception) {
        }
        _playingKey.value = null
    }

    fun release() {
        stop()
        try {
            deviceTts?.shutdown()
        } catch (_: Exception) {
        }
        deviceTts = null
    }

    private data class ParsedPcm(
        val pcmBytes: ByteArray,
        val sampleRate: Int,
        val channels: Int
    )

    private fun stripRiffHeaderIfPresent(bytes: ByteArray): ByteArray {
        if (bytes.size > 44 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        ) {
            return extractPcmPayload(bytes, "audio/wav").pcmBytes
        }
        return bytes
    }

    private fun extractPcmPayload(bytes: ByteArray, mimeType: String): ParsedPcm {
        if (bytes.size > 44 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        ) {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val channels = buf.getShort(22).toInt().coerceIn(1, 2)
            val sampleRate = buf.getInt(24).coerceIn(8000, 48000)
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4, Charsets.US_ASCII)
                val size = buf.getInt(pos + 4)
                pos += 8
                if (id == "data") {
                    val end = (pos + size).coerceAtMost(bytes.size)
                    return ParsedPcm(bytes.copyOfRange(pos, end), sampleRate, channels)
                }
                if (size < 0) break
                pos += size
            }
            return ParsedPcm(bytes.copyOfRange(44, bytes.size), sampleRate, channels)
        }

        val rateRegex = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE)
        val rate = rateRegex.find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.coerceIn(8000, 48000) ?: 24_000
        return ParsedPcm(bytes, rate, 1)
    }
}
