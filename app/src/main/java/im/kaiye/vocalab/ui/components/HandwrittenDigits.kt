package im.kaiye.vocalab.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToLong

const val HANDWRITTEN_REVEAL_START_OFFSET_MS = 150L
const val HANDWRITTEN_DIGIT_GAP_MS = 80L
const val HANDWRITTEN_STROKE_GAP_MS = 40L
const val HANDWRITTEN_SINGLE_DIGIT_DURATION_MS = 420L
const val HANDWRITTEN_TWO_DIGIT_DURATION_MS = 360L
const val HANDWRITTEN_THREE_DIGIT_DURATION_MS = 240L

private const val TWO_DIGIT_KERNING_RATIO = 0.14f
private const val THREE_DIGIT_KERNING_RATIO = 0.10f

/**
 * Normalized coordinate point inside a digit's [0f, 1f] x [0f, 1f] glyph box.
 */
@Immutable
data class NormalizedStrokePoint(
    val x: Float,
    val y: Float
)

/**
 * Single continuous handwritten pen stroke expressed as an ordered polyline in normalized space.
 */
@Immutable
data class HandwrittenStroke(
    val points: List<NormalizedStrokePoint>
)

fun HandwrittenStroke.normalizedLength(): Float {
    if (points.size < 2) return 0f
    var sum = 0f
    for (i in 0 until points.lastIndex) {
        val dx = points[i + 1].x - points[i].x
        val dy = points[i + 1].y - points[i].y
        sum += hypot(dx, dy)
    }
    return sum
}

/**
 * Handwritten glyph definition for a single decimal digit ('0'..'9').
 * [widthRatio] defines the glyph box width relative to its height.
 */
@Immutable
data class HandwrittenDigitGlyph(
    val digit: Char,
    val widthRatio: Float,
    val strokes: List<HandwrittenStroke>
)

@Immutable
data class ScheduledStroke(
    val digitIndex: Int,
    val strokeIndex: Int,
    val startMs: Long,
    val endMs: Long
) {
    fun progressAt(elapsedMs: Float): Float {
        val duration = (endMs - startMs).coerceAtLeast(1L).toFloat()
        return ((elapsedMs - startMs) / duration).coerceIn(0f, 1f)
    }
}

@Immutable
data class HandwrittenScoreTimeline(
    val score: Int,
    val glyphs: List<HandwrittenDigitGlyph>,
    val scheduledStrokes: List<ScheduledStroke>,
    val totalDurationMs: Long
)

private fun strokeOf(vararg coords: Pair<Float, Float>): HandwrittenStroke =
    HandwrittenStroke(coords.map { (x, y) -> NormalizedStrokePoint(x, y) })

/**
 * Hand-authored stroke trajectories for digits 0-9 following natural handwritten stroke order:
 * - Single-stroke digits: 0, 1, 2, 3, 6, 7, 9
 * - Two-stroke digits: 4 (diagonal + crossbar, vertical stem), 5 (stem + belly, top bar),
 *   8 (upper loop, fuller lower loop)
 */
val HandwrittenDigitGlyphs: Map<Char, HandwrittenDigitGlyph> = mapOf(
    '0' to HandwrittenDigitGlyph(
        digit = '0',
        widthRatio = 0.60f,
        strokes = listOf(
            strokeOf(
                0.58f to 0.11f,
                0.42f to 0.10f,
                0.24f to 0.20f,
                0.14f to 0.42f,
                0.14f to 0.64f,
                0.24f to 0.82f,
                0.46f to 0.90f,
                0.70f to 0.84f,
                0.84f to 0.66f,
                0.86f to 0.42f,
                0.78f to 0.20f,
                0.60f to 0.11f,
                0.50f to 0.12f
            )
        )
    ),
    '1' to HandwrittenDigitGlyph(
        digit = '1',
        widthRatio = 0.42f,
        strokes = listOf(
            strokeOf(
                0.24f to 0.27f,
                0.42f to 0.18f,
                0.56f to 0.10f,
                0.56f to 0.12f,
                0.54f to 0.34f,
                0.51f to 0.62f,
                0.48f to 0.90f
            )
        )
    ),
    '2' to HandwrittenDigitGlyph(
        digit = '2',
        widthRatio = 0.60f,
        strokes = listOf(
            strokeOf(
                0.18f to 0.27f,
                0.28f to 0.14f,
                0.50f to 0.10f,
                0.74f to 0.15f,
                0.84f to 0.28f,
                0.80f to 0.43f,
                0.64f to 0.56f,
                0.40f to 0.72f,
                0.16f to 0.88f,
                0.18f to 0.88f,
                0.46f to 0.87f,
                0.72f to 0.88f,
                0.86f to 0.86f
            )
        )
    ),
    '3' to HandwrittenDigitGlyph(
        digit = '3',
        widthRatio = 0.58f,
        strokes = listOf(
            strokeOf(
                0.20f to 0.21f,
                0.38f to 0.11f,
                0.64f to 0.11f,
                0.80f to 0.21f,
                0.78f to 0.35f,
                0.62f to 0.45f,
                0.44f to 0.48f,
                0.46f to 0.49f,
                0.70f to 0.53f,
                0.85f to 0.64f,
                0.82f to 0.79f,
                0.64f to 0.89f,
                0.38f to 0.89f,
                0.18f to 0.80f
            )
        )
    ),
    '4' to HandwrittenDigitGlyph(
        digit = '4',
        widthRatio = 0.62f,
        strokes = listOf(
            strokeOf(
                0.62f to 0.11f,
                0.46f to 0.34f,
                0.30f to 0.53f,
                0.14f to 0.65f,
                0.16f to 0.66f,
                0.48f to 0.65f,
                0.88f to 0.63f
            ),
            strokeOf(
                0.66f to 0.12f,
                0.65f to 0.38f,
                0.63f to 0.66f,
                0.61f to 0.90f
            )
        )
    ),
    '5' to HandwrittenDigitGlyph(
        digit = '5',
        widthRatio = 0.60f,
        strokes = listOf(
            strokeOf(
                0.30f to 0.14f,
                0.26f to 0.32f,
                0.23f to 0.46f,
                0.25f to 0.46f,
                0.46f to 0.41f,
                0.70f to 0.45f,
                0.84f to 0.58f,
                0.82f to 0.74f,
                0.66f to 0.87f,
                0.42f to 0.90f,
                0.20f to 0.82f
            ),
            strokeOf(
                0.30f to 0.14f,
                0.56f to 0.13f,
                0.82f to 0.12f
            )
        )
    ),
    '6' to HandwrittenDigitGlyph(
        digit = '6',
        widthRatio = 0.60f,
        strokes = listOf(
            strokeOf(
                0.72f to 0.12f,
                0.50f to 0.13f,
                0.30f to 0.26f,
                0.18f to 0.48f,
                0.15f to 0.70f,
                0.26f to 0.86f,
                0.50f to 0.90f,
                0.76f to 0.83f,
                0.86f to 0.67f,
                0.78f to 0.51f,
                0.56f to 0.45f,
                0.34f to 0.49f,
                0.18f to 0.60f
            )
        )
    ),
    '7' to HandwrittenDigitGlyph(
        digit = '7',
        widthRatio = 0.58f,
        strokes = listOf(
            strokeOf(
                0.16f to 0.14f,
                0.48f to 0.12f,
                0.84f to 0.12f,
                0.84f to 0.14f,
                0.72f to 0.34f,
                0.58f to 0.58f,
                0.44f to 0.78f,
                0.36f to 0.90f
            )
        )
    ),
    '8' to HandwrittenDigitGlyph(
        digit = '8',
        widthRatio = 0.60f,
        strokes = listOf(
            strokeOf(
                0.52f to 0.10f,
                0.32f to 0.13f,
                0.22f to 0.25f,
                0.28f to 0.39f,
                0.50f to 0.46f,
                0.72f to 0.39f,
                0.78f to 0.25f,
                0.68f to 0.13f,
                0.50f to 0.10f
            ),
            strokeOf(
                0.50f to 0.46f,
                0.26f to 0.53f,
                0.15f to 0.68f,
                0.24f to 0.84f,
                0.50f to 0.90f,
                0.76f to 0.84f,
                0.85f to 0.68f,
                0.74f to 0.53f,
                0.50f to 0.46f
            )
        )
    ),
    '9' to HandwrittenDigitGlyph(
        digit = '9',
        widthRatio = 0.60f,
        strokes = listOf(
            strokeOf(
                0.78f to 0.25f,
                0.64f to 0.12f,
                0.42f to 0.10f,
                0.22f to 0.20f,
                0.16f to 0.35f,
                0.28f to 0.49f,
                0.52f to 0.51f,
                0.74f to 0.41f,
                0.82f to 0.25f,
                0.81f to 0.29f,
                0.74f to 0.54f,
                0.60f to 0.77f,
                0.38f to 0.90f
            )
        )
    )
)

fun handwrittenGlyphFor(digit: Char): HandwrittenDigitGlyph? = HandwrittenDigitGlyphs[digit]

fun buildHandwrittenScoreTimeline(score: Int): HandwrittenScoreTimeline {
    val clamped = score.coerceIn(0, 100)
    val glyphs = clamped.toString().mapNotNull { HandwrittenDigitGlyphs[it] }
    val perDigitDurationMs = when (glyphs.size) {
        1 -> HANDWRITTEN_SINGLE_DIGIT_DURATION_MS
        2 -> HANDWRITTEN_TWO_DIGIT_DURATION_MS
        else -> HANDWRITTEN_THREE_DIGIT_DURATION_MS
    }

    val scheduled = mutableListOf<ScheduledStroke>()
    var cursorMs = 0L

    glyphs.forEachIndexed { digitIndex, glyph ->
        if (digitIndex > 0) {
            cursorMs += HANDWRITTEN_DIGIT_GAP_MS
        }
        val strokes = glyph.strokes
        val internalGapTotal = (strokes.size - 1).coerceAtLeast(0) * HANDWRITTEN_STROKE_GAP_MS
        val drawBudgetMs = (perDigitDurationMs - internalGapTotal).coerceAtLeast(strokes.size * 40L)
        val lengths = strokes.map { it.normalizedLength().coerceAtLeast(0.01f) }
        val totalLength = lengths.sum().coerceAtLeast(0.01f)
        var allocatedMs = 0L

        strokes.forEachIndexed { strokeIndex, _ ->
            if (strokeIndex > 0) {
                cursorMs += HANDWRITTEN_STROKE_GAP_MS
            }
            val strokeDurationMs = if (strokeIndex == strokes.lastIndex) {
                (drawBudgetMs - allocatedMs).coerceAtLeast(1L)
            } else {
                (drawBudgetMs * (lengths[strokeIndex] / totalLength))
                    .roundToLong()
                    .coerceAtLeast(1L)
            }
            allocatedMs += strokeDurationMs
            scheduled += ScheduledStroke(
                digitIndex = digitIndex,
                strokeIndex = strokeIndex,
                startMs = cursorMs,
                endMs = cursorMs + strokeDurationMs
            )
            cursorMs += strokeDurationMs
        }
    }

    return HandwrittenScoreTimeline(
        score = clamped,
        glyphs = glyphs,
        scheduledStrokes = scheduled,
        totalDurationMs = cursorMs
    )
}

internal fun isSystemReducedMotionEnabled(context: Context): Boolean {
    val scale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
    }.getOrDefault(1f)
    return scale <= 0f
}

private class HandwrittenStrokeRenderCache(
    val fullPath: Path = Path(),
    val pathMeasure: PathMeasure = PathMeasure(),
    var totalLength: Float = 0f
)

private class HandwrittenScoreRenderCache {
    var score: Int = -1
    var width: Float = -1f
    var height: Float = -1f
    var strokeWidthPx: Float = -1f
    val strokeCaches: MutableList<HandwrittenStrokeRenderCache> = mutableListOf()
    val segmentPath: Path = Path()
}

private fun buildSmoothStrokePath(
    path: Path,
    stroke: HandwrittenStroke,
    originX: Float,
    originY: Float,
    glyphWidth: Float,
    glyphHeight: Float
) {
    path.reset()
    val pts = stroke.points
    if (pts.isEmpty()) return

    val firstX = originX + pts[0].x * glyphWidth
    val firstY = originY + pts[0].y * glyphHeight
    path.moveTo(firstX, firstY)

    if (pts.size == 1) return
    if (pts.size == 2) {
        path.lineTo(
            originX + pts[1].x * glyphWidth,
            originY + pts[1].y * glyphHeight
        )
        return
    }

    for (i in 1 until pts.lastIndex) {
        val cx = originX + pts[i].x * glyphWidth
        val cy = originY + pts[i].y * glyphHeight
        val nx = originX + pts[i + 1].x * glyphWidth
        val ny = originY + pts[i + 1].y * glyphHeight
        path.quadraticTo(cx, cy, (cx + nx) * 0.5f, (cy + ny) * 0.5f)
    }

    val last = pts.last()
    path.lineTo(
        originX + last.x * glyphWidth,
        originY + last.y * glyphHeight
    )
}

@Composable
fun HandwrittenScoreDigits(
    score: Int,
    progress: Float,
    color: Color,
    digitHeight: Dp,
    strokeWidth: Dp,
    modifier: Modifier = Modifier
) {
    val clampedScore = score.coerceIn(0, 100)
    val timeline = remember(clampedScore) { buildHandwrittenScoreTimeline(clampedScore) }
    val kerningRatio = if (timeline.glyphs.size >= 3) {
        THREE_DIGIT_KERNING_RATIO
    } else {
        TWO_DIGIT_KERNING_RATIO
    }
    val totalWidthRatio = remember(timeline, kerningRatio) {
        val glyphSum = timeline.glyphs.fold(0f) { acc, glyph -> acc + glyph.widthRatio }
        val gaps = (timeline.glyphs.size - 1).coerceAtLeast(0) * kerningRatio
        (glyphSum + gaps).coerceAtLeast(0.4f)
    }
    val canvasWidth = digitHeight * totalWidthRatio + strokeWidth
    val renderCache = remember { HandwrittenScoreRenderCache() }
    val clampedProgress = progress.coerceIn(0f, 1f)
    val elapsedMs = clampedProgress * timeline.totalDurationMs.toFloat()

    Canvas(
        modifier = modifier
            .size(width = canvasWidth, height = digitHeight)
            .semantics { contentDescription = "$clampedScore" }
            .testTag("handwritten_score_digits")
    ) {
        val strokePx = strokeWidth.toPx()
        if (
            renderCache.score != clampedScore ||
            renderCache.width != size.width ||
            renderCache.height != size.height ||
            renderCache.strokeWidthPx != strokePx
        ) {
            renderCache.score = clampedScore
            renderCache.width = size.width
            renderCache.height = size.height
            renderCache.strokeWidthPx = strokePx
            renderCache.strokeCaches.clear()

            val usableW = (size.width - strokePx).coerceAtLeast(1f)
            val scale = min(size.height, usableW / totalWidthRatio).coerceAtLeast(1f)
            val contentW = totalWidthRatio * scale
            val startX = (size.width - contentW) / 2f
            val topY = (size.height - scale) / 2f

            val digitLeftOffsets = FloatArray(timeline.glyphs.size)
            var xCursor = startX
            timeline.glyphs.forEachIndexed { idx, glyph ->
                digitLeftOffsets[idx] = xCursor
                xCursor += (glyph.widthRatio + kerningRatio) * scale
            }

            timeline.scheduledStrokes.forEach { scheduled ->
                val glyph = timeline.glyphs[scheduled.digitIndex]
                val stroke = glyph.strokes[scheduled.strokeIndex]
                val cache = HandwrittenStrokeRenderCache()
                buildSmoothStrokePath(
                    path = cache.fullPath,
                    stroke = stroke,
                    originX = digitLeftOffsets[scheduled.digitIndex],
                    originY = topY,
                    glyphWidth = glyph.widthRatio * scale,
                    glyphHeight = scale
                )
                cache.pathMeasure.setPath(cache.fullPath, forceClosed = false)
                cache.totalLength = cache.pathMeasure.length
                renderCache.strokeCaches.add(cache)
            }
        }

        val strokeStyle = Stroke(
            width = strokePx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        timeline.scheduledStrokes.forEachIndexed { index, scheduled ->
            val rawStrokeProgress = scheduled.progressAt(elapsedMs)
            if (rawStrokeProgress <= 0f) return@forEachIndexed
            val cache = renderCache.strokeCaches.getOrNull(index) ?: return@forEachIndexed
            if (cache.totalLength <= 0f) return@forEachIndexed

            if (rawStrokeProgress >= 1f) {
                drawPath(
                    path = cache.fullPath,
                    color = color,
                    style = strokeStyle
                )
            } else {
                val eased = FastOutSlowInEasing.transform(rawStrokeProgress)
                val stopDistance = cache.totalLength * eased
                if (stopDistance > 0.5f) {
                    renderCache.segmentPath.reset()
                    cache.pathMeasure.getSegment(
                        startDistance = 0f,
                        stopDistance = stopDistance,
                        destination = renderCache.segmentPath,
                        startWithMoveTo = true
                    )
                    drawPath(
                        path = renderCache.segmentPath,
                        color = color,
                        style = strokeStyle
                    )
                }
            }
        }
    }
}
