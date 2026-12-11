package im.kaiye.vocalab.ui.components

import kotlin.math.ceil

const val RECORDING_COUNTDOWN_WARNING_SECONDS = 10

/**
 * Whole seconds left before the recorder auto-stops, or null while still outside the
 * final [warningWindowSec] window (or when inputs are invalid).
 */
fun recordingCountdownSecondsRemaining(
    elapsedSec: Float,
    maxSec: Float,
    warningWindowSec: Int = RECORDING_COUNTDOWN_WARNING_SECONDS
): Int? {
    if (!elapsedSec.isFinite() || !maxSec.isFinite() || maxSec <= 0f) return null
    val remaining = (maxSec - elapsedSec.coerceAtLeast(0f)).coerceAtLeast(0f)
    if (remaining > warningWindowSec) return null
    return ceil(remaining.toDouble()).toInt()
}

fun recordingCountdownLabel(
    elapsedSec: Float,
    maxSec: Float,
    actionZh: String
): String? = recordingCountdownSecondsRemaining(elapsedSec, maxSec)?.let { remaining ->
    "还剩 $remaining 秒$actionZh"
}
