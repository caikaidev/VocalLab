package im.kaiye.vocalab

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import im.kaiye.vocalab.ui.MainTab
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrimaryNavigationBarBadgeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun pendingReviewCountShowsNumericBadgeInsideProfileTab() {
        var selected: MainTab? = null
        rule.setContent {
            VocaLabTheme(darkTheme = false) {
                PrimaryNavigationBar(
                    selectedTab = MainTab.ACCENT,
                    reviewBadgeCount = 3,
                    onSelect = { selected = it }
                )
            }
        }
        rule.waitForIdle()

        // The badge is nested under the merged selectable tab node, so it is only
        // visible in the unmerged semantics tree.
        val badge = rule.onNodeWithTag("nav_tab_profile_review_badge", useUnmergedTree = true)
        badge.assertExists()
        rule.onNodeWithText("3", useUnmergedTree = true).assertExists()

        // The badge must sit fully inside the 复习 tab slot and not spill over the bar.
        val badgeBounds = badge.getBoundsInRoot()
        val tabBounds = rule.onNodeWithTag("nav_tab_profile").getBoundsInRoot()
        assertTrue(badgeBounds.left < badgeBounds.right)
        assertTrue(badgeBounds.top < badgeBounds.bottom)
        assertTrue(badgeBounds.top >= tabBounds.top)
        assertTrue(badgeBounds.bottom <= tabBounds.bottom)
        assertTrue(badgeBounds.left >= tabBounds.left)
        assertTrue(badgeBounds.right <= tabBounds.right)

        rule.onNodeWithTag("nav_tab_profile").performClick()
        assertTrue(selected == MainTab.PROFILE)
    }

    @Test
    fun zeroPendingReviewsHidesBadgeAndNinePlusCapsLargeCounts() {
        val count = mutableIntStateOf(0)
        rule.setContent {
            VocaLabTheme(darkTheme = false) {
                PrimaryNavigationBar(
                    selectedTab = MainTab.PROFILE,
                    reviewBadgeCount = count.intValue,
                    onSelect = {}
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("nav_tab_profile_review_badge", useUnmergedTree = true).assertDoesNotExist()

        rule.runOnUiThread { count.intValue = 12 }
        rule.waitForIdle()
        rule.onNodeWithTag("nav_tab_profile_review_badge", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("9+", useUnmergedTree = true).assertExists()
        assertTrue(rule.onAllNodesWithText("12").fetchSemanticsNodes().isEmpty())
    }
}
