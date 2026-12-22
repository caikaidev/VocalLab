package im.kaiye.vocalab.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassChromeStyleTest {

    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    private fun assertReadableOverAnyBackdrop(isDark: Boolean, surface: Color, onSurface: Color, primary: Color) {
        val style = glassChromeStyle(isDark, surface, onSurface)
        // Blur averages what scrolls underneath, so pure black and white bound every real backdrop.
        val backdrops = listOf(Color.Black, Color.White, surface, primary)
        for (backdrop in backdrops) {
            val glass = style.tint.compositeOver(backdrop)
            for ((name, text) in listOf("onSurface" to onSurface, "contentMuted" to style.contentMuted)) {
                val ratio = contrast(text, glass)
                assertTrue("$name over $backdrop (dark=$isDark) = $ratio", ratio >= 4.5f)
            }
        }
        val fallback = style.fallbackFill.compositeOver(surface)
        assertTrue(contrast(style.contentMuted, fallback) >= 4.5f)
    }

    @Test
    fun lightGlassKeepsAaContrast() =
        assertReadableOverAnyBackdrop(false, IvoryBackground, InkOnSurface, DeepTealPrimary)

    @Test
    fun darkGlassKeepsAaContrast() =
        assertReadableOverAnyBackdrop(true, WalnutDarkBackground, ParchmentOnDark, MintTealDarkPrimary)

    @Test
    fun glassStaysTranslucentWhileFallbackIsNearlyOpaque() {
        for (isDark in listOf(false, true)) {
            val style = if (isDark) {
                glassChromeStyle(true, WalnutDarkBackground, ParchmentOnDark)
            } else {
                glassChromeStyle(false, IvoryBackground, InkOnSurface)
            }
            assertTrue(style.tint.alpha in 0.5f..0.8f)
            assertTrue(style.fallbackFill.alpha >= 0.94f)
        }
    }
}
