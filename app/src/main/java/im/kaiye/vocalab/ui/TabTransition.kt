package im.kaiye.vocalab.ui

import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext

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

/**
 * Keep one peer destination mounted so its saved state survives tab switches and Settings,
 * while applying a restrained optical settle reveal on tab switches (respecting reduced motion).
 */
@Composable
internal fun MainTabPage(holder: SaveableStateHolder, tab: MainTab, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var previousTab by remember { mutableStateOf(tab) }
    val revealProgress = remember { Animatable(1f) }

    LaunchedEffect(tab) {
        if (tab != previousTab) {
            previousTab = tab
            val animScale = runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                )
            }.getOrDefault(1f)
            if (animScale <= 0f) {
                revealProgress.snapTo(1f)
            } else {
                revealProgress.snapTo(0f)
                revealProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 180,
                        easing = LinearOutSlowInEasing
                    )
                )
            }
        }
    }

    val p = revealProgress.value
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = 0.84f + 0.16f * p
                val s = 0.985f + 0.015f * p
                scaleX = s
                scaleY = s
            }
    ) {
        holder.SaveableStateProvider(tab, content)
    }
}
