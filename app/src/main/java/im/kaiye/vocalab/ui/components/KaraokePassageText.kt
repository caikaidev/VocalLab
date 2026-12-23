package im.kaiye.vocalab.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.collect
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.delay
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import im.kaiye.vocalab.data.audio.KaraokeWordToken
import im.kaiye.vocalab.data.audio.tokenizeSentenceWords
import im.kaiye.vocalab.data.model.PassageSentence
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal class PassageViewport(val scroll: ScrollState) {
    var coordinates: LayoutCoordinates? = null
    var returnToSentence by mutableStateOf<(() -> Unit)?>(null)
}

internal val LocalPassageViewport = staticCompositionLocalOf<PassageViewport?> { null }

private class SentenceAnchor {
    var browsing = false
    var coordinates: LayoutCoordinates? = null
}

/**
 * Renders a list of [PassageSentence] items with synchronized sentence highlighting and
 * a 60fps spring-interpolated floating word capsule on the active sentence.
 */
@Composable
fun KaraokePassageView(
    sentences: List<PassageSentence>,
    activeSentenceIndex: Int,
    activeWordIndex: Int,
    isPlaying: Boolean,
    isSentenceLoopMode: Boolean,
    showChineseTranslation: Boolean,
    onSelectSentence: (Int) -> Unit,
    modifier: Modifier = Modifier,
    playbackSpeed: Float = 1.0f,
    onlyShowActiveSentence: Boolean = false
) {
    val viewport = LocalPassageViewport.current
    val inset = LocalGlassBottomInset.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val anchor = remember(sentences, activeSentenceIndex) { SentenceAnchor() }

    val scope = androidx.compose.runtime.key(anchor, inset) { rememberCoroutineScope() }
    val bottomPx = with(density) { inset.roundToPx() }
    val marginPx = with(density) { 20.dp.roundToPx() }

    suspend fun reveal() {
        if (viewport == null) return
        val parent = viewport.coordinates?.takeIf { it.isAttached } ?: return
        val row = anchor.coordinates?.takeIf { it.isAttached } ?: return
        val delta = sentenceScrollDelta(
            parent.localPositionOf(row, Offset.Zero).y.roundToInt(), row.size.height,
            parent.size.height, bottomPx, marginPx, viewport.scroll.isScrollInProgress
        )
        if (delta != 0) viewport.scroll.animateScrollBy(delta.toFloat(), tween(200))
    }

    if (viewport != null) {
        DisposableEffect(viewport, anchor, bottomPx, marginPx) {
            onDispose { viewport.returnToSentence = null }
        }
        // Word ticks and same-sentence repeats do not restart the effect.
        LaunchedEffect(viewport, anchor, isPlaying, bottomPx, showChineseTranslation, onlyShowActiveSentence) {
            if (!isPlaying) return@LaunchedEffect
            delay(90)
            reveal()
        }
        LaunchedEffect(viewport, anchor, bottomPx, marginPx) {
            viewport.scroll.interactionSource.interactions.collect { interaction ->
                if (interaction is DragInteraction.Start) anchor.browsing = true
            }
        }
    }

    val displayedSentences = remember(sentences, activeSentenceIndex, onlyShowActiveSentence) {
        if (onlyShowActiveSentence) {
            sentences.getOrNull(activeSentenceIndex)?.let(::listOf) ?: sentences.take(1)
        } else {
            sentences
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("karaoke_passage_view"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        displayedSentences.forEach { sentence ->
            val isActiveSentence = sentence.index == activeSentenceIndex
            KaraokeSentenceBlock(
                modifier = if (isActiveSentence) {
                    Modifier.onGloballyPositioned { row ->
                        anchor.coordinates = row
                        val parent = viewport?.coordinates
                        if (viewport != null && parent != null && parent.isAttached && anchor.browsing) {
                            val top = parent.localPositionOf(row, Offset.Zero).y.roundToInt()
                            val outside = sentenceOutsideViewport(
                                top, row.size.height, parent.size.height, bottomPx, marginPx
                            )
                            if (!outside) viewport.returnToSentence = null
                            else if (viewport.returnToSentence == null) {
                                viewport.returnToSentence = { scope.launch { reveal() } }
                            }
                        }
                    }
                } else Modifier,
                sentence = sentence,
                isActiveSentence = isActiveSentence,
                activeWordIndex = if (isActiveSentence) activeWordIndex else -1,
                isPlaying = isPlaying && isActiveSentence,
                isSentenceLoopBadge = isActiveSentence && isSentenceLoopMode,
                showChineseTranslation = showChineseTranslation,
                playbackSpeed = playbackSpeed,
                onClick = { onSelectSentence(sentence.index) }
            )
        }
    }
}

/**
 * Single sentence card with animated sentence-level framing and a draw-phase-only 60fps
 * spring-interpolated word capsule that glides smoothly across short/long words and line wraps.
 */
@Composable
fun KaraokeSentenceBlock(
    sentence: PassageSentence,
    isActiveSentence: Boolean,
    activeWordIndex: Int,
    isPlaying: Boolean,
    isSentenceLoopBadge: Boolean,
    showChineseTranslation: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playbackSpeed: Float = 1.0f
) {
    val tokens = remember(sentence.english) { tokenizeSentenceWords(sentence.english) }

    val containerBg by animateColorAsState(
        targetValue = if (isActiveSentence) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 220),
        label = "karaoke_sentence_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isActiveSentence) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        animationSpec = tween(durationMillis = 220),
        label = "karaoke_sentence_border"
    )
    val railWidth by animateDpAsState(
        targetValue = if (isActiveSentence) 3.5.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
        label = "karaoke_sentence_rail"
    )

    Surface(
        color = containerBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (isActiveSentence) 1.dp else 0.5.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("karaoke_sentence_${sentence.index}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (railWidth > 0.2.dp) {
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .width(railWidth)
                        .height(22.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isSentenceLoopBadge) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "逐句循环中 · 第 ${sentence.index + 1} 句",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .testTag("karaoke_sentence_loop_badge")
                        )
                    }
                }

                KaraokeWordFlowLine(
                    tokens = tokens,
                    isActiveSentence = isActiveSentence,
                    activeWordIndex = activeWordIndex,
                    isPlaying = isPlaying,
                    sentenceIndex = sentence.index,
                    playbackSpeed = playbackSpeed
                )

                if (showChineseTranslation && sentence.chinese.isNotBlank()) {
                    Text(
                        text = sentence.chinese,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        color = if (isActiveSentence) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        },
                        modifier = Modifier.testTag("karaoke_sentence_zh_${sentence.index}")
                    )
                }
            }
        }
    }
}

/**
 * Custom wrapped-word layout with a single floating pill capsule painted strictly during
 * the draw phase (`drawBehind`) via continuous `Animatable` spring physics.
 *
 * Because word positions are recorded synchronously inside the custom `Layout` measure pass
 * and capsule coordinates are read only inside `drawBehind`, animating across words (including
 * short-to-long transitions and multi-line wraps) triggers ZERO recompositions and runs at 60fps.
 */
@Composable
internal fun KaraokeWordFlowLine(
    tokens: List<KaraokeWordToken>,
    isActiveSentence: Boolean,
    activeWordIndex: Int,
    isPlaying: Boolean,
    sentenceIndex: Int,
    modifier: Modifier = Modifier,
    playbackSpeed: Float = 1.0f,
    horizontalGap: Dp = 8.5.dp,
    verticalGap: Dp = 9.dp
) {
    val density = LocalDensity.current
    val capsulePadH = with(density) { 5.dp.toPx() }
    val capsulePadV = with(density) { 2.5.dp.toPx() }
    val glowExpand = with(density) { 2.dp.toPx() }
    val strokeWidthPx = with(density) { 0.85.dp.toPx() }
    val hGapPx = with(density) { horizontalGap.roundToPx() }
    val vGapPx = with(density) { verticalGap.roundToPx() }
    val innerPadH = with(density) { 6.dp.roundToPx() }
    val innerPadV = with(density) { 4.dp.roundToPx() }

    val wordRects = remember(tokens) { mutableStateMapOf<Int, Rect>() }
    var layoutGeneration by remember(tokens) { mutableIntStateOf(0) }

    val capsuleLeft = remember(sentenceIndex) { Animatable(0f) }
    val capsuleTop = remember(sentenceIndex) { Animatable(0f) }
    val capsuleWidth = remember(sentenceIndex) { Animatable(0f) }
    val capsuleHeight = remember(sentenceIndex) { Animatable(0f) }
    val capsuleAlpha = remember(sentenceIndex) { Animatable(0f) }
    var hasSnappedInitial by remember(sentenceIndex, tokens) { mutableStateOf(false) }

    val targetRect: Rect? = if (isActiveSentence && activeWordIndex in tokens.indices) {
        wordRects[activeWordIndex]
    } else {
        null
    }

    // Spring-interpolate position (x, y) and dimensions (width, height) simultaneously.
    LaunchedEffect(targetRect, isActiveSentence, layoutGeneration) {
        if (targetRect == null) {
            capsuleAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 160)
            )
            hasSnappedInitial = false
            return@LaunchedEffect
        }

        val paddedLeft = targetRect.left - capsulePadH
        val paddedTop = targetRect.top - capsulePadV
        val paddedWidth = targetRect.width + capsulePadH * 2f
        val paddedHeight = targetRect.height + capsulePadV * 2f

        if (!hasSnappedInitial || kotlin.math.abs(capsuleTop.value - paddedTop) > paddedHeight * 0.7f) {
            capsuleLeft.snapTo(paddedLeft)
            capsuleTop.snapTo(paddedTop)
            capsuleWidth.snapTo(paddedWidth)
            capsuleHeight.snapTo(paddedHeight)
            hasSnappedInitial = true
            capsuleAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 140)
            )
        } else {
            val speedScale = playbackSpeed.coerceIn(0.6f, 1.4f)
            val posSpec = spring<Float>(
                dampingRatio = 1f,
                stiffness = 440f * speedScale
            )
            val lineSpec = spring<Float>(
                dampingRatio = 1f,
                stiffness = 380f * speedScale
            )
            val sizeSpec = spring<Float>(
                dampingRatio = 1f,
                stiffness = 400f * speedScale
            )
            launch { capsuleLeft.animateTo(paddedLeft, posSpec) }
            launch { capsuleTop.animateTo(paddedTop, lineSpec) }
            launch { capsuleWidth.animateTo(paddedWidth, sizeSpec) }
            launch { capsuleHeight.animateTo(paddedHeight, sizeSpec) }
            if (capsuleAlpha.value < 0.99f) {
                launch { capsuleAlpha.animateTo(1f, tween(durationMillis = 120)) }
            }
        }
    }

    val capsuleFillColor = MaterialTheme.colorScheme.primary
    val capsuleGlowColor = MaterialTheme.colorScheme.primary
    val capsuleRimColor = Color.White

    Layout(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val alpha = capsuleAlpha.value
                val w = capsuleWidth.value
                val h = capsuleHeight.value
                if (alpha <= 0.01f || w <= 1f || h <= 1f) return@drawBehind

                val left = capsuleLeft.value
                val top = capsuleTop.value
                val radius = h * 0.5f

                // Soft outer acoustic halo
                drawRoundRect(
                    color = capsuleGlowColor.copy(alpha = (if (isPlaying) 0.055f else 0.03f) * alpha),
                    topLeft = Offset(left - glowExpand, top - glowExpand * 0.6f),
                    size = Size(w + glowExpand * 2f, h + glowExpand * 1.2f),
                    cornerRadius = CornerRadius(radius + glowExpand, radius + glowExpand)
                )

                // Main luminous pill capsule
                drawRoundRect(
                    color = capsuleFillColor.copy(alpha = 0.18f * alpha),
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(radius, radius)
                )

                // Crisp optical rim catchlight
                drawRoundRect(
                    color = capsuleRimColor.copy(alpha = 0.10f * alpha),
                    topLeft = Offset(left + strokeWidthPx * 0.5f, top + strokeWidthPx * 0.5f),
                    size = Size(w - strokeWidthPx, h - strokeWidthPx),
                    cornerRadius = CornerRadius(radius, radius),
                    style = Stroke(width = strokeWidthPx)
                )
            },
        content = {
            tokens.forEach { token ->
                val isCurrentWord = isActiveSentence && token.index == activeWordIndex
                val isSpokenWord = isActiveSentence && activeWordIndex >= 0 && token.index < activeWordIndex
                val targetTextColor = when {
                    isCurrentWord -> MaterialTheme.colorScheme.onSurface
                    isSpokenWord -> MaterialTheme.colorScheme.onSurface
                    isActiveSentence -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                val textColor by animateColorAsState(
                    targetValue = targetTextColor,
                    animationSpec = tween(durationMillis = 130),
                    label = "karaoke_word_color_${sentenceIndex}_${token.index}"
                )
                Text(
                    text = token.displayText,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 17.sp,
                        lineHeight = 26.sp,
                        fontWeight = if (isCurrentWord) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = textColor,
                    modifier = if (isCurrentWord) {
                        Modifier.testTag("karaoke_active_word_${sentenceIndex}_${token.index}")
                    } else {
                        Modifier
                    }
                )
            }
        }
    ) { measurables, constraints ->
        val maxLineWidth = (constraints.maxWidth - innerPadH * 2).coerceAtLeast(1)
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0, maxWidth = maxLineWidth)
        val placeables = measurables.map { it.measure(childConstraints) }

        val positions = ArrayList<IntOffset>(placeables.size)
        var cursorX = innerPadH
        var cursorY = innerPadV
        var currentRowHeight = 0

        for (placeable in placeables) {
            if (cursorX > innerPadH && cursorX + placeable.width > constraints.maxWidth - innerPadH) {
                cursorX = innerPadH
                cursorY += currentRowHeight + vGapPx
                currentRowHeight = 0
            }
            positions.add(IntOffset(cursorX, cursorY))
            cursorX += placeable.width + hGapPx
            currentRowHeight = maxOf(currentRowHeight, placeable.height)
        }

        val totalHeight = (cursorY + currentRowHeight + innerPadV).coerceAtLeast(innerPadV * 2)

        var rectsChanged = false
        for (i in placeables.indices) {
            val pos = positions[i]
            val p = placeables[i]
            val rect = Rect(
                left = pos.x.toFloat(),
                top = pos.y.toFloat(),
                right = (pos.x + p.width).toFloat(),
                bottom = (pos.y + p.height).toFloat()
            )
            if (wordRects[i] != rect) {
                wordRects[i] = rect
                rectsChanged = true
            }
        }
        if (rectsChanged) {
            layoutGeneration += 1
        }

        layout(constraints.maxWidth, totalHeight) {
            for (i in placeables.indices) {
                val pos = positions[i]
                placeables[i].placeRelative(pos.x, pos.y)
            }
        }
    }
}
