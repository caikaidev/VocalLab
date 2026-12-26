package im.kaiye.vocalab.data.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class PcmSpeechPlayer {
    @Volatile private var activeTrack: AudioTrack? = null

    fun stop() {
        activeTrack?.let { track ->
            runCatching {
                track.pause()
                track.flush()
                track.stop()
            }
        }
    }

    suspend fun play(
        audioBytes: ByteArray,
        mimeType: String,
        tokens: List<KaraokeWordToken>,
        speed: SpeechSpeed,
        chunks: List<String> = emptyList(),
        normalize: Boolean = false,
        onWordProgress: ((Int, Float) -> Unit)? = null
    ) = withContext(Dispatchers.IO) {
        val source = if (isCompressedAudio(audioBytes, mimeType)) {
            decodeSpeech(audioBytes)
        } else extractPcmPayload(audioBytes, mimeType)
        val audio = if (normalize) source.copy(
            pcmBytes = AudioGainNormalizer.normalizePlaybackLoudness(source.pcmBytes, source.sampleRate)
        ) else source
        val (parsed, timings) = audio.pace(tokens, chunks, speed)
        val totalFrames = parsed.frames
        val baseDurationMs = parsed.millis(totalFrames).coerceAtLeast(1L)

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

        var track: AudioTrack? = null
        var progressJob: Job? = null
        try {
            val built = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(parsed.sampleRate)
                        .setChannelMask(channelMask)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(minBuf * 2)
                .build()

            if (speed == SpeechSpeed.SLOW) {
                runCatching {
                    built.playbackParams = PlaybackParams().setSpeed(speed.rate).setPitch(1f)
                }.onFailure { Log.w("PcmSpeechPlayer", "Using original pitch and rate with pauses", it) }
            }

            track = built
            withContext(Dispatchers.Main.immediate) {
                activeTrack = built
                built.play()
            }

            // Follow rendered frames even while the output device buffers or stalls.
            if (onWordProgress != null) progressJob = launch {
                while (isActive) {
                    val headFrames = runCatching { built.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrNull() ?: break
                    val mediaPosMs = ((headFrames * 1000L) / parsed.sampleRate).coerceIn(0L, baseDurationMs)
                    val wordIdx = resolveActiveWordIndex(timings, mediaPosMs)
                    val progress = (mediaPosMs.toFloat() / baseDurationMs.toFloat()).coerceIn(0f, 1f)
                    onWordProgress(wordIdx, progress)
                    delay(16L)
                }
            }

            val pcm = parsed.pcmBytes
            var offset = 0
            while (offset < pcm.size && currentCoroutineContext().isActive) {
                val toWrite = minOf(minBuf, pcm.size - offset)
                val written = built.write(pcm, offset, toWrite)
                if (written <= 0) break
                offset += written
            }

            // Wait until AudioTrack drains remaining buffered frames so last words finish highlighting.
            var drainWaitMs = 0L
            while (currentCoroutineContext().isActive && drainWaitMs < 4000L) {
                val headFrames = runCatching { built.playbackHeadPosition.toLong() and 0xFFFFFFFFL }
                    .getOrDefault(totalFrames.toLong())
                if (headFrames >= totalFrames - parsed.sampleRate / 25) break
                delay(24L)
                drainWaitMs += 24L
            }
            if (currentCoroutineContext().isActive) {
                progressJob?.cancelAndJoin()
                onWordProgress?.invoke(tokens.lastIndex, 1f)
            }
        } finally {
            progressJob?.cancel()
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
    }
}

internal fun extractPcmPayload(bytes: ByteArray, mimeType: String): ParsedPcm {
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
