package com.example.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.isSystemReducedMotionEnabled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TabTransitionTest {

    @Test
    fun fadeThroughConstantsMatchMd3Spec() {
        assertEquals(150, TAB_FADE_OUT_DURATION_MS)
        assertEquals(150, TAB_FADE_IN_DURATION_MS)
        assertEquals(90, TAB_FADE_IN_DELAY_MS)
        assertEquals(0.92f, TAB_ENTER_INITIAL_SCALE, 0.0001f)
    }

    @Test
    fun reducedMotionUsesInstantNoAnimationTransition() {
        val spec = tabFadeThroughTransitionSpec(reducedMotion = true)
        assertEquals(EnterTransition.None, spec.targetContentEnter)
        assertEquals(ExitTransition.None, spec.initialContentExit)
        assertNull(spec.sizeTransform)
    }

    @Test
    fun normalMotionUsesFadeThroughWithoutSizeTransform() {
        val spec = tabFadeThroughTransitionSpec(reducedMotion = false)
        assertNotEquals(EnterTransition.None, spec.targetContentEnter)
        assertNotEquals(ExitTransition.None, spec.initialContentExit)
        assertNull(spec.sizeTransform)
    }

    @Test
    fun systemReducedMotionReflectsAnimatorDurationScale() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
        assertTrue(isSystemReducedMotionEnabled(context))

        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        assertFalse(isSystemReducedMotionEnabled(context))
    }
}
