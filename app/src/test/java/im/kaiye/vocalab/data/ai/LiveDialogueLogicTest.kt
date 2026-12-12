package im.kaiye.vocalab.data.ai

import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.DialogueScenario
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveDialogueLogicTest {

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
    fun `duration cap helpers clamp and detect 10 minute ceiling accurately`() {
        assertEquals(0, clampLiveDurationSeconds(-5))
        assertEquals(0, clampLiveDurationSeconds(0))
        assertEquals(599, clampLiveDurationSeconds(599))
        assertEquals(LIVE_MAX_DURATION_SECONDS, clampLiveDurationSeconds(600))
        assertEquals(LIVE_MAX_DURATION_SECONDS, clampLiveDurationSeconds(780))

        assertFalse(isLiveDurationCapReached(0))
        assertFalse(isLiveDurationCapReached(599))
        assertTrue(isLiveDurationCapReached(600))
        assertTrue(isLiveDurationCapReached(605))

        assertEquals("00:00", formatLiveDuration(-10))
        assertEquals("00:09", formatLiveDuration(9))
        assertEquals("01:05", formatLiveDuration(65))
        assertEquals("10:00", formatLiveDuration(600))
    }

    @Test
    fun `estimateLiveSessionUsage estimates bidirectional audio tokens under DIALOGUE_TURN and clamps to 600s`() {
        val settings = UserSettings(
            inputPricePer1M = 0.30,
            outputPricePer1M = 2.50
        )

        val zero = estimateLiveSessionUsage(
            durationSeconds = 0,
            modelName = LIVE_MODEL,
            scenarioTitleZh = sampleScenario.titleZh,
            settings = settings
        )
        assertEquals(UsageOperation.DIALOGUE_TURN, zero.operation)
        assertEquals(0L, zero.totalTokens)
        assertEquals(0.0, zero.costUsd, 1e-12)
        assertEquals(0.0, zero.audioSeconds, 1e-12)

        val oneMinute = estimateLiveSessionUsage(
            durationSeconds = 60,
            modelName = LIVE_MODEL,
            scenarioTitleZh = sampleScenario.titleZh,
            settings = settings
        )
        assertEquals(UsageOperation.DIALOGUE_TURN, oneMinute.operation)
        assertEquals(LIVE_MODEL, oneMinute.modelName)
        assertEquals(LIVE_ESTIMATED_INPUT_TOKENS_PER_MINUTE, oneMinute.promptTokens)
        assertEquals(LIVE_ESTIMATED_OUTPUT_TOKENS_PER_MINUTE, oneMinute.candidatesTokens)
        assertEquals(
            LIVE_ESTIMATED_INPUT_TOKENS_PER_MINUTE + LIVE_ESTIMATED_OUTPUT_TOKENS_PER_MINUTE,
            oneMinute.totalTokens
        )
        assertEquals(60.0, oneMinute.audioSeconds, 1e-9)
        val expectedOneMinCost = settings.calculateCostUsd(
            operation = UsageOperation.DIALOGUE_TURN,
            promptTokens = LIVE_ESTIMATED_INPUT_TOKENS_PER_MINUTE,
            candidatesTokens = LIVE_ESTIMATED_OUTPUT_TOKENS_PER_MINUTE,
            thoughtsTokens = 0L
        )
        assertEquals(expectedOneMinCost, oneMinute.costUsd, 1e-12)
        assertTrue(oneMinute.label.contains("站会同步"))

        // Exceeding 10 minutes is clamped to 600.0s (Firestore rules limit)
        val overCap = estimateLiveSessionUsage(
            durationSeconds = 900,
            modelName = LIVE_FALLBACK_MODEL,
            scenarioTitleZh = sampleScenario.titleZh,
            settings = settings
        )
        assertEquals(600.0, overCap.audioSeconds, 1e-9)
        assertEquals(LIVE_ESTIMATED_INPUT_TOKENS_PER_MINUTE * 10L, overCap.promptTokens)
        assertEquals(LIVE_ESTIMATED_OUTPUT_TOKENS_PER_MINUTE * 10L, overCap.candidatesTokens)
        assertEquals(LIVE_FALLBACK_MODEL, overCap.modelName)
    }

    @Test
    fun `LiveTranscriptAccumulator merges same-speaker chunks, splits alternating turns, and clears cleanly`() {
        val acc = LiveTranscriptAccumulator()

        assertTrue(acc.append(LiveSpeaker.USER, null).isEmpty())
        assertTrue(acc.append(LiveSpeaker.USER, "   ").isEmpty())

        acc.append(LiveSpeaker.MODEL, "Hello")
        acc.append(LiveSpeaker.MODEL, " there!")
        acc.append(LiveSpeaker.MODEL, "How was your day?")
        acc.append(LiveSpeaker.USER, "  Yesterday I go")
        acc.append(LiveSpeaker.USER, " to office")
        acc.append(LiveSpeaker.MODEL, "Got it, you went to the office.")

        val entries = acc.snapshot()
        assertEquals(3, entries.size)
        assertEquals(LiveSpeaker.MODEL, entries[0].speaker)
        assertEquals("Hello there! How was your day?", entries[0].text)
        assertEquals(LiveSpeaker.USER, entries[1].speaker)
        assertEquals("Yesterday I go to office", entries[1].text)
        assertEquals(LiveSpeaker.MODEL, entries[2].speaker)
        assertEquals("Got it, you went to the office.", entries[2].text)

        assertTrue(hasReviewableUserTranscript(entries))
        val formatted = formatLiveTranscriptForReview(entries)
        assertTrue(formatted.contains("Partner: Hello there! How was your day?"))
        assertTrue(formatted.contains("Learner: Yesterday I go to office"))

        // Clearing resets entries and reviewable status
        acc.clear()
        assertTrue(acc.snapshot().isEmpty())
        assertFalse(hasReviewableUserTranscript(acc.snapshot()))
    }

    @Test
    fun `hasReviewableUserTranscript returns false when only model lines exist`() {
        val modelOnly = listOf(
            LiveTranscriptEntry(id = "1", speaker = LiveSpeaker.MODEL, text = "Hi there!")
        )
        assertFalse(hasReviewableUserTranscript(modelOnly))
    }

    @Test
    fun `route support, accent voice mapping, and system instruction match spec`() {
        assertTrue(isLiveRouteSupported(AiRouteMode.FIREBASE_AI_LOGIC))
        assertFalse(isLiveRouteSupported(AiRouteMode.AI_STUDIO_KEY))
        assertFalse(isLiveRouteSupported(AiRouteMode.CF_TRANSCRIBE))

        assertEquals("Kore", liveVoiceNameForAccent(AccentType.US))
        assertEquals("Aoede", liveVoiceNameForAccent(AccentType.UK))

        val prompt = buildLiveSystemInstruction(sampleScenario, AccentType.UK)
        assertTrue(prompt.contains("站会同步"))
        assertTrue(prompt.contains("British English (UK)"))
        assertTrue(prompt.contains("AT MOST ONE"))
        assertTrue(prompt.contains("中英混说"))
    }

    @Test
    fun `parseLiveReviewJson parses fenced json and caps items to 5`() {
        val raw = """
            ```json
            {
              "summaryZh": "整体沟通顺畅，注意动词过去式即可。",
              "items": [
                {"originalSentence": "S1", "issueZh": "I1", "naturalExpression": "N1"},
                {"originalSentence": "S2", "issueZh": "I2", "naturalExpression": "N2"},
                {"originalSentence": "S3", "issueZh": "I3", "naturalExpression": "N3"},
                {"originalSentence": "S4", "issueZh": "I4", "naturalExpression": "N4"},
                {"originalSentence": "S5", "issueZh": "I5", "naturalExpression": "N5"},
                {"originalSentence": "S6", "issueZh": "I6", "naturalExpression": "N6"}
              ]
            }
            ```
        """.trimIndent()

        val (summary, items) = parseLiveReviewJson(raw)
        assertEquals("整体沟通顺畅，注意动词过去式即可。", summary)
        assertEquals(LIVE_REVIEW_MAX_ITEMS, items.size)
        assertEquals("S1", items.first().originalSentence)
        assertEquals("S5", items.last().originalSentence)
    }

    @Test
    fun `gpt live usage estimate keeps tokens but zero cost with gpt label`() {
        val usage = estimateLiveSessionUsage(
            durationSeconds = 120,
            modelName = GPT_LIVE_MODEL,
            scenarioTitleZh = "咖啡店点单",
            settings = UserSettings(),
            labelPrefixZh = "GPT Live 实时对话",
            zeroCost = true
        )
        assertEquals(GPT_LIVE_MODEL, usage.modelName)
        assertEquals(0.0, usage.costUsd, 0.0)
        assertTrue(usage.totalTokens > 0)
        assertTrue(usage.label.startsWith("GPT Live 实时对话"))
        assertEquals(120.0, usage.audioSeconds, 0.0)
    }

    @Test
    fun `gpt live voice mapping follows accent`() {
        assertEquals("marin", gptLiveVoiceNameForAccent(AccentType.US))
        assertEquals("cedar", gptLiveVoiceNameForAccent(AccentType.UK))
    }
}
