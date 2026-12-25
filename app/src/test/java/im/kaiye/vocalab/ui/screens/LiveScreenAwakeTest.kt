package im.kaiye.vocalab.ui.screens

import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveScreenAwakeTest {
    @get:Rule val compose = createComposeRule()
    @Test fun busyResumedScreenRestoresPriorFlagOnPauseEndAndExit() {
        val busy = mutableStateOf(false)
        val visible = mutableStateOf(true)
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle: Lifecycle get() = registry
        }
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                if (visible.value) KeepScreenOnWhileResumed(busy.value)
            }
        }
        compose.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED; busy.value = true }
        compose.runOnIdle { assertTrue(view.keepScreenOn); owner.registry.currentState = Lifecycle.State.STARTED }
        compose.runOnIdle { assertFalse(view.keepScreenOn); owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.runOnIdle { assertTrue(view.keepScreenOn); busy.value = false }
        compose.runOnIdle { assertFalse(view.keepScreenOn); view.keepScreenOn = true; busy.value = true }
        compose.runOnIdle { visible.value = false }
        compose.runOnIdle { assertTrue(view.keepScreenOn); view.keepScreenOn = false }
    }
}
