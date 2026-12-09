package com.example.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.SaveableStateHolder

internal const val TAB_FADE_OUT_DURATION_MS = 150
internal const val TAB_FADE_IN_DURATION_MS = 150
internal const val TAB_FADE_IN_DELAY_MS = 90
internal const val TAB_ENTER_INITIAL_SCALE = 0.92f

/**
 * MD3 fade-through transition for primary tab switches:
 * - Outgoing tab fades out over 150ms (accelerate).
 * - Incoming tab fades in over 150ms after a 90ms delay while scaling 0.92 -> 1.0 (decelerate).
 * - No horizontal slide.
 * - Falls back to an instant switch when system reduced motion (animator_duration_scale == 0) is enabled.
 */
internal fun tabFadeThroughTransitionSpec(reducedMotion: Boolean): ContentTransform {
    if (reducedMotion) {
        return ContentTransform(
            targetContentEnter = EnterTransition.None,
            initialContentExit = ExitTransition.None,
            sizeTransform = null
        )
    }
    val enter = fadeIn(
        animationSpec = tween(
            durationMillis = TAB_FADE_IN_DURATION_MS,
            delayMillis = TAB_FADE_IN_DELAY_MS,
            easing = LinearOutSlowInEasing
        )
    ) + scaleIn(
        initialScale = TAB_ENTER_INITIAL_SCALE,
        animationSpec = tween(
            durationMillis = TAB_FADE_IN_DURATION_MS,
            delayMillis = TAB_FADE_IN_DELAY_MS,
            easing = LinearOutSlowInEasing
        )
    )
    val exit = fadeOut(
        animationSpec = tween(
            durationMillis = TAB_FADE_OUT_DURATION_MS,
            easing = FastOutLinearInEasing
        )
    )
    return ContentTransform(
        targetContentEnter = enter,
        initialContentExit = exit,
        sizeTransform = null
    )
}

/** Keep one peer destination mounted; its saved state survives tab switches and opening Settings. */
@Composable
internal fun MainTabPage(holder: SaveableStateHolder, tab: MainTab, content: @Composable () -> Unit) {
    holder.SaveableStateProvider(tab, content)
}
