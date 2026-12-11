package im.kaiye.vocalab.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.ui.DailyUsagePoint
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalSemanticScoreColors
import im.kaiye.vocalab.ui.theme.OpticalFolioCard
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun formatCompactTokens(tokens: Long): String = when {
    tokens >= 1_000_000L -> "${"%.2f".format(tokens / 1_000_000.0)}M"
    tokens >= 1_000L -> "${"%.1f".format(tokens / 1_000.0)}K"
    else -> tokens.toString()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AnimatedScoreRing(
    score: Int,
    size: Dp = 112.dp,
    strokeWidth: Dp = 10.dp,
    modifier: Modifier = Modifier,
    animateFromZero: Boolean = false,
    revealReady: Boolean = true,
    startDelayMillis: Long = 0L,
    useHandwrittenDigits: Boolean = false,
    skipRevealSignal: Int = 0,
    onRevealAnimationComplete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val semantic = LocalSemanticScoreColors.current
    val motionScheme = MaterialTheme.motionScheme
    val clamped = score.coerceIn(0, 100)
    val band = scoreBand(clamped)
    val targetProgress = clamped / 100f
    val handwrittenTimeline = remember(clamped, useHandwrittenDigits) {
        if (useHandwrittenDigits) buildHandwrittenScoreTimeline(clamped) else null
    }
    val systemReducedMotion = isSystemReducedMotionEnabled(context)

    val progress = remember {
        Animatable(
            initialValue = if (animateFromZero && !systemReducedMotion) 0f else targetProgress,
            visibilityThreshold = 0.001f
        )
    }
    val handwrittenProgress = remember {
        Animatable(
            initialValue = if (useHandwrittenDigits && animateFromZero && !systemReducedMotion) 0f else 1f,
            visibilityThreshold = 0.001f
        )
    }
    var lastHandledSkipSignal by remember { mutableIntStateOf(skipRevealSignal) }
    val latestOnComplete by rememberUpdatedState(onRevealAnimationComplete)

    LaunchedEffect(
        clamped,
        animateFromZero,
        revealReady,
        startDelayMillis,
        useHandwrittenDigits,
        skipRevealSignal,
        systemReducedMotion
    ) {
        val motionScale = coroutineContext[MotionDurationScale]?.scaleFactor
        val reducedMotion = systemReducedMotion || (motionScale != null && motionScale <= 0f)
        val skipRequested = skipRevealSignal != lastHandledSkipSignal
        if (skipRequested) {
            lastHandledSkipSignal = skipRevealSignal
            progress.snapTo(targetProgress)
            handwrittenProgress.snapTo(1f)
            if (animateFromZero) {
                latestOnComplete?.invoke()
            }
            return@LaunchedEffect
        }

        if (animateFromZero) {
            if (reducedMotion) {
                progress.snapTo(targetProgress)
                handwrittenProgress.snapTo(1f)
                latestOnComplete?.invoke()
                return@LaunchedEffect
            }
            if (progress.value != 0f) {
                progress.snapTo(0f)
            }
            if (useHandwrittenDigits && handwrittenProgress.value != 0f) {
                handwrittenProgress.snapTo(0f)
            }
            if (!revealReady) {
                return@LaunchedEffect
            }
            if (startDelayMillis > 0L) {
                delay(startDelayMillis)
            }
            if (useHandwrittenDigits && handwrittenTimeline != null) {
                coroutineScope {
                    launch {
                        progress.animateTo(
                            targetValue = targetProgress,
                            animationSpec = motionScheme.defaultSpatialSpec()
                        )
                    }
                    launch {
                        delay(HANDWRITTEN_REVEAL_START_OFFSET_MS)
                        handwrittenProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = handwrittenTimeline.totalDurationMs.toInt().coerceAtLeast(1),
                                easing = LinearEasing
                            )
                        )
                    }
                }
            } else {
                progress.animateTo(
                    targetValue = targetProgress,
                    animationSpec = motionScheme.defaultSpatialSpec()
                )
            }
            latestOnComplete?.invoke()
        } else {
            if (useHandwrittenDigits && handwrittenProgress.value != 1f) {
                handwrittenProgress.snapTo(1f)
            }
            if (progress.value != targetProgress) {
                if (reducedMotion) {
                    progress.snapTo(targetProgress)
                } else {
                    progress.animateTo(
                        targetValue = targetProgress,
                        animationSpec = motionScheme.defaultSpatialSpec()
                    )
                }
            }
        }
    }

    val ringColor = semantic.colorFor(band.tier)
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val renderedProgress = progress.value.coerceIn(0f, 1f)
    val displayedScore = if (animateFromZero) {
        (progress.value * 100f).roundToInt().coerceIn(0, clamped)
    } else {
        (progress.value * 100f).roundToInt().coerceIn(0, 100)
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            val topLeft = Offset(strokePx / 2f, strokePx / 2f)
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = (this.size.minDimension - strokePx) / 2f

            // Subtle ambient optical halo behind the score ring
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = 0.11f * renderedProgress.coerceAtLeast(0.35f)),
                        Color.Transparent
                    ),
                    center = center,
                    radius = (this.size.minDimension * 0.56f).coerceAtLeast(1f)
                ),
                radius = this.size.minDimension * 0.56f,
                center = center
            )

            // Recessed track groove
            drawArc(
                color = trackColor.copy(alpha = 0.75f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (renderedProgress > 0.001f) {
                val sweepAngle = 360f * renderedProgress
                drawArc(
                    brush = Brush.verticalGradient(
                        0f to ringColor,
                        1f to ringColor.copy(alpha = 0.80f)
                    ),
                    startAngle = -90f,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
                // Crisp specular pin highlight at the leading edge of the arc
                val tipRad = ((-90f + sweepAngle) * PI / 180.0)
                val tipCenter = Offset(
                    x = center.x + (radius * cos(tipRad)).toFloat(),
                    y = center.y + (radius * sin(tipRad)).toFloat()
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.55f),
                    radius = (strokePx * 0.22f).coerceAtLeast(1.5f),
                    center = tipCenter
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (useHandwrittenDigits) {
                val digitCount = handwrittenTimeline?.glyphs?.size ?: clamped.toString().length
                val digitHeight = if (digitCount >= 3) size * 0.25f else size * 0.29f
                val digitStrokeWidth = if (digitCount >= 3) {
                    (strokeWidth * 0.28f).coerceIn(2.2.dp, 3.4.dp)
                } else {
                    (strokeWidth * 0.32f).coerceIn(2.4.dp, 4.dp)
                }
                HandwrittenScoreDigits(
                    score = clamped,
                    progress = handwrittenProgress.value,
                    color = ringColor,
                    digitHeight = digitHeight,
                    strokeWidth = digitStrokeWidth
                )
                Spacer(modifier = Modifier.height(2.dp))
            } else {
                Text(
                    text = "$displayedScore",
                    style = MaterialTheme.typography.displaySmall,
                    color = ringColor
                )
            }
            Text(
                text = band.labelZh,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun LiveWaveformBars(
    amplitude: Float,
    isRecording: Boolean,
    modifier: Modifier = Modifier,
    barHeight: Dp = 44.dp
) {
    val barCount = RECORDING_LEVEL_DEFAULT_BAR_COUNT
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val idleColor = MaterialTheme.colorScheme.outlineVariant

    val latestAmplitude by rememberUpdatedState(amplitude)
    var smoothedLevel by remember { mutableFloatStateOf(0f) }
    var barHistory by remember { mutableStateOf(resetRecordingLevelHistory(barCount)) }

    LaunchedEffect(isRecording) {
        if (!isRecording) {
            smoothedLevel = 0f
            barHistory = resetRecordingLevelHistory(barCount)
        } else {
            smoothedLevel = 0f
            barHistory = resetRecordingLevelHistory(barCount)
            while (true) {
                val normalized = normalizeRecordingAmplitude(latestAmplitude)
                val nextSmoothed = smoothRecordingLevel(
                    previousLevel = smoothedLevel,
                    targetLevel = normalized,
                    isRecording = true
                )
                smoothedLevel = nextSmoothed
                barHistory = advanceRecordingLevelHistory(
                    previousBars = barHistory,
                    nextLevel = nextSmoothed,
                    isRecording = true,
                    barCount = barCount
                )
                delay(50L)
            }
        }
    }

    val animatedDisplayLevel by animateFloatAsState(
        targetValue = if (isRecording) smoothedLevel else 0f,
        animationSpec = tween(durationMillis = 80, easing = FastOutSlowInEasing),
        label = "waveform_smoothed_level"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .testTag("recording_live_level_meter")
    ) {
        if (!isRecording && animatedDisplayLevel <= 0.001f) {
            return@Canvas
        }
        val totalWidth = size.width
        val totalHeight = size.height
        val midY = totalHeight / 2f
        val barWidth = (totalWidth / (barCount * 2.05f)).coerceIn(3.5.dp.toPx(), 8.dp.toPx())
        val gap = (totalWidth - barWidth * barCount) / (barCount + 1)

        // Quiet acoustic baseline filament
        drawLine(
            color = idleColor.copy(alpha = 0.32f),
            start = Offset(gap, midY),
            end = Offset(totalWidth - gap, midY),
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round
        )

        for (i in 0 until barCount) {
            val historyLevel = if (i == barCount - 1) {
                animatedDisplayLevel
            } else {
                barHistory.getOrElse(i) { 0f }
            }
            val hFraction = computeWaveformBarFraction(
                barLevel = historyLevel,
                barIndex = i,
                barCount = barCount,
                isRecording = isRecording
            )
            if (hFraction <= 0f) continue
            val barH = totalHeight * hFraction
            val left = gap + i * (barWidth + gap)
            val top = (totalHeight - barH) / 2f
            val baseColor = when {
                !isRecording -> idleColor
                historyLevel >= 0.56f -> secondary
                else -> primary.copy(alpha = 0.52f + 0.48f * historyLevel)
            }
            val barBrush = Brush.verticalGradient(
                0f to baseColor,
                0.5f to baseColor.copy(alpha = (baseColor.alpha * 0.92f).coerceIn(0f, 1f)),
                1f to baseColor.copy(alpha = (baseColor.alpha * 0.70f).coerceIn(0f, 1f)),
                startY = top,
                endY = top + barH
            )
            drawRoundRect(
                brush = barBrush,
                topLeft = Offset(left, top),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
            if (isRecording && historyLevel >= 0.48f) {
                drawCircle(
                    color = baseColor.copy(alpha = 0.22f),
                    radius = barWidth * 0.85f,
                    center = Offset(left + barWidth / 2f, top + barWidth / 2f)
                )
            }
        }
    }
}

private class SketchWaveformPathCache {
    var width: Float = -1f
    var height: Float = -1f
    val fullPath: Path = Path()
    val segmentPath: Path = Path()
    val pathMeasure: PathMeasure = PathMeasure()
    var totalLength: Float = 0f
}

private fun buildSketchWaveformPath(
    path: Path,
    width: Float,
    height: Float,
    horizontalPadding: Float,
    verticalPadding: Float
) {
    path.reset()
    val usableW = (width - horizontalPadding * 2f).coerceAtLeast(1f)
    val midY = height / 2f
    val maxAmp = ((height / 2f) - verticalPadding).coerceAtLeast(1f)
    val steps = 96

    var prevX = horizontalPadding
    var prevY = midY
    path.moveTo(prevX, prevY)

    for (i in 1..steps) {
        val u = i.toFloat() / steps.toFloat()
        val x = horizontalPadding + usableW * u
        val window = sin(PI * u)
        val speechRhythm = 0.42 + 0.58 * abs(sin(2.5 * PI * u + 0.35))
        val carrier = sin(2.0 * PI * 7.0 * u)
        val y = midY - (maxAmp * window * speechRhythm * carrier).toFloat()

        if (i == 1) {
            prevX = x
            prevY = y
        } else {
            val midX = (prevX + x) * 0.5f
            val midYPoint = (prevY + y) * 0.5f
            path.quadraticTo(prevX, prevY, midX, midYPoint)
            prevX = x
            prevY = y
        }
    }
    path.lineTo(prevX, prevY)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AnalyzingSketchWaveform(
    modifier: Modifier = Modifier,
    waveHeight: Dp = 26.dp,
    isActive: Boolean = true,
    fadeOutWhenInactive: Boolean = true
) {
    val motionScheme = MaterialTheme.motionScheme
    val strokeColor = MaterialTheme.colorScheme.primary
    val penTipColor = MaterialTheme.colorScheme.secondary
    val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    val progress = remember { Animatable(0f, visibilityThreshold = 0.001f) }
    LaunchedEffect(isActive) {
        if (isActive) {
            while (true) {
                progress.snapTo(0f)
                progress.animateTo(
                    targetValue = 2f,
                    animationSpec = tween(durationMillis = 1600, easing = LinearEasing)
                )
            }
        }
    }
    val waveformAlpha by animateFloatAsState(
        targetValue = if (isActive || !fadeOutWhenInactive) 1f else 0f,
        animationSpec = motionScheme.slowEffectsSpec(),
        label = "analyzing_sketch_waveform_alpha"
    )
    val cache = remember { SketchWaveformPathCache() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(waveHeight)
            .graphicsLayer { alpha = waveformAlpha }
    ) {
        val strokeWidthPx = 2.5.dp.toPx()
        val guideWidthPx = 1.dp.toPx()
        val horizontalPadPx = 8.dp.toPx()
        val verticalPadPx = strokeWidthPx * 0.9f

        if (cache.width != size.width || cache.height != size.height) {
            cache.width = size.width
            cache.height = size.height
            buildSketchWaveformPath(
                path = cache.fullPath,
                width = size.width,
                height = size.height,
                horizontalPadding = horizontalPadPx,
                verticalPadding = verticalPadPx
            )
            cache.pathMeasure.setPath(cache.fullPath, forceClosed = false)
            cache.totalLength = cache.pathMeasure.length
        }

        drawPath(
            path = cache.fullPath,
            color = guideColor,
            style = Stroke(
                width = guideWidthPx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        val totalLength = cache.totalLength
        if (totalLength > 0f) {
            val currentProgress = progress.value
            val startDist = totalLength * (currentProgress - 1f).coerceIn(0f, 1f)
            val stopDist = totalLength * currentProgress.coerceIn(0f, 1f)
            if (stopDist - startDist > 0.5f) {
                cache.segmentPath.reset()
                cache.pathMeasure.getSegment(
                    startDistance = startDist,
                    stopDistance = stopDist,
                    destination = cache.segmentPath,
                    startWithMoveTo = true
                )
                drawPath(
                    path = cache.segmentPath,
                    color = strokeColor,
                    style = Stroke(
                        width = strokeWidthPx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
                if (currentProgress in 0.01f..0.99f) {
                    val tipPos = cache.pathMeasure.getPosition(stopDist)
                    if (tipPos != Offset.Unspecified) {
                        drawCircle(
                            color = penTipColor.copy(alpha = 0.24f),
                            radius = strokeWidthPx * 1.9f,
                            center = tipPos
                        )
                        drawCircle(
                            color = penTipColor,
                            radius = strokeWidthPx * 0.72f,
                            center = tipPos
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SevenDayUsageChart(
    points: List<DailyUsagePoint>,
    settings: UserSettings,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val accent = MaterialTheme.colorScheme.secondary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val maxVal = max(points.maxOfOrNull { it.costUsd } ?: 0.0, 0.0001)

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(124.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val count = points.size.coerceAtLeast(1)
                val slotWidth = size.width / count
                val barW = (slotWidth * 0.44f).coerceIn(10.dp.toPx(), 28.dp.toPx())
                val maxH = size.height - 12.dp.toPx()

                points.forEachIndexed { index, pt ->
                    val ratio = (pt.costUsd / maxVal).toFloat().coerceIn(0f, 1f)
                    val barH = if (pt.costUsd > 0.0) max(ratio * maxH, 8.dp.toPx()) else 4.dp.toPx()
                    val left = index * slotWidth + (slotWidth - barW) / 2f
                    val top = size.height - barH

                    drawRoundRect(
                        color = track,
                        topLeft = Offset(left, 6.dp.toPx()),
                        size = Size(barW, size.height - 6.dp.toPx()),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    )
                    drawRoundRect(
                        color = if (index == points.lastIndex) accent else primary,
                        topLeft = Offset(left, top),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            points.forEachIndexed { idx, pt ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = pt.dayLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (idx == points.lastIndex) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = if (idx == points.lastIndex) FontWeight.Bold else FontWeight.Normal
                    )
                    Text(
                        text = if (pt.tokens > 0) formatCompactTokens(pt.tokens) else "—",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        val peak = points.maxOfOrNull { it.costUsd } ?: 0.0
        Text(
            text = "近 7 日峰值：${settings.formatCost(peak)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun AccentTrendChart(
    scores: List<Int>,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val accent = MaterialTheme.colorScheme.secondary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(110.dp)
    ) {
        val padH = 14.dp.toPx()
        val padV = 14.dp.toPx()
        val usableW = (size.width - padH * 2).coerceAtLeast(1f)
        val usableH = (size.height - padV * 2).coerceAtLeast(1f)

        // Subtle horizontal guides (50, 75, 100)
        listOf(0f, 0.5f, 1f).forEach { frac ->
            val y = padV + usableH * (1f - frac)
            drawLine(
                color = gridColor.copy(alpha = 0.5f),
                start = Offset(padH, y),
                end = Offset(size.width - padH, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        if (scores.isEmpty()) return@Canvas

        val pts = scores.mapIndexed { idx, score ->
            val x = if (scores.size == 1) {
                size.width / 2f
            } else {
                padH + (usableW * idx / (scores.size - 1).toFloat())
            }
            val normalized = (score.coerceIn(0, 100) / 100f)
            val y = padV + usableH * (1f - normalized)
            Offset(x, y)
        }

        if (pts.size >= 2) {
            val linePath = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 1 until pts.size) {
                    val prev = pts[i - 1]
                    val curr = pts[i]
                    val ctrlX = (prev.x + curr.x) * 0.5f
                    cubicTo(ctrlX, prev.y, ctrlX, curr.y, curr.x, curr.y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(pts.last().x, padV + usableH)
                lineTo(pts.first().x, padV + usableH)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(primary.copy(alpha = 0.16f), Color.Transparent),
                    startY = padV,
                    endY = padV + usableH
                )
            )
            drawPath(
                path = linePath,
                color = primary,
                style = Stroke(width = 2.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        pts.forEachIndexed { idx, pt ->
            val dotColor = if (idx == pts.lastIndex) accent else primary
            drawCircle(color = dotColor.copy(alpha = 0.18f), radius = 8.dp.toPx(), center = pt)
            drawCircle(color = Color.White, radius = 5.5.dp.toPx(), center = pt)
            drawCircle(color = dotColor, radius = 3.75.dp.toPx(), center = pt)
        }
    }
}

@Composable
fun MicPermissionCard(
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    OpticalFolioCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        elevation = 2.dp
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = "麦克风权限",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "需要麦克风权限",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "仅在你点击录音时采集英文发音",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onRequestPermission,
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("request_mic_permission_button")
            ) {
                Text("授权")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DimensionScoreBar(
    label: String,
    score: Int,
    isWeakest: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticScoreColors.current
    val clamped = score.coerceIn(0, 100)
    val band = scoreBand(clamped)
    val barColor = semantic.colorFor(band.tier)
    val animatedFraction by animateFloatAsState(
        targetValue = (clamped / 100f).coerceIn(0f, 1f),
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "dimension_score_bar_fraction_$label"
    )
    val rowModifier = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp)
    } else {
        modifier.fillMaxWidth()
    }
    Column(
        modifier = rowModifier,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f, fill = false),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                if (isWeakest) {
                    Surface(
                        color = semantic.needsWorkContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "先练这个",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.colorFor(BandTier.NEEDS_WORK),
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "$clamped · ${band.labelZh}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = barColor,
                    maxLines = 1
                )
                if (onClick != null) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "进入$label 专项训练",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedFraction)
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(
                            0f to barColor.copy(alpha = 0.78f),
                            1f to barColor
                        )
                    )
            )
        }
    }
}
