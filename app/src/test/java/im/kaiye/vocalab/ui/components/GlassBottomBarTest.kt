package im.kaiye.vocalab.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import im.kaiye.vocalab.PrimaryNavigationBar
import im.kaiye.vocalab.ui.MainTab
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import im.kaiye.vocalab.ui.theme.glassBackdropSource
import im.kaiye.vocalab.ui.theme.rememberGlassBackdropState
import im.kaiye.vocalab.ui.theme.rememberGlassChromeStyle
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GlassBottomBarTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun playerLayerJoinsTheSameContainerAndCollapsesAway() {
        var playing by mutableStateOf(false)
        var tab by mutableStateOf(MainTab.EAR_TRAINING)
        rule.setContent {
            VocaLabTheme(darkTheme = false) {
                val backdrop = rememberGlassBackdropState()
                val style = rememberGlassChromeStyle()
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .glassBackdropSource(backdrop, true, style.blurRadius, style.saturation)
                    ) { Text("page") }
                    GlassBottomBar(
                        backdrop = backdrop,
                        style = style,
                        showTabs = true,
                        playerVisible = playing,
                        playerContent = { Text("player-controls") },
                        tabsContent = { PrimaryNavigationBar(tab) { tab = it } },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }

        rule.onNodeWithTag("glass_bottom_bar_player_layer").assertDoesNotExist()
        val tabsOnlyHeight = rule.onNodeWithTag("glass_bottom_bar").getBoundsInRoot().let { it.bottom - it.top }

        playing = true
        rule.onNodeWithText("player-controls").assertExists()
        val playerBounds = rule.onNodeWithTag("glass_bottom_bar_player_layer").getBoundsInRoot()
        val barBounds = rule.onNodeWithTag("glass_bottom_bar").getBoundsInRoot()
        val tabBounds = rule.onNodeWithTag("nav_tab_ear_training").getBoundsInRoot()
        assertTrue(barBounds.bottom - barBounds.top > tabsOnlyHeight)
        // Player sits above the tabs, both inside one container.
        assertTrue(playerBounds.bottom <= tabBounds.top)
        assertTrue(playerBounds.top >= barBounds.top && tabBounds.bottom <= barBounds.bottom)

        rule.onNodeWithTag("nav_tab_profile").performClick()
        rule.onNodeWithTag("nav_tab_profile").assertIsSelected()

        playing = false
        rule.onNodeWithTag("glass_bottom_bar_player_layer").assertDoesNotExist()
        val collapsed = rule.onNodeWithTag("glass_bottom_bar").getBoundsInRoot().let { it.bottom - it.top }
        assertTrue(collapsed == tabsOnlyHeight)
    }
}
