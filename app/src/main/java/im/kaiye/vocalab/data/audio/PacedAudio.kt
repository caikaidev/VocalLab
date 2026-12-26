package im.kaiye.vocalab.data.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class ParsedPcm(val pcmBytes: ByteArray, val sampleRate: Int, val channels: Int) {
    val frameBytes get() = channels * 2
    val frames get() = pcmBytes.size / frameBytes
    fun millis(frames: Int) = frames * 1000L / sampleRate
}

internal data class PacedAudio(val pcm: ParsedPcm, val timings: List<KaraokeWordTiming>)

/**
 * Full-sentence recordings have no word timestamps. Snap weighted boundaries to nearby
 * quiet frames, never cutting through sustained speech. Keep the cached original intact.
 * Silence is in media frames so it lasts 500 ms after pitch-preserving playback at 0.9.
 */
internal fun ParsedPcm.pace(
    tokens: List<KaraokeWordToken>,
    chunks: List<String>,
    speed: SpeechSpeed
): PacedAudio {
    val base = buildWordTimings(tokens, millis(frames))
    if (speed == SpeechSpeed.NORMAL || tokens.isEmpty()) return PacedAudio(this, base)
    val groups = speechGroups(tokens, chunks)
    if (groups.size < 2) return PacedAudio(this, base)

    val gap = (sampleRate * SPEECH_GAP_MS * speed.rate / 1000).roundToInt()
    val samples = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    val window = sampleRate / 50 // 20 ms
    fun quietFrame(target: Int, low: Int, high: Int): Int? {
        var best: Int? = null
        var score = Double.MAX_VALUE
        for (frame in low..high step (window / 4)) {
            val first = (frame - window / 2) * channels
            var sum = 0L
            for (i in first until first + window * channels) sum += abs(samples[i].toInt())
            val mean = sum.toDouble() / (window * channels)
            if (mean > 300) continue
            // Prefer the intended clause over a quieter consonant a word away.
            val distanceMs = 1000.0 * (frame - target) / sampleRate
            val cost = mean + 0.015 * distanceMs * distanceMs
            if (cost < score) {
                score = cost
                best = frame
            }
        }
        return best
    }

    val cuts = mutableListOf<Pair<Int, Int>>()
    for (group in groups.dropLast(1)) {
        val target = (base[group.last].endMs * sampleRate / 1000).toInt()
        val radius = (window / 4) * 60 // Search up to 300 ms either side.
        val low = maxOf(target - radius, (cuts.lastOrNull()?.second ?: 0) + sampleRate / 8)
        val high = minOf(target + radius, frames - sampleRate / 8)
        val cut = quietFrame(target, low, high) ?: continue
        cuts.add(group.last to cut)
    }
    if (cuts.isEmpty()) return PacedAudio(this, base)
    val output = ByteArray(pcmBytes.size + cuts.size * gap * frameBytes)
    val timings = mutableListOf<KaraokeWordTiming>()
    var firstWord = 0
    var firstFrame = 0
    for ((index, cut) in (cuts + (tokens.lastIndex to frames)).withIndex()) {
        val (lastWord, endFrame) = cut
        val offset = firstFrame + index * gap
        pcmBytes.copyInto(output, offset * frameBytes, firstFrame * frameBytes, endFrame * frameBytes)
        val startMs = millis(offset)
        val endMs = millis(endFrame + index * gap)
        val group = buildWordTimings(tokens.subList(firstWord, lastWord + 1), endMs - startMs)
        for (word in group) {
            // Extend only the final word through the silence. The following capsule starts
            // at the exact frame where the next group begins.
            val end = if (word.wordIndex == lastWord && index < cuts.size) {
                millis(endFrame + (index + 1) * gap)
            } else startMs + word.endMs
            timings.add(word.copy(startMs = startMs + word.startMs, endMs = end))
        }
        firstWord = lastWord + 1
        firstFrame = endFrame
    }
    return PacedAudio(copy(pcmBytes = output), timings)
}
