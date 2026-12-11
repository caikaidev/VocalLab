package im.kaiye.vocalab.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Subtle studio daylight / obsidian zenith wash painted behind the root scaffold.
 * Avoids flat sterile solid fills without introducing noisy gradients.
 */
fun Modifier.studioAmbientCanvas(): Modifier = composed {
    val background = MaterialTheme.colorScheme.background
    val optics = LocalOpticalSurfaceTokens.current
    this.drawBehind {
        drawRect(color = background)
        val topRadius = size.width * 1.15f
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(optics.ambientZenith, Color.Transparent),
                center = Offset(size.width * 0.18f, -size.height * 0.04f),
                radius = topRadius.coerceAtLeast(1f)
            )
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(optics.ambientWarmWash, Color.Transparent),
                center = Offset(size.width * 0.92f, size.height * 0.14f),
                radius = (size.width * 0.85f).coerceAtLeast(1f)
            )
        )
    }
}

/**
 * Dual-layer optical elevation shadow (wide ambient diffusion + tight contact occlusion).
 * On API 28+, renders via hardware-accelerated Paint.setShadowLayer with ClipOp.Difference
 * so shadows never bleed gray through translucent glass fills and never leave dark corner fringes.
 * Falls back gracefully to Material shadow on API 24-27.
 */
fun Modifier.opticalElevationShadow(
    shape: Shape,
    elevation: Dp,
    surfaceColor: Color,
    accentTint: Color? = null
): Modifier = composed {
    if (elevation <= 0.dp) return@composed this
    val optics = LocalOpticalSurfaceTokens.current

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        val fallbackTint = accentTint?.copy(alpha = if (optics.isDark) 0.36f else 0.28f)
            ?: optics.shadowTint
        return@composed this.shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = fallbackTint,
            spotColor = fallbackTint
        )
    }

    val contactColor = remember(optics, accentTint) {
        accentTint?.copy(alpha = if (optics.isDark) 0.34f else 0.20f)
            ?: optics.shadowContact
    }
    val ambientColor = remember(optics, accentTint) {
        accentTint?.copy(alpha = if (optics.isDark) 0.26f else 0.24f)
            ?: optics.shadowAmbient
    }
    val opaqueCasterArgb = remember(surfaceColor) {
        surfaceColor.copy(alpha = 1f).toArgb()
    }
    val ambientPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    }
    val contactPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    }

    this.drawBehind {
        if (size.width <= 0f || size.height <= 0f) return@drawBehind
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = Path().apply { addOutline(outline) }
        val androidPath = path.asAndroidPath()

        val elevPx = elevation.toPx()
        val ambientRadius = (elevPx * if (optics.isDark) 2.15f else 2.0f).coerceAtLeast(1f)
        val ambientOffsetY = elevPx * if (optics.isDark) 0.62f else 0.52f

        val contactRadius = (elevPx * 0.45f).coerceAtLeast(1f)
        val contactOffsetY = elevPx * 0.14f

        clipPath(path = path, clipOp = ClipOp.Difference) {
            drawIntoCanvas { canvas ->
                val nativeCanvas = canvas.nativeCanvas

                ambientPaint.color = opaqueCasterArgb
                ambientPaint.setShadowLayer(ambientRadius, 0f, ambientOffsetY, ambientColor.toArgb())
                nativeCanvas.drawPath(androidPath, ambientPaint)
                ambientPaint.clearShadowLayer()

                contactPaint.color = opaqueCasterArgb
                contactPaint.setShadowLayer(contactRadius, 0f, contactOffsetY, contactColor.toArgb())
                nativeCanvas.drawPath(androidPath, contactPaint)
                contactPaint.clearShadowLayer()
            }
        }
    }
}

/**
 * Directional structural hairline border:
 * - Light mode: razor-thin warm charcoal ink all the way around (never disappears on top, never muddy beige on bottom).
 * - Dark mode: restrained cool pearl-mint smoked-glass rim fading quietly downward.
 */
@Composable
fun opticalSpecularBorder(
    width: Dp = 0.75.dp,
    accentHighlight: Color? = null
): BorderStroke {
    val optics = LocalOpticalSurfaceTokens.current
    val topColor = accentHighlight ?: optics.specularTop
    val midColor = if (accentHighlight != null) {
        accentHighlight.copy(alpha = accentHighlight.alpha * 0.52f)
    } else {
        optics.specularMid
    }
    val bottomColor = if (accentHighlight != null) {
        accentHighlight.copy(alpha = accentHighlight.alpha * 0.22f)
    } else {
        optics.specularBottom
    }
    val brush = remember(topColor, midColor, bottomColor) {
        Brush.verticalGradient(
            0f to topColor,
            0.38f to midColor,
            1f to bottomColor
        )
    }
    return BorderStroke(width = width, brush = brush)
}

/**
 * Draws an inset optical top bevel catchlight and dark-mode outer obsidian anchor rim
 * so cards and glass docks achieve crisp, multi-layered precision in both Light and Dark modes.
 */
private fun Modifier.opticalDualBevel(
    shape: Shape,
    glazeFraction: Float = 0.24f
): Modifier = composed {
    val optics = LocalOpticalSurfaceTokens.current
    this.drawWithContent {
        drawContent()
        if (size.width <= 0f || size.height <= 0f) return@drawWithContent
        val outline = shape.createOutline(size, layoutDirection, this)
        // Subtle inner top specular catchlight right inside the outer structural hairline
        drawOutline(
            outline = outline,
            brush = Brush.verticalGradient(
                0f to optics.innerBevelTop,
                0.34f to Color.Transparent
            ),
            style = Stroke(width = 1.dp.toPx())
        )
    }.drawBehind {
        // Ultra-subtle overhead studio glaze on the card surface
        drawRect(
            brush = Brush.verticalGradient(
                0f to optics.innerSheen,
                glazeFraction to Color.Transparent
            )
        )
    }
}

/**
 * Tactile spring micro-compression when pressed, giving buttons and editorial cards
 * physically machined feedback without altering semantics or test tags.
 */
fun Modifier.tactilePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.975f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.65f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tactile_press_scale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Primary editorial folio card with dual-layer optical hairline + inner bevel lighting,
 * subtle overhead studio glaze, and smooth diffused elevation shadow.
 */
@Composable
fun OpticalFolioCard(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    elevation: Dp = 3.dp,
    accentRim: Color? = null,
    content: @Composable () -> Unit
) {
    val optics = LocalOpticalSurfaceTokens.current
    val border = opticalSpecularBorder(width = 0.75.dp, accentHighlight = accentRim)

    val outerAnchorModifier = if (optics.isDark && optics.outerAnchor.alpha > 0f) {
        Modifier.border(width = 0.75.dp, color = optics.outerAnchor, shape = shape)
    } else {
        Modifier
    }

    Surface(
        color = containerColor,
        shape = shape,
        border = border,
        modifier = modifier
            .opticalElevationShadow(
                shape = shape,
                elevation = elevation,
                surfaceColor = containerColor
            )
            .then(outerAnchorModifier)
    ) {
        Box(
            modifier = Modifier.opticalDualBevel(shape = shape, glazeFraction = 0.22f)
        ) {
            content()
        }
    }
}

/**
 * Translucent optical ceramic-glass container for floating docks, mini-players,
 * and elevated toolbars — with zero gray shadow bleed-through.
 */
@Composable
fun OpticalGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    containerColor: Color = LocalOpticalSurfaceTokens.current.glassFill,
    elevation: Dp = 10.dp,
    borderWidth: Dp = 0.75.dp,
    accentRim: Color? = null,
    content: @Composable () -> Unit
) {
    val optics = LocalOpticalSurfaceTokens.current
    val border = opticalSpecularBorder(width = borderWidth, accentHighlight = accentRim)

    val outerAnchorModifier = if (optics.isDark && optics.outerAnchor.alpha > 0f) {
        Modifier.border(width = 0.75.dp, color = optics.outerAnchor, shape = shape)
    } else {
        Modifier
    }

    Surface(
        color = containerColor,
        shape = shape,
        border = border,
        modifier = modifier
            .opticalElevationShadow(
                shape = shape,
                elevation = elevation,
                surfaceColor = containerColor
            )
            .then(outerAnchorModifier)
    ) {
        Box(
            modifier = Modifier.opticalDualBevel(shape = shape, glazeFraction = 0.36f)
        ) {
            content()
        }
    }
}

/**
 * Optical capsule segmented control with physics-driven sliding active indicator.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> OpticalSlidingSegmentedControl(
    items: List<T>,
    selectedItem: T,
    onSelect: (T) -> Unit,
    labelProvider: (T) -> String,
    itemTagProvider: (T) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp,
    itemWidth: Dp? = 56.dp,
    textStyle: TextStyle = MaterialTheme.typography.labelMedium,
    containerTag: String? = null
) {
    val optics = LocalOpticalSurfaceTokens.current
    val selectedIndex = items.indexOf(selectedItem).coerceAtLeast(0)
    val trackPadding = 3.dp

    val outerModifier = modifier
        .height(height)
        .let { base ->
            if (itemWidth != null) {
                base.width(itemWidth * items.size + trackPadding * 2)
            } else {
                base
            }
        }
        .let { if (containerTag != null) it.testTag(containerTag) else it }

    Surface(
        color = if (optics.isDark) {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f)
        },
        shape = RoundedCornerShape(50),
        border = opticalSpecularBorder(width = 0.75.dp),
        modifier = outerModifier
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(trackPadding)
        ) {
            val slotWidth = maxWidth / items.size.coerceAtLeast(1)
            val thumbOffset by animateDpAsState(
                targetValue = slotWidth * selectedIndex,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "optical_segment_thumb_offset"
            )
            val thumbShape = RoundedCornerShape(50)
            val thumbFill = if (optics.isDark) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            }

            // Sliding optical capsule indicator (clean diffused contact shadow, crisp hairline rim)
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .opticalElevationShadow(
                        shape = thumbShape,
                        elevation = if (optics.isDark) 2.5.dp else 2.dp,
                        surfaceColor = thumbFill
                    )
                    .clip(thumbShape)
                    .background(thumbFill)
                    .border(
                        width = 0.75.dp,
                        brush = Brush.verticalGradient(
                            0f to if (optics.isDark) optics.specularTop else optics.specularTop,
                            1f to if (optics.isDark) {
                                optics.specularBottom
                            } else {
                                optics.specularBottom
                            }
                        ),
                        shape = thumbShape
                    )
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { item ->
                    val active = item == selectedItem
                    val textColor by animateColorAsState(
                        targetValue = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "optical_segment_text_color"
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(slotWidth)
                            .fillMaxHeight()
                            .clip(thumbShape)
                            .clickable { onSelect(item) }
                            .testTag(itemTagProvider(item))
                    ) {
                        Text(
                            text = labelProvider(item),
                            style = textStyle.copy(
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = textColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
