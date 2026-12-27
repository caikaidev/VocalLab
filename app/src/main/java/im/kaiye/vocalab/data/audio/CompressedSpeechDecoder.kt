package im.kaiye.vocalab.data.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream

/** Decode short cached speech clips locally only when we need to insert pauses. */
internal suspend fun decodeSpeech(bytes: ByteArray): ParsedPcm {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(ByteArrayMediaDataSource(bytes))
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        extractor.selectTrack(track)
        val input = extractor.getTrackFormat(track)
        val codec = MediaCodec.createDecoderByType(input.getString(MediaFormat.KEY_MIME)!!)
        try {
            codec.configure(input, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            val pcm = ByteArrayOutputStream()
            var ended = false
            var idle = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!ended) {
                    val id = codec.dequeueInputBuffer(10_000)
                    if (id >= 0) {
                        val size = extractor.readSampleData(codec.getInputBuffer(id)!!, 0)
                        ended = size < 0
                        if (ended) {
                            codec.queueInputBuffer(id, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        } else {
                            codec.queueInputBuffer(id, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                        idle = 0
                    }
                }
                val id = codec.dequeueOutputBuffer(info, 10_000)
                if (id < 0) {
                    check(++idle < 300) { "音频解码超时" }
                    continue
                }
                idle = 0
                if (info.size > 0) {
                    check(pcm.size() + info.size <= 32 * 1024 * 1024) { "音频过长" }
                    val block = ByteArray(info.size)
                    codec.getOutputBuffer(id)!!.get(block)
                    pcm.write(block)
                }
                codec.releaseOutputBuffer(id, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            val format = codec.outputFormat
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            check(pcm.size() > 0 && channels in 1..2)
            check(!format.containsKey(MediaFormat.KEY_PCM_ENCODING) ||
                format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
            return ParsedPcm(pcm.toByteArray(), format.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels)
        } finally {
            codec.release()
        }
    } finally {
        extractor.release()
    }
}
