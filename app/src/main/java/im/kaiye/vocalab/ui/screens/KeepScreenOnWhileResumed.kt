package im.kaiye.vocalab.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
internal fun KeepScreenOnWhileResumed(enabled: Boolean) {
    if (!enabled) return
    val view = LocalView.current
    LifecycleResumeEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onPauseOrDispose { view.keepScreenOn = previous }
    }
}
