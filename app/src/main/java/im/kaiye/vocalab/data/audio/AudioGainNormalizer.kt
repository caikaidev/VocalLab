package im.kaiye.vocalab.data.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure PCM-16LE gain & loudness normalization DSP helpers.
 *
 * - [applyRecordingGain]: lifts typically quiet Android VOICE_RECOGNITION microphone captures
 *   toward a clean conversational level (~ -16 dBFS active speech RMS) before WAV encoding.
 * - [normalizePlaybackLoudness]: normalizes recorded user audio at playback time toward
 *   TTS-comparable speech loudness (~ -13.5 dBFS active speech RMS) so both new and legacy
 *   saved recordings sound clear beside TTS reference audio without clipping or boosting silence.
 */
internal object AudioGainNormalizer {

    private const val FULL_SCALE = 32767.0
    private const val SILENCE_PEAK_THRESHOLD = 180.0       // ~ -45 dBFS
    private const val ACTIVE_FRAME_RMS_FLOOR = 200.0       // ~ -44 dBFS
    private const val RECORDING_TARGET_RMS = 5190.0        // ~ -16.0 dBFS
    private const val PLAYBACK_TARGET_RMS = 6920.0         // ~ -13.5 dBFS
    private const val MAX_RECORDING_GAIN = 6.0             // +15.5 dB
    private const val MAX_PLAYBACK_GAIN = 8.0              // +18.0 dB
    private const val MIN_PLAYBACK_GAIN = 0.65             // -3.7 dB
    private const val SOFT_KNEE_START = 0.85 * FULL_SCALE
    private const val SOFT_KNEE_CEILING = 0.94 * FULL_SCALE

    fun applyRecordingGain(
        pcmBytes: ByteArray,
        sampleRateHz: Int = 16_000
    ): ByteArray = processPcm16(
        pcmBytes = pcmBytes,
        sampleRateHz = sampleRateHz,
        targetRms = RECORDING_TARGET_RMS,
        minGain = 1.0,
        maxGain = MAX_RECORDING_GAIN
    )

    fun normalizePlaybackLoudness(
        pcmBytes: ByteArray,
        sampleRateHz: Int = 16_000
    ): ByteArray = processPcm16(
        pcmBytes = pcmBytes,
        sampleRateHz = sampleRateHz,
        targetRms = PLAYBACK_TARGET_RMS,
        minGain = MIN_PLAYBACK_GAIN,
        maxGain = MAX_PLAYBACK_GAIN
    )

    internal fun computeActiveRmsAndPeak(
        samples: DoubleArray,
        sampleRateHz: Int
    ): Pair<Double, Double> {
        if (samples.isEmpty()) return 0.0 to 0.0
        var peak = 0.0
        var totalSq = 0.0
        for (s in samples) {
            val a = abs(s)
            if (a > peak) peak = a
            totalSq += s * s
        }
        val overallRms = sqrt(totalSq / samples.size)
        val frameSize = (sampleRateHz / 50).coerceIn(80, 1600) // ~20 ms frame
        var activeSqSum = 0.0
        var activeSampleCount = 0
        var start = 0
        while (start < samples.size) {
            val end = min(start + frameSize, samples.size)
            var frameSq = 0.0
            for (i in start until end) {
                val v = samples[i]
                frameSq += v * v
            }
            val frameLen = end - start
            val frameRms = sqrt(frameSq / frameLen)
            if (frameRms >= ACTIVE_FRAME_RMS_FLOOR) {
                activeSqSum += frameSq
                activeSampleCount += frameLen
            }
            start = end
        }
        val effectiveRms = if (activeSampleCount > 0) {
            sqrt(activeSqSum / activeSampleCount)
        } else {
            overallRms
        }
        return effectiveRms to peak
    }

    internal fun softLimit(sample: Double): Double {
        val absVal = abs(sample)
        if (absVal <= SOFT_KNEE_START) return sample
        val headroom = SOFT_KNEE_CEILING - SOFT_KNEE_START
        val excess = (absVal - SOFT_KNEE_START) / headroom
        val limited = SOFT_KNEE_START + headroom * tanh(excess)
        return if (sample < 0.0) -limited else limited
    }

    private fun processPcm16(
        pcmBytes: ByteArray,
        sampleRateHz: Int,
        targetRms: Double,
        minGain: Double,
        maxGain: Double
    ): ByteArray {
        val sampleCount = pcmBytes.size / 2
        if (sampleCount <= 0) return pcmBytes

        val inBuf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        val samples = DoubleArray(sampleCount)
        var sum = 0.0
        for (i in 0 until sampleCount) {
            val v = inBuf.getShort(i * 2).toDouble()
            samples[i] = v
            sum += v
        }
        // Remove microphone DC bias before measuring energy / applying gain
        val mean = sum / sampleCount
        for (i in 0 until sampleCount) {
            samples[i] -= mean
        }

        val (activeRms, peak) = computeActiveRmsAndPeak(samples, sampleRateHz)
        if (peak < SILENCE_PEAK_THRESHOLD || activeRms <= 1e-6) {
            return pcmBytes
        }

        val desiredGain = (targetRms / activeRms).coerceIn(minGain, maxGain)
        // Allow gentle soft limiting on rare plosives without squashing the entire waveform
        val peakSafeGain = (FULL_SCALE * 1.35) / peak
        val effectiveGain = min(desiredGain, peakSafeGain).coerceIn(minGain, maxGain)

        if (abs(effectiveGain - 1.0) < 0.03 && abs(mean) < 32.0) {
            return pcmBytes
        }

        val outBytes = pcmBytes.copyOf()
        val outBuf = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            val boosted = softLimit(samples[i] * effectiveGain)
            val clamped = boosted.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            outBuf.putShort(i * 2, clamped.toShort())
        }
        return outBytes
    }
}
