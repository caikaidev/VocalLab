package im.kaiye.vocalab.ui

import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.core.LiveEngine
import im.kaiye.vocalab.core.MonthlyCostCapGuard
import im.kaiye.vocalab.data.ai.GPT_LIVE_MODEL
import im.kaiye.vocalab.data.ai.LIVE_FALLBACK_MODEL
import im.kaiye.vocalab.data.ai.LIVE_MODEL
import im.kaiye.vocalab.data.ai.LiveDialogueReviewResult
import im.kaiye.vocalab.data.ai.LiveReviewItem
import im.kaiye.vocalab.data.model.DialogueScenario
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.UserSettings
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveDialogueControllerTest {

    private val scenario = DialogueScenario(
        id = "coffee_shop",
        titleZh = "咖啡店点单",
        subtitleZh = "自然完成点单与加冰少糖等要求",
        roleDescription = "A friendly barista taking an order.",
        openingLineEn = "Hi! What can I get started for you?",
        openingLineZh = "你好，想喝点什么？",
        difficultyLabel = "日常用话",
        starterHints = emptyList()
    )

    private class FakeSessionHandle : LiveSessionHandle {
        override var transportClosed = false
        var closeCalls = 0
        override suspend fun close() {
            closeCalls += 1
        }
    }

    @Test fun timeoutAndCancellationIgnoreLateCallbacks() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val callbacks = mutableListOf<(String?, String?) -> Unit>()
        val controller = LiveDialogueController(backgroundScope, MonthlyCostCapGuard(capProvider = { 6.0 }),
            { AiRouteMode.FIREBASE_AI_LOGIC }, { _, _, _, _ -> error("unused") }, {}, {},
            connector = object : LiveSessionConnector {
                override suspend fun connectAndStart(modelName: String, systemInstruction: String, voiceName: String,
                    onTranscript: (String?, String?) -> Unit): LiveSessionHandle {
                    callbacks += onTranscript
                    kotlinx.coroutines.awaitCancellation()
                }
            }, ioDispatcher = dispatcher)
        controller.start(UserSettings())
        runCurrent()
        controller.endSession(triggerReview = false)
        callbacks.first()("stale", null)
        runCurrent()
        assertEquals(LiveSessionStatus.IDLE, controller.state.value.status)
        controller.start(UserSettings())
        advanceTimeBy(20_001)
        callbacks[1]("late primary", null)
        advanceTimeBy(20_001)
        assertEquals(LiveSessionStatus.ERROR, controller.state.value.status)
        assertTrue(controller.state.value.transcript.isEmpty())
    }

    @Test
    fun `prevents duplicate start while connecting or active and resets cleanly after end`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val connectGate = CompletableDeferred<Unit>()
        var connectCalls = 0
        val handles = mutableListOf<FakeSessionHandle>()
        val recordedUsages = mutableListOf<TokenUsageResult>()

        val controller = LiveDialogueController(
            scope = backgroundScope,
            costCapGuard = MonthlyCostCapGuard(capProvider = { 6.0 }),
            routeModeProvider = { AiRouteMode.FIREBASE_AI_LOGIC },
            reviewTranscript = { _, _, _, _ -> error("Should not be called without user transcript") },
            recordUsage = { recordedUsages.add(it) },
            onAiFailureSideEffects = {},
            connector = object : LiveSessionConnector {
                override suspend fun connectAndStart(
                    modelName: String,
                    systemInstruction: String,
                    voiceName: String,
                    onTranscript: (String?, String?) -> Unit
                ): LiveSessionHandle {
                    connectCalls += 1
                    onTranscript("early", null)
                    connectGate.await()
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.currentCoroutineContext()).launch {
                        kotlinx.coroutines.awaitCancellation()
                    }
                    return FakeSessionHandle().also { handles.add(it) }
                }
            },
            clockMillis = { testScheduler.currentTime },
            ioDispatcher = dispatcher,
            initialScenario = scenario
        )

        val settings = UserSettings()
        controller.start(settings)
        controller.start(settings) // duplicate while connecting -> ignored
        runCurrent()
        assertEquals(LiveSessionStatus.CONNECTING, controller.state.value.status)
        assertEquals(1, connectCalls)

        connectGate.complete(Unit)
        runCurrent()
        assertEquals(LiveSessionStatus.ACTIVE, controller.state.value.status)
        assertEquals(LIVE_MODEL, controller.state.value.connectedModelName)
        assertEquals("early", controller.state.value.transcript.single().text)

        controller.start(settings) // duplicate while active -> ignored
        runCurrent()
        assertEquals(1, connectCalls)

        advanceTimeBy(5_000L)
        runCurrent()
        controller.endSession(triggerReview = false)
        runCurrent()

        assertEquals(LiveSessionStatus.ENDED, controller.state.value.status)
        assertEquals(1, handles.first().closeCalls)
        assertEquals(1, recordedUsages.size)
        assertEquals(UsageOperation.DIALOGUE_TURN, recordedUsages.first().operation)

        // State resets cleanly so a brand-new session can start again
        controller.start(settings)
        runCurrent()
        assertEquals(LiveSessionStatus.ACTIVE, controller.state.value.status)
        assertEquals(2, connectCalls)
        handles.last().transportClosed = true
        advanceTimeBy(1_001)
        assertEquals(LiveSessionStatus.ERROR, controller.state.value.status)
        assertEquals(1, handles.last().closeCalls)
    }

    @Test
    fun `falls back to secondary model on primary failure and reports both errors when both fail`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val attemptedModels = mutableListOf<String>()
        var failFallback = false

        val controller = LiveDialogueController(
            scope = backgroundScope,
            costCapGuard = MonthlyCostCapGuard(capProvider = { 6.0 }),
            routeModeProvider = { AiRouteMode.FIREBASE_AI_LOGIC },
            reviewTranscript = { _, _, _, _ -> error("Unused") },
            recordUsage = {},
            onAiFailureSideEffects = {},
            connector = object : LiveSessionConnector {
                override suspend fun connectAndStart(
                    modelName: String,
                    systemInstruction: String,
                    voiceName: String,
                    onTranscript: (String?, String?) -> Unit
                ): LiveSessionHandle {
                    attemptedModels.add(modelName)
                    if (modelName == LIVE_MODEL) {
                        throw IllegalStateException("primary 404 not found")
                    }
                    if (failFallback) {
                        throw IllegalStateException("fallback 503 unavailable")
                    }
                    return FakeSessionHandle()
                }
            },
            clockMillis = { testScheduler.currentTime },
            ioDispatcher = dispatcher,
            initialScenario = scenario
        )

        // Case 1: Primary fails, fallback succeeds
        controller.start(UserSettings())
        runCurrent()
        assertEquals(listOf(LIVE_MODEL, LIVE_FALLBACK_MODEL), attemptedModels)
        assertEquals(LiveSessionStatus.ACTIVE, controller.state.value.status)
        assertEquals(LIVE_FALLBACK_MODEL, controller.state.value.connectedModelName)

        controller.stopIfActive(triggerReview = false)
        runCurrent()

        // Case 2: Both fail -> readable Chinese error with both original error reasons
        attemptedModels.clear()
        failFallback = true
        controller.start(UserSettings())
        runCurrent()
        assertEquals(listOf(LIVE_MODEL, LIVE_FALLBACK_MODEL), attemptedModels)
        assertEquals(LiveSessionStatus.ERROR, controller.state.value.status)
        val err = controller.state.value.errorMessage.orEmpty()
        assertTrue(err.contains(LIVE_MODEL))
        assertTrue(err.contains(LIVE_FALLBACK_MODEL))
        assertTrue(err.contains("primary 404 not found"))
        assertTrue(err.contains("fallback 503 unavailable"))
    }

    @Test
    fun `blocks start when monthly cost cap exceeded or non-Firebase route active`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var connectCalls = 0
        var routeMode = AiRouteMode.AI_STUDIO_KEY
        val guard = MonthlyCostCapGuard(capProvider = { 1.0 }, nowMillisProvider = { 10_000L })
        guard.recordPendingUsage("already-spent", costUsd = 1.5, timestampMillis = 10_000L)

        val controller = LiveDialogueController(
            scope = backgroundScope,
            costCapGuard = guard,
            routeModeProvider = { routeMode },
            reviewTranscript = { _, _, _, _ -> error("Unused") },
            recordUsage = {},
            onAiFailureSideEffects = {},
            connector = object : LiveSessionConnector {
                override suspend fun connectAndStart(
                    modelName: String,
                    systemInstruction: String,
                    voiceName: String,
                    onTranscript: (String?, String?) -> Unit
                ): LiveSessionHandle {
                    connectCalls += 1
                    return FakeSessionHandle()
                }
            },
            ioDispatcher = dispatcher,
            initialScenario = scenario
        )

        // Blocked by non-Firebase route
        controller.start(UserSettings())
        runCurrent()
        assertEquals(0, connectCalls)
        assertEquals(LiveSessionStatus.ERROR, controller.state.value.status)
        assertTrue(controller.state.value.errorMessage.orEmpty().contains("Firebase"))

        // Switch to Firebase -> blocked by MonthlyCostCap
        routeMode = AiRouteMode.FIREBASE_AI_LOGIC
        controller.start(UserSettings())
        runCurrent()
        assertEquals(0, connectCalls)
        assertEquals(LiveSessionStatus.ERROR, controller.state.value.status)
        assertNotNull(guard.activeViolation.value)
    }

    @Test
    fun `auto ends at duration cap, records usage, and isolates review failures from session billing`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val handle = FakeSessionHandle()
        val recordedUsages = mutableListOf<TokenUsageResult>()
        var transcriptSink: ((String?, String?) -> Unit)? = null
        var failReview = true

        val controller = LiveDialogueController(
            scope = backgroundScope,
            costCapGuard = MonthlyCostCapGuard(capProvider = { 6.0 }),
            routeModeProvider = { AiRouteMode.FIREBASE_AI_LOGIC },
            reviewTranscript = { _, entries, _, _ ->
                if (failReview) {
                    kotlinx.coroutines.withTimeout(1L) { kotlinx.coroutines.awaitCancellation() }
                }
                LiveDialogueReviewResult(
                    summaryZh = "表达清楚。",
                    items = listOf(
                        LiveReviewItem(
                            originalSentence = entries.first { it.speaker.name == "USER" }.text,
                            issueZh = "可更礼貌地用 I'd like。",
                            naturalExpression = "I'd like an iced latte, please."
                        )
                    ),
                    usage = TokenUsageResult(
                        operation = UsageOperation.DIALOGUE_TURN,
                        modelName = "gemini-4-hydrogen",
                        promptTokens = 200L,
                        candidatesTokens = 100L,
                        thoughtsTokens = 0L,
                        totalTokens = 300L,
                        audioSeconds = 0.0,
                        costUsd = 0.0003,
                        label = "实时对话复盘 · 咖啡店点单"
                    )
                )
            },
            recordUsage = { recordedUsages.add(it) },
            onAiFailureSideEffects = {},
            connector = object : LiveSessionConnector {
                override suspend fun connectAndStart(
                    modelName: String,
                    systemInstruction: String,
                    voiceName: String,
                    onTranscript: (String?, String?) -> Unit
                ): LiveSessionHandle {
                    transcriptSink = onTranscript
                    return handle
                }
            },
            clockMillis = { testScheduler.currentTime },
            maxDurationSeconds = 5,
            ioDispatcher = dispatcher,
            initialScenario = scenario
        )

        controller.start(UserSettings())
        runCurrent()
        transcriptSink?.invoke("I want iced latte", null)
        transcriptSink?.invoke(null, "Sure! What size would you like?")
        runCurrent()

        assertEquals(2, controller.state.value.transcript.size)

        // Advance to 5s cap -> auto-ends, records session usage, runs review (which fails cleanly)
        advanceTimeBy(5_010L)
        runCurrent()

        assertEquals(LiveSessionStatus.ENDED, controller.state.value.status)
        assertTrue(controller.state.value.endedByDurationCap)
        assertEquals(1, handle.closeCalls)
        assertEquals(1, recordedUsages.size)
        assertEquals(5.0, recordedUsages.first().audioSeconds, 1e-9)
        assertTrue((controller.state.value.reviewState as LiveReviewState.Error).messageZh.contains("超时"))
        assertEquals(2, controller.state.value.transcript.size)

        // Retry review succeeds without affecting original session usage
        failReview = false
        controller.retryReview(UserSettings())
        runCurrent()

        val ready = controller.state.value.reviewState as LiveReviewState.Ready
        assertEquals("表达清楚。", ready.summaryZh)
        assertEquals(1, ready.items.size)
        assertEquals(2, recordedUsages.size)
        assertFalse(controller.state.value.isBusy)
    }

    @Test fun reviewRespectsCapAndChangingScenarioCancelsWithoutTimeoutError() = runTest {
        val guard = MonthlyCostCapGuard(capProvider = { 1.0 }, nowMillisProvider = { 10_000L })
        var attempts = 0
        var failures = 0
        val controller = LiveDialogueController(
            scope = backgroundScope,
            costCapGuard = guard,
            routeModeProvider = { AiRouteMode.FIREBASE_AI_LOGIC },
            reviewTranscript = { _, _, _, _ ->
                attempts++
                kotlinx.coroutines.withTimeout(500L) { kotlinx.coroutines.awaitCancellation() }
            },
            recordUsage = {},
            onAiFailureSideEffects = { failures++ },
            connector = object : LiveSessionConnector {
                override suspend fun connectAndStart(
                    modelName: String, systemInstruction: String, voiceName: String,
                    onTranscript: (String?, String?) -> Unit
                ): LiveSessionHandle {
                    onTranscript("Tea please", null)
                    return FakeSessionHandle()
                }
            },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        controller.start(UserSettings())
        runCurrent()
        controller.endSession()
        runCurrent()
        assertTrue(controller.state.value.reviewState is LiveReviewState.Loading)
        controller.selectScenario(scenario)
        advanceTimeBy(1_000)
        assertTrue(controller.state.value.reviewState is LiveReviewState.Idle)
        assertEquals(0, failures)
        controller.start(UserSettings())
        runCurrent()
        guard.recordPendingUsage("call", costUsd = 1.5, timestampMillis = 10_000L)
        controller.endSession()
        runCurrent()
        assertTrue(controller.state.value.reviewState is LiveReviewState.Error)
        controller.retryReview(UserSettings())
        runCurrent()
        assertEquals(1, attempts)
    }

    @Test
    fun `gpt engine bypasses firebase route and cost cap and records zero cost usage`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val recordedUsages = mutableListOf<TokenUsageResult>()
        var reviewCalls = 0
        var gptConnectCalls = 0
        var gptModelName: String? = null
        var gptVoiceName: String? = null
        val handle = FakeSessionHandle()

        val controller = LiveDialogueController(
            scope = backgroundScope,
            // 费用上限为 0：Gemini 引擎会被守卫拦下，GPT 引擎应直接放行。
            costCapGuard = MonthlyCostCapGuard(capProvider = { 0.0 }),
            routeModeProvider = { AiRouteMode.AI_STUDIO_KEY },
            reviewTranscript = { _, _, _, _ -> reviewCalls++; error("Unexpected cross-provider review") },
            recordUsage = { recordedUsages.add(it) },
            onAiFailureSideEffects = {},
            connector = object : LiveSessionConnector {
                override suspend fun connectAndStart(
                    modelName: String,
                    systemInstruction: String,
                    voiceName: String,
                    onTranscript: (String?, String?) -> Unit
                ): LiveSessionHandle = error("Gemini connector must not be used for GPT engine")
            },
            liveEngineProvider = { LiveEngine.GPT },
            gptConnector = object : LiveSessionConnector {
                override suspend fun connectAndStart(
                    modelName: String,
                    systemInstruction: String,
                    voiceName: String,
                    onTranscript: (String?, String?) -> Unit
                ): LiveSessionHandle {
                    onTranscript("Hello", null)
                    gptConnectCalls += 1
                    gptModelName = modelName
                    gptVoiceName = voiceName
                    return handle
                }
            },
            clockMillis = { testScheduler.currentTime },
            ioDispatcher = dispatcher,
            initialScenario = scenario
        )

        controller.start(UserSettings())
        runCurrent()

        assertEquals(LiveSessionStatus.ACTIVE, controller.state.value.status)
        assertEquals(1, gptConnectCalls)
        assertEquals(GPT_LIVE_MODEL, gptModelName)
        assertEquals("marin", gptVoiceName)
        assertEquals(GPT_LIVE_MODEL, controller.state.value.connectedModelName)

        advanceTimeBy(3_000L)
        runCurrent()
        controller.endSession(reachedDurationCap = false, triggerReview = true)
        controller.retryReview(UserSettings())
        runCurrent()

        assertEquals(LiveSessionStatus.ENDED, controller.state.value.status)
        assertEquals(1, handle.closeCalls)
        assertEquals(1, recordedUsages.size)
        val usage = recordedUsages.first()
        assertEquals(0, reviewCalls)
        assertTrue(controller.state.value.reviewState is LiveReviewState.Skipped)
        assertEquals("Hello", controller.state.value.transcript.single().text)
        assertEquals(GPT_LIVE_MODEL, usage.modelName)
        assertEquals(0.0, usage.costUsd, 0.0)
        assertTrue(usage.label.startsWith("GPT Live 实时对话"))
    }
}
