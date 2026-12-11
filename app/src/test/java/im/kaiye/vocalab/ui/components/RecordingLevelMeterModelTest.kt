package im.kaiye.vocalab.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingLevelMeterModelTest {

    @Test
    fun `normalizeRecordingAmplitude maps noise floor and below to zero and max to one`() {
        assertEquals(0f, normalizeRecordingAmplitude(0f), 1e-6f)
        assertEquals(0f, normalizeRecordingAmplitude(0.02f), 1e-6f)
        assertEquals(0f, normalizeRecordingAmplitude(RECORDING_LEVEL_NOISE_FLOOR), 1e-6f)
        assertEquals(1f, normalizeRecordingAmplitude(1f), 1e-6f)
        assertEquals(1f, normalizeRecordingAmplitude(1.5f), 1e-6f)
        assertEquals(0f, normalizeRecordingAmplitude(-0.3f), 1e-6f)
        assertEquals(0f, normalizeRecordingAmplitude(Float.NaN), 1e-6f)
        assertEquals(0f, normalizeRecordingAmplitude(Float.POSITIVE_INFINITY), 1e-6f)
    }

    @Test
    fun `normalizeRecordingAmplitude is strictly monotonic across speech range`() {
        val samples = listOf(0.04f, 0.10f, 0.25f, 0.50f, 0.75f, 1.0f)
        val normalized = samples.map { normalizeRecordingAmplitude(it) }
        for (i in 1 until normalized.size) {
            assertTrue(
                "Expected normalized[${i}] (${normalized[i]}) > normalized[${i - 1}] (${normalized[i - 1]})",
                normalized[i] > normalized[i - 1]
            )
        }
    }

    @Test
    fun `smoothRecordingLevel rises faster on attack than it decays on release`() {
        val attackStep = smoothRecordingLevel(
            previousLevel = 0.0f,
            targetLevel = 1.0f,
            isRecording = true
        )
        val releaseDrop = 1.0f - smoothRecordingLevel(
            previousLevel = 1.0f,
            targetLevel = 0.0f,
            isRecording = true
        )

        assertEquals(RECORDING_LEVEL_ATTACK_ALPHA, attackStep, 1e-5f)
        assertEquals(RECORDING_LEVEL_RELEASE_ALPHA, releaseDrop, 1e-5f)
        assertTrue(
            "Attack step ($attackStep) should exceed release drop ($releaseDrop)",
            attackStep > releaseDrop
        )
    }

    @Test
    fun `smoothRecordingLevel resets immediately to zero when recording stops`() {
        val stopped = smoothRecordingLevel(
            previousLevel = 0.85f,
            targetLevel = 0.90f,
            isRecording = false
        )
        assertEquals(0f, stopped, 1e-6f)
    }

    @Test
    fun `smoothRecordingLevel avoids abrupt jumps and converges smoothly toward steady target`() {
        var level = 0f
        repeat(8) {
            val next = smoothRecordingLevel(level, targetLevel = 0.8f, isRecording = true)
            assertTrue("Level should advance smoothly without overshoot", next in level..0.8f)
            level = next
        }
        assertTrue("Level should converge close to 0.8f after 8 frames, got $level", level > 0.78f)
    }

    @Test
    fun `smoothRecordingLevel snaps tiny release tail to exact zero`() {
        val snapped = smoothRecordingLevel(
            previousLevel = 0.0005f,
            targetLevel = 0f,
            isRecording = true
        )
        assertEquals(0f, snapped, 1e-6f)
    }

    @Test
    fun `advanceRecordingLevelHistory shifts left and clears all bars when recording stops`() {
        val initial = resetRecordingLevelHistory(barCount = 5)
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f), initial)

        val step1 = advanceRecordingLevelHistory(initial, nextLevel = 0.3f, isRecording = true)
        assertEquals(listOf(0f, 0f, 0f, 0f, 0.3f), step1)

        val step2 = advanceRecordingLevelHistory(step1, nextLevel = 0.7f, isRecording = true)
        assertEquals(listOf(0f, 0f, 0f, 0.3f, 0.7f), step2)

        val cleared = advanceRecordingLevelHistory(step2, nextLevel = 0.9f, isRecording = false)
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f), cleared)
    }

    @Test
    fun `computeWaveformBarFraction returns zero when not recording and symmetric envelope when recording`() {
        val barCount = RECORDING_LEVEL_DEFAULT_BAR_COUNT
        for (i in 0 until barCount) {
            assertEquals(
                0f,
                computeWaveformBarFraction(
                    barLevel = 0.8f,
                    barIndex = i,
                    barCount = barCount,
                    isRecording = false
                ),
                1e-6f
            )
        }

        val edgeLeft = computeWaveformBarFraction(0.8f, 0, barCount, isRecording = true)
        val edgeRight = computeWaveformBarFraction(0.8f, barCount - 1, barCount, isRecording = true)
        val center = computeWaveformBarFraction(0.8f, barCount / 2, barCount, isRecording = true)

        assertEquals(edgeLeft, edgeRight, 1e-5f)
        assertTrue("Center bar ($center) should be taller than edge bar ($edgeLeft)", center > edgeLeft)
        assertTrue(center in RECORDING_LEVEL_MIN_BAR_FRACTION..RECORDING_LEVEL_MAX_BAR_FRACTION)
    }
}
