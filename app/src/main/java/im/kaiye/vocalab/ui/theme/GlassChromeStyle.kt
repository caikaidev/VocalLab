package im.kaiye.vocalab.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Tokens for frosted chrome. Tint alphas are chosen so that chrome text keeps WCAG AA (4.5:1)
 * contrast over the page colors it can float above; see GlassChromeStyleTest.
 */
@Immutable
data class GlassChromeStyle(
    val tint: Color,
    val fallbackFill: Color,
    val glaze: Color,
    val rimTop: Color,
    val rimBottom: Color,
    val contentMuted: Color,
    val divider: Color,
    val blurRadius: Dp,
    val saturation: Float
)

fun glassChromeStyle(isDark: Boolean, surface: Color, onSurface: Color): GlassChromeStyle =
    if (isDark) {
        GlassChromeStyle(
            tint = lerp(surface, onSurface, 0.07f).copy(alpha = 0.74f),
            fallbackFill = lerp(surface, onSurface, 0.07f).copy(alpha = 0.96f),
            glaze = Color.White.copy(alpha = 0.06f),
            rimTop = Color.White.copy(alpha = 0.24f),
            rimBottom = Color.White.copy(alpha = 0.05f),
            contentMuted = lerp(onSurface, surface, 0.10f),
            divider = onSurface.copy(alpha = 0.10f),
            blurRadius = 30.dp,
            saturation = 1.25f
        )
    } else {
        GlassChromeStyle(
            tint = lerp(surface, Color.White, 0.6f).copy(alpha = 0.66f),
            fallbackFill = lerp(surface, Color.White, 0.6f).copy(alpha = 0.95f),
            glaze = Color.White.copy(alpha = 0.45f),
            rimTop = Color.White.copy(alpha = 0.90f),
            rimBottom = onSurface.copy(alpha = 0.10f),
            contentMuted = lerp(onSurface, surface, 0.12f),
            divider = onSurface.copy(alpha = 0.08f),
            blurRadius = 30.dp,
            saturation = 1.4f
        )
    }

@Composable
fun rememberGlassChromeStyle(): GlassChromeStyle {
    val isDark = LocalOpticalSurfaceTokens.current.isDark
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    return remember(isDark, surface, onSurface) { glassChromeStyle(isDark, surface, onSurface) }
}
