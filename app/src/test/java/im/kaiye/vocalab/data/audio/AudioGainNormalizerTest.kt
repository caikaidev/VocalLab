package im.kaiye.vocalab.data.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class AudioGainNormalizerTest {

    private fun sinePcm16(
        amplitude: Double,
        durationSec: Double = 0.5,
        sampleRateHz: Int = 16_000,
        dcOffset: Double = 0.0,
        leadingSilenceSec: Double = 0.0
    ): ByteArray {
        val leadSamples = (leadingSilenceSec * sampleRateHz).toInt()
        val toneSamples = (durationSec * sampleRateHz).toInt()
        val total = leadSamples + toneSamples
        val bytes = ByteArray(total * 2)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until total) {
            val v = if (i < leadSamples) {
                dcOffset
            } else {
                dcOffset + amplitude * sin(2.0 * PI * 440.0 * (i - leadSamples) / sampleRateHz)
            }
            val sample = v.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            buf.putShort(i * 2, sample)
        }
        return bytes
    }

    private fun measureRmsAndPeak(pcmBytes: ByteArray): Pair<Double, Int> {
        val count = pcmBytes.size / 2
        val buf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        var sumSq = 0.0
        var peak = 0
        for (i in 0 until count) {
            val s = buf.getShort(i * 2).toInt()
            val a = abs(s)
            if (a > peak) peak = a
            sumSq += s.toDouble() * s.toDouble()
        }
        return sqrt(sumSq / count.coerceAtLeast(1)) to peak
    }

    @Test
    fun applyRecordingGain_liftsQuietSpeechWithoutClipping() {
        // Quiet raw VOICE_RECOGNITION capture (~1400 peak, ~990 RMS)
        val quietPcm = sinePcm16(amplitude = 1400.0)
        val (beforeRms, _) = measureRmsAndPeak(quietPcm)

        val boosted = AudioGainNormalizer.applyRecordingGain(quietPcm)
        val (afterRms, afterPeak) = measureRmsAndPeak(boosted)

        assertTrue("Expected significant gain lift: before=$beforeRms after=$afterRms", afterRms > beforeRms * 3.0)
        assertTrue("Expected target conversational RMS around 5190, got $afterRms", afterRms in 4200.0..6200.0)
        assertTrue("Must stay cleanly below hard clip ceiling, peak=$afterPeak", afterPeak < 31_500)
    }

    @Test
    fun normalizePlaybackLoudness_normalizesLegacyQuietRecordingToTtsLevel() {
        val quietLegacy = sinePcm16(amplitude = 1200.0)
        val (beforeRms, _) = measureRmsAndPeak(quietLegacy)

        val normalized = AudioGainNormalizer.normalizePlaybackLoudness(quietLegacy)
        val (afterRms, afterPeak) = measureRmsAndPeak(normalized)

        assertTrue("Playback loudness should boost quiet legacy clip: before=$beforeRms after=$afterRms", afterRms > beforeRms * 4.0)
        assertTrue("Expected playback RMS near 6920, got $afterRms", afterRms in 5500.0..8200.0)
        assertTrue("Peak must stay safe under soft limiter, peak=$afterPeak", afterPeak <= 31_500)
    }

    @Test
    fun silenceOrNoiseFloor_isNotAmplified() {
        val quietNoise = sinePcm16(amplitude = 80.0)
        val afterRecord = AudioGainNormalizer.applyRecordingGain(quietNoise)
        val afterPlayback = AudioGainNormalizer.normalizePlaybackLoudness(quietNoise)

        assertEquals(quietNoise.toList(), afterRecord.toList())
        assertEquals(quietNoise.toList(), afterPlayback.toList())
    }

    @Test
    fun dcOffsetIsRemovedBeforeGainAndActiveFramesIgnoreLeadingSilence() {
        // Long leading silence + quiet active speech with DC offset
        val withSilenceAndDc = sinePcm16(
            amplitude = 1500.0,
            durationSec = 0.4,
            dcOffset = 900.0,
            leadingSilenceSec = 0.8
        )
        val processed = AudioGainNormalizer.applyRecordingGain(withSilenceAndDc)
        val buf = ByteBuffer.wrap(processed).order(ByteOrder.LITTLE_ENDIAN)
        // Check leading silence region has near-zero mean after DC removal
        var leadSum = 0.0
        val leadCount = (0.8 * 16_000).toInt()
        for (i in 0 until leadCount) {
            leadSum += buf.getShort(i * 2).toDouble()
        }
        val leadMean = abs(leadSum / leadCount)
        assertTrue("DC offset should be removed, remaining mean=$leadMean", leadMean < 40.0)
    }

    @Test
    fun softLimiter_preventsHardWraparoundOnLoudPlosives() {
        val loudSpike = sinePcm16(amplitude = 30_000.0)
        val normalized = AudioGainNormalizer.normalizePlaybackLoudness(loudSpike)
        val (_, peak) = measureRmsAndPeak(normalized)
        assertTrue("Soft limiter must cap peak cleanly, got $peak", peak <= 31_000)
    }
}
