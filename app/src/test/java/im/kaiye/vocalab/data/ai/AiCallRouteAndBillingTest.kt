package im.kaiye.vocalab.data.ai

import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AiCallRouteAndBillingTest {

    private fun usage(totalTokens: Long, cost: Double) = TokenUsageResult(
        operation = UsageOperation.ACCENT_SCORING,
        modelName = "gemini-test",
        promptTokens = totalTokens,
        candidatesTokens = 0,
        thoughtsTokens = 0,
        totalTokens = totalTokens,
        audioSeconds = 0.0,
        costUsd = cost,
        label = "查词"
    )

    @Test
    fun `ai studio key mode without any key is reported instead of falling back to firebase`() {
        assertEquals(
            AiCallRoute.MISSING_KEY,
            resolveAiCallRoute(AiRouteMode.AI_STUDIO_KEY, hasApiKey = false, hasCustomRelayConfig = false)
        )
    }

    @Test
    fun `ai studio key mode with a key goes direct`() {
        assertEquals(
            AiCallRoute.DIRECT_KEY,
            resolveAiCallRoute(AiRouteMode.AI_STUDIO_KEY, hasApiKey = true, hasCustomRelayConfig = false)
        )
    }

    @Test
    fun `relay only profile keeps the direct client and its existing error`() {
        assertEquals(
            AiCallRoute.DIRECT_KEY,
            resolveAiCallRoute(AiRouteMode.AI_STUDIO_KEY, hasApiKey = false, hasCustomRelayConfig = true)
        )
    }

    @Test
    fun `firebase mode is unchanged`() {
        assertEquals(
            AiCallRoute.FIREBASE_AI,
            resolveAiCallRoute(AiRouteMode.FIREBASE_AI_LOGIC, hasApiKey = false, hasCustomRelayConfig = false)
        )
        assertEquals(
            AiCallRoute.FIREBASE_AI,
            resolveAiCallRoute(AiRouteMode.FIREBASE_AI_LOGIC, hasApiKey = true, hasCustomRelayConfig = true)
        )
    }

    @Test
    fun `api key required exception carries the user facing message`() {
        assertEquals(API_KEY_REQUIRED_MESSAGE, ApiKeyRequiredException().message)
    }

    @Test
    fun `parse failure after billed tokens keeps the usage`() {
        val billed = usage(totalTokens = 120, cost = 0.002)
        try {
            parseBilledResponse(billed) { error("bad json") }
            fail("Expected BilledAiResponseException")
        } catch (e: BilledAiResponseException) {
            assertSame(billed, e.usage)
            assertEquals("bad json", e.message)
            assertTrue(e.cause is IllegalStateException)
        }
    }

    @Test
    fun `parse failure without billed tokens rethrows the original error`() {
        try {
            parseBilledResponse(usage(totalTokens = 0, cost = 0.0)) { error("empty") }
            fail("Expected IllegalStateException")
        } catch (e: BilledAiResponseException) {
            fail("No usage to bill, must not wrap")
        } catch (e: IllegalStateException) {
            assertEquals("empty", e.message)
        }
    }

    @Test
    fun `cancellation is never wrapped`() {
        try {
            parseBilledResponse(usage(totalTokens = 50, cost = 0.001)) { throw CancellationException("stop") }
            fail("Expected CancellationException")
        } catch (e: BilledAiResponseException) {
            fail("Cancellation must propagate as-is")
        } catch (_: CancellationException) {
        }
    }

    @Test
    fun `successful parse returns the value`() {
        assertEquals(42, parseBilledResponse(usage(totalTokens = 10, cost = 0.0001)) { 42 })
    }
}
