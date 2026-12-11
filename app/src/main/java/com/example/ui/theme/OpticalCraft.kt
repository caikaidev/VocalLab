package com.example.ui.theme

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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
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
 * Directional specular bevel border brush: luminous top catchlight fading into
 * a quiet bottom rim, giving surfaces tactile optical precision.
 */
@Composable
fun opticalSpecularBorder(
    width: Dp = 0.85.dp,
    accentHighlight: Color? = null
): BorderStroke {
    val optics = LocalOpticalSurfaceTokens.current
    val topColor = accentHighlight ?: optics.specularTop
    val brush = remember(topColor, optics.specularMid, optics.specularBottom) {
        Brush.verticalGradient(
            0f to topColor,
            0.35f to optics.specularMid,
            1f to optics.specularBottom
        )
    }
    return BorderStroke(width = width, brush = brush)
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
 * Primary editorial folio card with optical specular bevel lighting, subtle inner top sheen,
 * and restrained ambient depth shadow.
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
    val border = opticalSpecularBorder(width = 0.9.dp, accentHighlight = accentRim)

    Surface(
        color = containerColor,
        shape = shape,
        border = border,
        modifier = modifier.shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = optics.shadowTint,
            spotColor = optics.shadowTint
        )
    ) {
        Box(
            modifier = Modifier.drawBehind {
                // Ultra-subtle top optical glaze catching overhead studio light
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to optics.innerSheen,
                        0.26f to Color.Transparent
                    )
                )
            }
        ) {
            content()
        }
    }
}

/**
 * Translucent optical ceramic-glass container for floating docks, mini-players,
 * and elevated toolbars.
 */
@Composable
fun OpticalGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    containerColor: Color = LocalOpticalSurfaceTokens.current.glassFill,
    elevation: Dp = 10.dp,
    borderWidth: Dp = 1.dp,
    accentRim: Color? = null,
    content: @Composable () -> Unit
) {
    val optics = LocalOpticalSurfaceTokens.current
    val border = opticalSpecularBorder(width = borderWidth, accentHighlight = accentRim)

    Surface(
        color = containerColor,
        shape = shape,
        border = border,
        modifier = modifier.shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = optics.shadowTint,
            spotColor = optics.shadowTint
        )
    ) {
        Box(
            modifier = Modifier.drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to optics.innerSheen,
                        0.45f to Color.Transparent
                    )
                )
            }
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
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
        shape = RoundedCornerShape(50),
        border = opticalSpecularBorder(width = 0.85.dp),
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

            // Sliding optical capsule indicator
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .shadow(
                        elevation = 2.dp,
                        shape = RoundedCornerShape(50),
                        ambientColor = optics.shadowTint,
                        spotColor = optics.shadowTint
                    )
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .border(
                        width = 0.75.dp,
                        brush = Brush.verticalGradient(
                            0f to optics.specularTop,
                            1f to MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                        ),
                        shape = RoundedCornerShape(50)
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
                            .clip(RoundedCornerShape(50))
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
