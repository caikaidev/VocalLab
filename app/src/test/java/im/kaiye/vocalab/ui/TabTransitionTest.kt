package im.kaiye.vocalab.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import im.kaiye.vocalab.PrimaryNavigationBar
import im.kaiye.vocalab.SecondaryBackNavigation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TabTransitionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun normalMotion() = switchAndReturn(1f)
    @Test fun reducedMotion() = switchAndReturn(0f)

    private fun switchAndReturn(scale: Float) {
        val resolver = rule.activity.contentResolver
        val previous = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        try {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
            rule.setContent {
                var tab by remember { mutableStateOf(MainTab.ACCENT) }
                var settings by remember { mutableStateOf(false) }
                val holder = rememberSaveableStateHolder()
                SecondaryBackNavigation(false, settings, false, {}, { settings = false }, {})
                Column {
                    if (settings) Text("设置页") else {
                        PrimaryNavigationBar(tab) { tab = it }
                        MainTabPage(holder, tab) {
                            var position by rememberSaveable { mutableIntStateOf(0) }
                            val scroll = rememberScrollState()
                            Button(onClick = { position++ }) { Text("${tab.name}:$position") }
                            Text("offset=${scroll.value}")
                            Column(Modifier.height(65.dp).verticalScroll(scroll)) {
                                repeat(16) { Text("line-$it", Modifier.height(30.dp)) }
                            }
                        }
                        Button(onClick = { settings = true }) { Text("打开设置") }
                    }
                }
            }
            rule.onNodeWithText("ACCENT:0").performClick()
            rule.onNodeWithText("line-8").performScrollTo()
            rule.onNodeWithText("offset=0").assertDoesNotExist()
            // Deliver a burst in a single UI turn, before recomposition or indicator animation.
            val taps = listOf(MainTab.EAR_TRAINING, MainTab.PROFILE, MainTab.ACCENT, MainTab.DIALOGUE).map { tab ->
                rule.onNodeWithTag("nav_tab_${tab.name.lowercase()}").fetchSemanticsNode()
                    .config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
            }
            rule.runOnIdle { taps.forEach { it() } }
            rule.onNodeWithTag("nav_tab_dialogue").assertIsSelected()
            repeat(2) {
                for (tab in listOf(MainTab.EAR_TRAINING, MainTab.PROFILE, MainTab.DIALOGUE, MainTab.ACCENT)) {
                    rule.onNodeWithTag("nav_tab_${tab.name.lowercase()}").performClick()
                    rule.onNodeWithTag("nav_tab_${tab.name.lowercase()}").assertIsSelected()
                    rule.onNodeWithText("${tab.name}:${if (tab == MainTab.ACCENT) 1 else 0}").assertExists()
                }
            }
            rule.onNodeWithText("offset=0").assertDoesNotExist()
            rule.onNodeWithText("打开设置").performClick()
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.onNodeWithText("ACCENT:1").assertExists()
        } finally { Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, previous) }
    }
}
