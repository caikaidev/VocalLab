package com.example.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.model.AccentType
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

class AudioPlayerManager(context: Context) {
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
                val channelMask = if (parsed.channels >= 2) {
                    AudioFormat.CHANNEL_OUT_STEREO
                } else {
                    AudioFormat.CHANNEL_OUT_MONO
                }
                val minBuf = AudioTrack.getMinBufferSize(
                    parsed.sampleRate,
                    channelMask,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                val playbackRate = if (slowMode) {
                    (parsed.sampleRate * 0.84f).toInt().coerceAtLeast(8000)
                } else {
                    parsed.sampleRate
                }

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(playbackRate)
                            .setChannelMask(channelMask)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()

                activeTrack = track
                track.play()

                val pcm = parsed.pcmBytes
                var offset = 0
                val chunkSize = minBuf
                while (offset < pcm.size && currentCoroutineContext().isActive) {
                    val toWrite = minOf(chunkSize, pcm.size - offset)
                    val written = track.write(pcm, offset, toWrite)
                    if (written <= 0) break
                    offset += written
                }

                // Wait briefly for remaining buffered audio to finish playing cleanly
                val bytesPerSec = playbackRate * parsed.channels * 2
                if (bytesPerSec > 0 && currentCoroutineContext().isActive) {
                    delay(180L)
                }
            } catch (e: Exception) {
                Log.e(TAG, "AudioTrack playback error", e)
                onError("语音播放失败：${e.localizedMessage ?: "音频解码异常"}")
            } finally {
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

    private fun extractPcmPayload(bytes: ByteArray, mimeType: String): ParsedPcm {
        // Check for RIFF/WAVE header
        if (bytes.size > 44 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        ) {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val channels = buf.getShort(22).toInt().coerceIn(1, 2)
            val sampleRate = buf.getInt(24).coerceIn(8000, 48000)
            // Find 'data' chunk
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

        // Raw PCM (e.g., audio/L16;codec=pcm;rate=24000)
        val rateRegex = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE)
        val rate = rateRegex.find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.coerceIn(8000, 48000) ?: 24_000
        return ParsedPcm(bytes, rate, 1)
    }
}
