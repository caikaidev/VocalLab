package im.kaiye.vocalab.data.ai

import im.kaiye.vocalab.data.model.DialogueScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DialogueOpeningPromptTest {

    private val sampleScenario = DialogueScenario(
        id = "daily_standup",
        titleZh = "站会同步",
        subtitleZh = "同步昨日完成、今日计划与阻塞点",
        roleDescription = "An engineering team lead running a concise daily standup.",
        openingLineEn = "Morning! Ready for your standup update?",
        openingLineZh = "早安！轮到你同步站会了。",
        difficultyLabel = "工作表达",
        starterHints = emptyList()
    )

    @Test
    fun `buildDialogueOpeningPrompt embeds scenario and shadowed sentence`() {
        val seed = "Yesterday I finished the structured output for the result file, and today I'm wiring it into the main flow."
        val prompt = buildDialogueOpeningPrompt(
            scenario = sampleScenario,
            seedPhraseText = seed,
            accentSpec = "American English (US)"
        )

        assertTrue(prompt.contains("站会同步"))
        assertTrue(prompt.contains(seed))
        assertTrue(prompt.contains("EXACTLY ONE focused opening question"))
    }

    @Test
    fun `buildDialogueTurnPrompt injects shadowing context only when provided`() {
        val seed = "I'm blocked on the test data — the fixture doesn't cover the empty-result case yet."
        val withSeed = buildDialogueTurnPrompt(
            scenario = sampleScenario,
            recentHistory = "Partner: How is the test setup going?",
            accentSpec = "American English (US)",
            seedPhraseText = seed
        )
        val withoutSeed = buildDialogueTurnPrompt(
            scenario = sampleScenario,
            recentHistory = "Partner: How is the test setup going?",
            accentSpec = "American English (US)",
            seedPhraseText = null
        )

        assertTrue(withSeed.contains("Shadowing Context:"))
        assertTrue(withSeed.contains(seed))
        assertFalse(withoutSeed.contains("Shadowing Context:"))
    }

    @Test
    fun `parseDialogueOpeningJson parses clean and fenced json`() {
        val raw = """
            ```json
            {"coachReplyEn":"Morning! How is wiring the structured output into the main flow going?","coachReplyZh":"早安！把结构化输出接入主流程进展如何？"}
            ```
        """.trimIndent()

        val (en, zh) = parseDialogueOpeningJson(raw)
        assertEquals("Morning! How is wiring the structured output into the main flow going?", en)
        assertEquals("早安！把结构化输出接入主流程进展如何？", zh)
    }
}
