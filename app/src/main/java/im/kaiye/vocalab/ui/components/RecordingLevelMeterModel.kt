package im.kaiye.vocalab.ui.components

import kotlin.math.abs
import kotlin.math.pow

const val RECORDING_LEVEL_NOISE_FLOOR = 0.04f
const val RECORDING_LEVEL_ATTACK_ALPHA = 0.45f
const val RECORDING_LEVEL_RELEASE_ALPHA = 0.18f
const val RECORDING_LEVEL_PERCEPTUAL_EXPONENT = 0.7f
const val RECORDING_LEVEL_MIN_BAR_FRACTION = 0.14f
const val RECORDING_LEVEL_MAX_BAR_FRACTION = 0.96f
const val RECORDING_LEVEL_DEFAULT_BAR_COUNT = 15
private const val RECORDING_LEVEL_ZERO_EPSILON = 0.001f

/**
 * Normalizes raw RMS amplitude from [im.kaiye.vocalab.data.audio.AudioRecorderManager]
 * (typically 0.04..1.0 during recording, 0.0 when idle/stopped) into a perceptual [0f, 1f] level.
 */
fun normalizeRecordingAmplitude(
    rawAmplitude: Float,
    noiseFloor: Float = RECORDING_LEVEL_NOISE_FLOOR
): Float {
    if (!rawAmplitude.isFinite()) return 0f
    val clampedFloor = if (noiseFloor.isFinite()) noiseFloor.coerceIn(0f, 0.95f) else RECORDING_LEVEL_NOISE_FLOOR
    val clamped = rawAmplitude.coerceIn(0f, 1f)
    if (clamped <= clampedFloor) return 0f
    val linear = ((clamped - clampedFloor) / (1f - clampedFloor)).coerceIn(0f, 1f)
    return linear.toDouble().pow(RECORDING_LEVEL_PERCEPTUAL_EXPONENT.toDouble()).toFloat().coerceIn(0f, 1f)
}

/**
 * Applies asymmetric attack/release exponential moving average smoothing to avoid abrupt jumps
 * and flickering while remaining responsive to speech onset. Resets to 0f when not recording.
 */
fun smoothRecordingLevel(
    previousLevel: Float,
    targetLevel: Float,
    isRecording: Boolean,
    attackAlpha: Float = RECORDING_LEVEL_ATTACK_ALPHA,
    releaseAlpha: Float = RECORDING_LEVEL_RELEASE_ALPHA
): Float {
    if (!isRecording) return 0f
    val prev = if (previousLevel.isFinite()) previousLevel.coerceIn(0f, 1f) else 0f
    val target = if (targetLevel.isFinite()) targetLevel.coerceIn(0f, 1f) else 0f
    val alpha = if (target >= prev) {
        attackAlpha.coerceIn(0f, 1f)
    } else {
        releaseAlpha.coerceIn(0f, 1f)
    }
    val smoothed = prev + alpha * (target - prev)
    if (target == 0f && smoothed < RECORDING_LEVEL_ZERO_EPSILON) return 0f
    return smoothed.coerceIn(0f, 1f)
}

fun resetRecordingLevelHistory(barCount: Int = RECORDING_LEVEL_DEFAULT_BAR_COUNT): List<Float> {
    val safeCount = barCount.coerceAtLeast(1)
    return List(safeCount) { 0f }
}

/**
 * Advances the rolling waveform bar buffer by shifting left and appending the newest smoothed level.
 * Clears all bars to 0f when recording stops.
 */
fun advanceRecordingLevelHistory(
    previousBars: List<Float>,
    nextLevel: Float,
    isRecording: Boolean,
    barCount: Int = previousBars.size.coerceAtLeast(1)
): List<Float> {
    val safeCount = barCount.coerceAtLeast(1)
    if (!isRecording) return resetRecordingLevelHistory(safeCount)
    val sanitizedNext = if (nextLevel.isFinite()) nextLevel.coerceIn(0f, 1f) else 0f
    val normalizedPrevious = when {
        previousBars.size == safeCount -> previousBars
        previousBars.size > safeCount -> previousBars.takeLast(safeCount)
        else -> List(safeCount - previousBars.size) { 0f } + previousBars
    }
    return buildList(safeCount) {
        for (i in 1 until safeCount) {
            val v = normalizedPrevious[i]
            add(if (v.isFinite()) v.coerceIn(0f, 1f) else 0f)
        }
        add(sanitizedNext)
    }
}

/**
 * Computes the rendered height fraction [0f, 1f] for a single waveform bar using a gentle
 * center-weighted envelope. Returns 0f when not recording.
 */
fun computeWaveformBarFraction(
    barLevel: Float,
    barIndex: Int,
    barCount: Int,
    isRecording: Boolean
): Float {
    if (!isRecording || barCount <= 0) return 0f
    val clampedLevel = if (barLevel.isFinite()) barLevel.coerceIn(0f, 1f) else 0f
    val center = (barCount - 1) / 2f
    val distFromCenter = if (center > 0f) abs(barIndex - center) / center else 0f
    val envelope = (1f - distFromCenter * 0.35f).coerceIn(0.65f, 1f)
    val scaled = clampedLevel * envelope
    return (RECORDING_LEVEL_MIN_BAR_FRACTION +
        scaled * (RECORDING_LEVEL_MAX_BAR_FRACTION - RECORDING_LEVEL_MIN_BAR_FRACTION))
        .coerceIn(RECORDING_LEVEL_MIN_BAR_FRACTION, RECORDING_LEVEL_MAX_BAR_FRACTION)
}
