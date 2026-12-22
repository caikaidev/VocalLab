package im.kaiye.vocalab.ui.theme

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * Real backdrop blur for floating chrome, adapted from the Compose channel of the
 * android-input-view-demo `glassinput` library (ComposeBackdropSource / InputBackdropHost /
 * LiquidGlassEffects). Principle: the page records only the horizontal slice that sits behind
 * the chrome into a 1/8-scale GraphicsLayer whose RenderEffect blurs on the GPU; the chrome
 * draws that layer scaled back up. No pixel read-back, no full-screen offscreen buffer.
 * API < 31 has no RenderEffect, so the chrome falls back to a near-opaque fill.
 */

object GlassBackdropDefaults {
    const val CAPTURE_SCALE: Float = 8f
}

internal fun isGlassBlurSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.S

/** Whether a glass surface draws the blurred backdrop, or its near-opaque fallback fill. */
internal fun glassUsesBlur(sdkInt: Int = Build.VERSION.SDK_INT, hasBlurredContent: Boolean): Boolean =
    hasBlurredContent && isGlassBlurSupported(sdkInt)

private const val HWUI_SIGMA_SCALE = 0.57735f
private const val HWUI_SIGMA_OFFSET = 0.5f

/**
 * Converts a full-resolution blur radius into the radius that looks the same on a canvas
 * downsampled by [captureScale], via hwui's `sigma = 0.57735 * r + 0.5` mapping.
 */
internal fun blurRadiusToDownsampledPx(fullRadiusPx: Float, captureScale: Float): Float {
    if (fullRadiusPx <= 0f || captureScale <= 0f) return 0f
    val downsampledSigma = (HWUI_SIGMA_SCALE * fullRadiusPx + HWUI_SIGMA_OFFSET) / captureScale
    return ((downsampledSigma - HWUI_SIGMA_OFFSET) / HWUI_SIGMA_SCALE).coerceAtLeast(0f)
}

internal data class GlassCaptureSlice(val top: Int, val bottom: Int) {
    val height: Int get() = bottom - top
}

/**
 * Vertical range of the source to record: the band behind the chrome plus a blur-radius margin
 * on each side so the blur kernel has real pixels at the band edges.
 */
internal fun glassCaptureSlice(
    sourceHeightPx: Int,
    bandTopInSourcePx: Int,
    bandHeightPx: Int,
    marginPx: Int
): GlassCaptureSlice? {
    if (sourceHeightPx <= 0 || bandHeightPx <= 0) return null
    val margin = marginPx.coerceAtLeast(0)
    val top = (bandTopInSourcePx - margin).coerceIn(0, sourceHeightPx - 1)
    val bottom = (bandTopInSourcePx + bandHeightPx + margin).coerceIn(top + 1, sourceHeightPx)
    return GlassCaptureSlice(top, bottom)
}

@RequiresApi(Build.VERSION_CODES.S)
private fun buildGlassRenderEffect(smallRadiusPx: Float, saturation: Float): RenderEffect? {
    if (smallRadiusPx <= 0f) return null
    val blur = RenderEffect.createBlurEffect(smallRadiusPx, smallRadiusPx, Shader.TileMode.CLAMP)
    val safeSaturation = saturation.coerceIn(0.5f, 2.5f)
    if (abs(safeSaturation - 1f) <= 0.01f) return blur
    val vibrancy = RenderEffect.createColorFilterEffect(
        ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(safeSaturation) })
    )
    return RenderEffect.createChainEffect(vibrancy, blur)
}

@Stable
class GlassBackdropState internal constructor(internal val layer: GraphicsLayer) {
    internal var sourceLeftInWindow by mutableIntStateOf(0)
    internal var sourceTopInWindow by mutableIntStateOf(0)
    internal var bandLeftInWindow by mutableIntStateOf(0)
    internal var bandTopInWindow by mutableIntStateOf(Int.MIN_VALUE)
    internal var bandHeight by mutableIntStateOf(0)
    internal var captureTop by mutableIntStateOf(0)
    internal var hasBlurredContent by mutableStateOf(false)

    // Effect cache: only touched from the draw pass, so plain fields are enough.
    internal var effectRadiusPx: Float = -1f
    internal var effectSaturation: Float = -1f
}

@Composable
fun rememberGlassBackdropState(): GlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdropState(layer) }
}

/**
 * Marks the content that glass chrome should blur. Must be applied to a sibling *behind* the
 * chrome (never an ancestor of it), otherwise the chrome would record itself.
 */
fun Modifier.glassBackdropSource(
    state: GlassBackdropState,
    enabled: Boolean,
    blurRadius: Dp,
    saturation: Float
): Modifier = this
    .onGloballyPositioned { coords ->
        val pos = coords.positionInWindow()
        state.sourceLeftInWindow = pos.x.roundToInt()
        state.sourceTopInWindow = pos.y.roundToInt()
    }
    .drawWithContent {
        val bandHeight = state.bandHeight
        val sourceW = size.width
        val sourceH = size.height.roundToInt()
        val canBlur = enabled && isGlassBlurSupported() && bandHeight > 0 && sourceW > 0f && sourceH > 0
        if (canBlur) {
            val scaleFactor = GlassBackdropDefaults.CAPTURE_SCALE
            val radiusPx = blurRadius.toPx()
            val bandTopInSource = if (state.bandTopInWindow == Int.MIN_VALUE) {
                sourceH - bandHeight
            } else {
                state.bandTopInWindow - state.sourceTopInWindow
            }
            val slice = glassCaptureSlice(sourceH, bandTopInSource, bandHeight, ceil(radiusPx).toInt())
            // canBlur already implies API 31+; the explicit check lets lint see the RenderEffect guard.
            if (slice != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val smallRadius = blurRadiusToDownsampledPx(radiusPx, scaleFactor)
                if (smallRadius != state.effectRadiusPx || saturation != state.effectSaturation) {
                    state.effectRadiusPx = smallRadius
                    state.effectSaturation = saturation
                    state.layer.renderEffect = buildGlassRenderEffect(smallRadius, saturation)
                        ?.asComposeRenderEffect()
                }
                if (state.captureTop != slice.top) state.captureTop = slice.top
                val smallSize = IntSize(
                    ceil(sourceW / scaleFactor).toInt().coerceAtLeast(1),
                    ceil(slice.height / scaleFactor).toInt().coerceAtLeast(1)
                )
                val sliceTop = slice.top.toFloat()
                val sliceBottom = slice.bottom.toFloat()
                // Child RenderNodes are referenced, not re-rasterized: a scroll inside the page
                // updates the blurred slice without re-running this recording.
                state.layer.record(size = smallSize) {
                    scale(1f / scaleFactor, 1f / scaleFactor, pivot = Offset.Zero) {
                        translate(top = -sliceTop) {
                            clipRect(0f, sliceTop, sourceW, sliceBottom) {
                                this@drawWithContent.drawContent()
                            }
                        }
                    }
                }
                if (!state.hasBlurredContent) state.hasBlurredContent = true
            }
        } else if (state.hasBlurredContent) {
            state.hasBlurredContent = false
        }
        drawContent()
    }

/**
 * Frosted container that shows the blurred [state] backdrop through [style]'s tint, with a
 * specular rim. Falls back to [GlassChromeStyle.fallbackFill] when blur is unavailable.
 */
@Composable
fun GlassBackdropSurface(
    state: GlassBackdropState,
    style: GlassChromeStyle,
    shape: Shape,
    modifier: Modifier = Modifier,
    elevation: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit
) {
    DisposableEffect(state) {
        onDispose {
            state.bandHeight = 0
            state.bandTopInWindow = Int.MIN_VALUE
        }
    }
    Box(
        modifier = modifier
            .opticalElevationShadow(shape = shape, elevation = elevation, surfaceColor = style.fallbackFill)
            .onGloballyPositioned { coords ->
                val pos = coords.positionInWindow()
                state.bandLeftInWindow = pos.x.roundToInt()
                state.bandTopInWindow = pos.y.roundToInt()
                state.bandHeight = coords.size.height
            }
            .clip(shape)
            .drawBehind {
                if (glassUsesBlur(hasBlurredContent = state.hasBlurredContent)) {
                    val scaleFactor = GlassBackdropDefaults.CAPTURE_SCALE
                    val dx = (state.bandLeftInWindow - state.sourceLeftInWindow).toFloat()
                    val dy = (state.bandTopInWindow - state.sourceTopInWindow - state.captureTop).toFloat()
                    translate(left = -dx, top = -dy) {
                        scale(scaleFactor, scaleFactor, pivot = Offset.Zero) {
                            drawLayer(state.layer)
                        }
                    }
                    drawRect(style.tint)
                } else {
                    drawRect(style.fallbackFill)
                }
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to style.glaze,
                        0.45f to Color.Transparent,
                        endY = size.height
                    )
                )
            }
            .border(
                width = 0.8.dp,
                brush = Brush.verticalGradient(0f to style.rimTop, 1f to style.rimBottom),
                shape = shape
            ),
        content = content
    )
}
