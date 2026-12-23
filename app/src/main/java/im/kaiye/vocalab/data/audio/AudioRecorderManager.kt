package im.kaiye.vocalab.data.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

private const val TAG = "AudioRecorderManager"
private const val SAMPLE_RATE_HZ = 16_000
private const val MIN_RECORD_SECONDS = 0.25

/** Shadowing / drill recordings keep the original 30 s cap. */
const val ACCENT_MAX_RECORD_SECONDS = 30.0

/** Dialogue turns allow longer answers (e.g. 60–90 s monologue or IELTS Part 2). */
const val DIALOGUE_MAX_RECORD_SECONDS = 120.0

data class RecordedAudio(
    val wavBytes: ByteArray,
    val durationSeconds: Double
)

class AudioRecorderManager(
    private val maxRecordSeconds: Double = ACCENT_MAX_RECORD_SECONDS
) {
    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _durationSeconds = MutableStateFlow(0f)
    val durationSeconds: StateFlow<Float> = _durationSeconds.asStateFlow()

    private val _maxDurationSeconds = MutableStateFlow(maxRecordSeconds.toFloat())
    val maxDurationSeconds: StateFlow<Float> = _maxDurationSeconds.asStateFlow()

    private var recordJob: Job? = null
    private val pcmBuffer = ByteArrayOutputStream()
    private val bufferLock = Any()
    @Volatile
    private var activeRecording = false

    @SuppressLint("MissingPermission")
    fun startRecording(
        scope: CoroutineScope,
        maxDurationSeconds: Double = maxRecordSeconds,
        onMaxDurationReached: () -> Unit = {},
        onError: (String) -> Unit
    ): Boolean {
        if (activeRecording) return false
        val maxSeconds = if (maxDurationSeconds.isFinite() && maxDurationSeconds > 0.0) {
            maxDurationSeconds
        } else {
            maxRecordSeconds
        }

        val minBufSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBufSize <= 0) {
            onError("当前设备不支持 16kHz 音频录制。")
            return false
        }

        val bufferSize = (minBufSize * 2).coerceAtLeast(4096)
        val recorder = try {
            createRecorder(MediaRecorder.AudioSource.VOICE_RECOGNITION, bufferSize)
                ?: createRecorder(MediaRecorder.AudioSource.MIC, bufferSize)
        } catch (se: SecurityException) {
            Log.e(TAG, "Missing RECORD_AUDIO permission", se)
            onError("请先授予麦克风录音权限。")
            return false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create AudioRecord", e)
            onError("无法初始化麦克风：${e.localizedMessage ?: "未知错误"}")
            return false
        }

        if (recorder == null) {
            onError("麦克风初始化失败，请检查设备音频通道。")
            return false
        }

        synchronized(bufferLock) {
            pcmBuffer.reset()
        }
        _amplitude.value = 0f
        _durationSeconds.value = 0f
        _maxDurationSeconds.value = maxSeconds.toFloat()
        activeRecording = true

        recordJob = scope.launch(Dispatchers.IO) {
            val readBuffer = ShortArray(bufferSize / 2)
            val byteScratch = ByteArray(readBuffer.size * 2)
            var totalSamples = 0L
            var hitLimit = false
            val agc = runCatching {
                if (AutomaticGainControl.isAvailable()) {
                    AutomaticGainControl.create(recorder.audioSessionId)?.apply {
                        enabled = true
                    }
                } else {
                    null
                }
            }.getOrNull()
            try {
                recorder.startRecording()
                while (activeRecording && currentCoroutineContext().isActive) {
                    val readCount = recorder.read(readBuffer, 0, readBuffer.size)
                    if (readCount > 0) {
                        var sumSquares = 0.0
                        for (i in 0 until readCount) {
                            val sample = readBuffer[i]
                            sumSquares += sample.toDouble() * sample.toDouble()
                            byteScratch[i * 2] = (sample.toInt() and 0xFF).toByte()
                            byteScratch[i * 2 + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
                        }
                        synchronized(bufferLock) {
                            pcmBuffer.write(byteScratch, 0, readCount * 2)
                        }
                        totalSamples += readCount
                        val rms = sqrt(sumSquares / readCount).toFloat()
                        _amplitude.value = (rms / 8500f).coerceIn(0.04f, 1f)
                        val elapsed = totalSamples.toDouble() / SAMPLE_RATE_HZ
                        _durationSeconds.value = elapsed.toFloat()
                        if (elapsed >= maxSeconds) {
                            activeRecording = false
                            hitLimit = true
                            break
                        }
                    } else if (readCount < 0) {
                        Log.w(TAG, "AudioRecord read returned $readCount")
                        break
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Recording loop error", e)
                withContext(Dispatchers.Main) {
                    onError("录音中断：${e.localizedMessage ?: "音频读取异常"}")
                }
            } finally {
                runCatching { agc?.release() }
                try {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        recorder.stop()
                    }
                } catch (_: Exception) {
                }
                try {
                    recorder.release()
                } catch (_: Exception) {
                }
                _amplitude.value = 0f
                if (hitLimit) {
                    withContext(Dispatchers.Main) {
                        onMaxDurationReached()
                    }
                }
            }
        }
        return true
    }

    suspend fun stopRecording(): RecordedAudio? {
        activeRecording = false
        recordJob?.join()
        recordJob = null
        _amplitude.value = 0f

        val pcmBytes = synchronized(bufferLock) {
            val bytes = pcmBuffer.toByteArray()
            pcmBuffer.reset()
            bytes
        }
        val durationSec = pcmBytes.size.toDouble() / (SAMPLE_RATE_HZ * 2)
        _durationSeconds.value = 0f
        if (durationSec < MIN_RECORD_SECONDS || pcmBytes.isEmpty()) {
            return null
        }
        val gainedPcm = AudioGainNormalizer.applyRecordingGain(
            pcmBytes = pcmBytes,
            sampleRateHz = SAMPLE_RATE_HZ
        )
        return RecordedAudio(
            wavBytes = wrapPcmAsWav(gainedPcm, SAMPLE_RATE_HZ, 1, 16),
            durationSeconds = durationSec
        )
    }

    fun cancelRecording() {
        activeRecording = false
        recordJob?.cancel()
        recordJob = null
        synchronized(bufferLock) {
            pcmBuffer.reset()
        }
        _amplitude.value = 0f
        _durationSeconds.value = 0f
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(source: Int, bufferSize: Int): AudioRecord? {
        val rec = AudioRecord(
            source,
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )
        return if (rec.state == AudioRecord.STATE_INITIALIZED) {
            rec
        } else {
            rec.release()
            null
        }
    }

    private fun wrapPcmAsWav(
        pcmData: ByteArray,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val dataSize = pcmData.size
        val chunkSize = 36 + dataSize

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(chunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM subchunk size
            putShort(1) // AudioFormat = 1 (PCM)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        return header + pcmData
    }
}
