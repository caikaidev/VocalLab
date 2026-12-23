package im.kaiye.vocalab.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import kotlinx.coroutines.withContext
import android.media.AudioTrack
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import im.kaiye.vocalab.core.MonthlyCostCapExceededException
import im.kaiye.vocalab.data.model.AccentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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

internal fun isCompressedAudio(bytes: ByteArray, mimeType: String): Boolean {
    if (bytes.size >= 4 &&
        bytes[0] == 'R'.code.toByte() &&
        bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() &&
        bytes[3] == 'F'.code.toByte()
    ) {
        return false
    }
    val lowerMime = mimeType.lowercase(Locale.US)
    // Explicit PCM / WAV MIME types must never fall through to raw-byte MP3 sync sniffing:
    // 16-bit LE PCM samples around -1..-32 start with 0xFF 0xE0..0xFF and would otherwise
    // falsely route raw PCM into MediaPlayer.prepare() ("Prepare failed.: status=0x1").
    if (lowerMime.contains("pcm") ||
        lowerMime.contains("l16") ||
        lowerMime.contains("wav") ||
        lowerMime.contains("wave")
    ) {
        return false
    }
    if (lowerMime.contains("mpeg") ||
        lowerMime.contains("mp3") ||
        lowerMime.contains("ogg") ||
        lowerMime.contains("opus") ||
        lowerMime.contains("aac") ||
        lowerMime.contains("mp4") ||
        lowerMime.contains("m4a") ||
        lowerMime.contains("flac") ||
        lowerMime.contains("webm")
    ) {
        return true
    }
    if (bytes.size >= 3 &&
        bytes[0] == 'I'.code.toByte() &&
        bytes[1] == 'D'.code.toByte() &&
        bytes[2] == '3'.code.toByte()
    ) {
        return true
    }
    if (bytes.size >= 4 &&
        bytes[0] == 'O'.code.toByte() &&
        bytes[1] == 'g'.code.toByte() &&
        bytes[2] == 'g'.code.toByte() &&
        bytes[3] == 'S'.code.toByte()
    ) {
        return true
    }
    if (bytes.size >= 2 &&
        bytes[0] == 0xFF.toByte() &&
        (bytes[1].toInt() and 0xE0) == 0xE0
    ) {
        return true
    }
    return false
}

internal class ByteArrayMediaDataSource(
    private val data: ByteArray
) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position < 0 || position >= data.size) return -1
        val available = (data.size - position).toInt()
        val toRead = minOf(size, available)
        System.arraycopy(data, position.toInt(), buffer, offset, toRead)
        return toRead
    }

    override fun getSize(): Long = data.size.toLong()

    override fun close() {}
}

class AudioPlayerManager(
    context: Context,
    val ttsCache: TtsAudioCache = TtsAudioCache(context.applicationContext)
) {
    private val appContext = context.applicationContext

    private val _playingKey = MutableStateFlow<String?>(null)
    val playingKey: StateFlow<String?> = _playingKey.asStateFlow()

    internal var focus = SpeechPlaybackFocus.process(appContext)
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var lease: Any? = null
    private var prepared: Any? = null
    private var utterance: String? = null

    private fun begin(key: String, onError: (String) -> Unit): Any? {
        val reserved = prepared
        if (reserved != null && lease === reserved && _playingKey.value == key) {
            prepared = null
            return reserved
        }
        stop()
        val token = focus.acquire(::stop)
        if (token == null) onError("无法获得音频焦点，请稍后重试。")
        else { lease = token; _playingKey.value = key }
        return token
    }

    fun prepare(scope: CoroutineScope, key: String, onError: (String) -> Unit, block: suspend (() -> Boolean) -> Unit) {
        stop()
        val token = begin(key, onError) ?: return
        prepared = token
        preparationJob = scope.launch {
            try { block { lease === token } }
            finally { if (prepared === token) finish(token) }
        }
    }

    private fun finish(token: Any) {
        if (lease !== token) return
        focus.release(token)
        lease = null
        prepared = null
        _playingKey.value = null
    }

    private fun utteranceDone(id: String?) {
        main.post { if (id != null && utterance == id) lease?.let(::finish) }
    }

    private var preparationJob: Job? = null
    private var playJob: Job? = null
    @Volatile
    private var activeTrack: AudioTrack? = null
    @Volatile
    private var activeMediaPlayer: MediaPlayer? = null
    @Volatile
    private var activeMediaPlayerCompletion: CompletableDeferred<Boolean>? = null

    private var deviceTts: TextToSpeech? = null
    @Volatile
    private var ttsReady = false

    init {
        deviceTts = TextToSpeech(appContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            deviceTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    utteranceDone(utteranceId)
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    utteranceDone(utteranceId)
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
        normalizeLoudness: Boolean = false,
        onError: (String) -> Unit
    ) {
        if (audioBytes.isEmpty()) {
            onError("音频内容为空，无法播放。")
            return
        }
        val token = begin(key, onError) ?: return

        playJob = scope.launch(Dispatchers.IO) {
            var track: AudioTrack? = null
            try {
                if (isCompressedAudio(audioBytes, mimeType)) {
                    playCompressedBlocking(
                        audioBytes = audioBytes,
                        speed = if (slowMode) 0.82f else 1.0f
                    )
                } else {
                    val parsed = extractPcmPayload(audioBytes, mimeType)
                    val (builtTrack, chunkSize) = buildStartedTrack(
                        sampleRate = parsed.sampleRate,
                        channels = parsed.channels,
                        slowMode = slowMode
                    )
                    track = builtTrack
                    activeTrack = track

                    val pcm = if (normalizeLoudness) {
                        AudioGainNormalizer.normalizePlaybackLoudness(
                            pcmBytes = parsed.pcmBytes,
                            sampleRateHz = parsed.sampleRate
                        )
                    } else {
                        parsed.pcmBytes
                    }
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
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio playback error", e)
                onError("语音播放失败：${e.localizedMessage ?: "音频解码异常"}")
            } finally {
                releaseTrackQuietly(track)
                main.post { finish(token) }
            }
        }
    }

    /**
     * Fetches a complete audio payload (MP3, WAV, or PCM) asynchronously and plays it with
     * unified lifecycle, stop/cancel handling, and local slow-speed support.
     */
    fun playFetchedAudio(
        scope: CoroutineScope,
        key: String,
        slowMode: Boolean,
        onAudioReady: () -> Unit,
        onError: (String) -> Unit,
        onFinally: () -> Unit = {},
        audioProducer: suspend () -> Pair<ByteArray, String>
    ) {
        val token = begin(key, onError) ?: return

        playJob = scope.launch(Dispatchers.IO) {
            var track: AudioTrack? = null
            try {
                val (audioBytes, mimeType) = audioProducer()
                if (!currentCoroutineContext().isActive) return@launch
                if (audioBytes.isEmpty()) {
                    throw IllegalStateException("音频内容为空，无法播放。")
                }
                onAudioReady()

                if (isCompressedAudio(audioBytes, mimeType)) {
                    playCompressedBlocking(
                        audioBytes = audioBytes,
                        speed = if (slowMode) 0.82f else 1.0f
                    )
                } else {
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
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Fetched TTS playback error", e)
                onError(e.localizedMessage?.takeIf { it.isNotBlank() } ?: "语音合成失败")
            } finally {
                releaseTrackQuietly(track)
                main.post { finish(token) }
                onFinally()
            }
        }
    }

    private suspend fun playCompressedBlocking(
        audioBytes: ByteArray,
        speed: Float
    ) {
        val completion = CompletableDeferred<Boolean>()
        var mediaPlayer: MediaPlayer? = null
        var tempFile: java.io.File? = null
        try {
            // Write compressed bytes to a seekable temp cache file before MediaPlayer.prepare()
            // so Android's media extractor never hits "Prepare failed.: status=0x1" on custom MediaDataSource.
            val cacheFile = java.io.File.createTempFile("vocalab_play_", ".audio", appContext.cacheDir)
            cacheFile.writeBytes(audioBytes)
            tempFile = cacheFile

            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(cacheFile.absolutePath)
                setOnCompletionListener { completion.complete(true) }
                setOnErrorListener { _, what, extra ->
                    Log.w(TAG, "MediaPlayer error what=$what extra=$extra")
                    completion.complete(false)
                    true
                }
                prepare()
            }
            mediaPlayer = mp
            withContext(Dispatchers.Main.immediate) {
                activeMediaPlayer = mp
                activeMediaPlayerCompletion = completion

                if (speed != 1.0f) {
                    runCatching {
                        mp.playbackParams = PlaybackParams()
                            .setSpeed(speed)
                            .setPitch(1.0f)
                    }.onFailure { err ->
                        Log.w(TAG, "MediaPlayer PlaybackParams speed=$speed unavailable", err)
                    }
                }
                if (!mp.isPlaying) {
                    mp.start()
                }
            }
            val ok = completion.await()
            if (!ok && currentCoroutineContext().isActive) {
                throw IllegalStateException("音频解码异常")
            }
        } finally {
            if (activeMediaPlayerCompletion === completion) {
                activeMediaPlayerCompletion = null
            }
            try {
                mediaPlayer?.stop()
            } catch (_: Exception) {
            }
            try {
                mediaPlayer?.release()
            } catch (_: Exception) {
            }
            if (activeMediaPlayer === mediaPlayer) {
                activeMediaPlayer = null
            }
            runCatching { tempFile?.delete() }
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
        val token = begin(key, onError) ?: return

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
                releaseTrackQuietly(track)
                main.post { finish(token) }
                onFinally()
            }
        }
    }

    private suspend fun buildStartedTrack(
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
        try {
            withContext(Dispatchers.Main.immediate) {
                activeTrack = track
                runCatching { track.setVolume(AudioTrack.getMaxVolume()) }
                track.play()
            }
        } catch (e: Exception) {
            track.release()
            throw e
        }
        return track to minBuf
    }

    private fun releaseTrackQuietly(track: AudioTrack?) {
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
    }

    fun speakWithDeviceTts(
        key: String,
        text: String,
        accent: AccentType,
        slowMode: Boolean,
        onError: (String) -> Unit
    ) {
        val engine = deviceTts
        if (engine == null || !ttsReady) {
            onError("系统本地语音引擎尚未就绪，请稍后再试。")
            return
        }
        val locale = if (accent == AccentType.UK) Locale.UK else Locale.US
        engine.language = locale
        engine.setSpeechRate(if (slowMode) 0.78f else 0.96f)
        val token = begin(key, onError) ?: return
        val id = java.util.UUID.randomUUID().toString()
        utterance = id
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        if (result == TextToSpeech.ERROR) {
            finish(token)
            onError("系统本地朗读启动失败。")
        }
    }

    fun stop() {
        utterance = null
        lease?.let(::finish)
        preparationJob?.cancel()
        preparationJob = null
        playJob?.cancel()
        playJob = null
        try {
            activeTrack?.pause()
            activeTrack?.flush()
            activeTrack?.stop()
        } catch (_: Exception) {
        }
        try {
            activeMediaPlayerCompletion?.complete(false)
            activeMediaPlayerCompletion = null
            activeMediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            activeMediaPlayer?.release()
        } catch (_: Exception) {
        }
        activeMediaPlayer = null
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
