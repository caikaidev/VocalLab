package im.kaiye.vocalab.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import im.kaiye.vocalab.data.ai.WordLookupResult
import im.kaiye.vocalab.ui.WordLookupState
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WordCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun lookupKeepsAudioAndSentenceAvailableButRequiresSuccessToSave() {
        val word = "documentation"
        val sentence = "I need to update the documentation."
        var state by mutableStateOf<WordLookupState>(WordLookupState.Loading(word))
        val actions = mutableListOf<String>()
        rule.setContent {
            VocaLabTheme(darkTheme = false) {
                WordLookupPopupCard(
                    word = word,
                    sentence = sentence,
                    state = state,
                    isPlayingSentence = false,
                    isLoadingSentence = false,
                    isPlayingAudio = false,
                    isLoadingAudio = false,
                    isInVocabularyBook = false,
                    onPlayAudio = { actions.add("word") },
                    onPlaySentence = { actions.add("sentence") },
                    onAddToVocabularyBook = { actions.add("save") },
                    onRetry = { actions.add("retry") },
                    onDismiss = {}
                )
            }
        }
        rule.onNodeWithTag("word_lookup_vocab_button").assertDoesNotExist()
        rule.runOnIdle { state = WordLookupState.Error(word, "释义获取失败") }
        rule.onNodeWithTag("word_lookup_ipa").assertTextEquals("/ˌdɑkjəmənˈteɪʃən/")
        rule.onNodeWithTag("word_lookup_vocab_button").assertDoesNotExist()
        rule.onNodeWithTag("word_lookup_meaning").assertDoesNotExist()
        rule.onNodeWithText(sentence).performScrollTo().assertIsDisplayed()
        for (tag in listOf("word_lookup_play_button", "word_lookup_play_sentence", "word_lookup_retry_button")) {
            rule.onNodeWithTag(tag).performScrollTo().performClick()
        }
        rule.runOnIdle {
            state = WordLookupState.Success(WordLookupResult(word, "", "文档", ""))
        }
        rule.onNodeWithTag("word_lookup_vocab_button").performScrollTo().performClick()
        assertEquals(listOf("word", "sentence", "retry", "save"), actions)
    }

    @Test
    fun noSourceHidesSentencePlayback() {
        rule.setContent {
            WordCardSentence("test", "  ", false, false, {}, "sentence_play")
        }
        rule.onNodeWithTag("sentence_play").assertDoesNotExist()
    }
}
