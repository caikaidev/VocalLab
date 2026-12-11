package im.kaiye.vocalab.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import im.kaiye.vocalab.data.model.DialogueTurn
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DialogueReviewBubbleTest {
    @get:Rule val compose = createComposeRule()

    @Test fun reviewIsOptionalAndLocalActionsBelongToTheSelectedTurn() {
        var plays = 0
        var retakes = 0
        compose.setContent {
            VocaLabTheme {
                UserTurnBubble(DialogueTurn(id = "tea", speaker = "user", englishText = "我想要 tea",
                    naturalAlternative = "I'd like some tea."), true, false, true, false, false, false,
                    onRetake = { retakes++ }, onPlayReview = {}, onReplaySelf = { plays++ }, onPlayAlternative = {})
            }
        }
        compose.onNodeWithText("I'd like some tea.").assertDoesNotExist()
        compose.onNodeWithText("复盘这一句").performClick()
        compose.onNodeWithText("I'd like some tea.").assertExists()
        compose.onNodeWithText("听我的原声").performClick()
        compose.onNodeWithText("就地重说（仅本地）").performClick()
        assertEquals(1, plays)
        assertEquals(1, retakes)
    }
}
