package im.kaiye.vocalab.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassBackdropTest {

    @Test
    fun blurNeedsRenderEffect() {
        assertFalse(isGlassBlurSupported(24))
        assertFalse(isGlassBlurSupported(30))
        assertTrue(isGlassBlurSupported(31))
        assertTrue(isGlassBlurSupported(36))
    }

    @Test
    fun belowApi31TheSurfaceUsesTheOpaqueFallback() {
        assertFalse(glassUsesBlur(sdkInt = 30, hasBlurredContent = true))
        assertFalse(glassUsesBlur(sdkInt = 31, hasBlurredContent = false))
        assertTrue(glassUsesBlur(sdkInt = 31, hasBlurredContent = true))
    }

    @Test
    fun downsampledRadiusMatchesFullResolutionSigma() {
        val full = 30f
        val scale = 8f
        val small = blurRadiusToDownsampledPx(full, scale)
        val fullSigma = 0.57735f * full + 0.5f
        val smallSigma = 0.57735f * small + 0.5f
        assertEquals(fullSigma / scale, smallSigma, 0.0001f)
        assertEquals(0f, blurRadiusToDownsampledPx(0f, scale), 0f)
        assertEquals(0f, blurRadiusToDownsampledPx(30f, 0f), 0f)
    }

    @Test
    fun captureSliceCoversBandPlusMarginAndClampsToSource() {
        assertEquals(GlassCaptureSlice(1700, 2100), glassCaptureSlice(2400, 1800, 200, 100))
        // Band touching the bottom edge: margin below is clipped to the source height.
        assertEquals(GlassCaptureSlice(2000, 2400), glassCaptureSlice(2400, 2100, 300, 100))
        // Band near the top.
        assertEquals(GlassCaptureSlice(0, 250), glassCaptureSlice(2400, 50, 100, 100))
        assertNull(glassCaptureSlice(0, 0, 100, 10))
        assertNull(glassCaptureSlice(2400, 0, 0, 10))
    }
}
