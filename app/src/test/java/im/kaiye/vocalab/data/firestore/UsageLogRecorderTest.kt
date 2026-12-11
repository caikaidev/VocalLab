package im.kaiye.vocalab.data.firestore

import im.kaiye.vocalab.core.MonthlyCostCapGuard
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class UsageLogRecorderTest {

    private fun usage(cost: Double) = TokenUsageResult(
        operation = UsageOperation.ACCENT_SCORING,
        modelName = "gemini-test",
        promptTokens = 10,
        candidatesTokens = 5,
        thoughtsTokens = 0,
        totalTokens = 15,
        audioSeconds = 0.0,
        costUsd = cost,
        label = "test"
    )

    private class Harness(var uid: String? = "user-a") {
        var failWrites = true
        val written = mutableListOf<String>()
        val guard = MonthlyCostCapGuard(capProvider = { 100.0 }, nowMillisProvider = { 1_000L })
        private var nextId = 0
        val recorder = UsageLogRecorder(
            saveUsageLog = { _, logId ->
                if (failWrites) {
                    Result.failure(IllegalStateException("offline"))
                } else {
                    written.add(logId)
                    Result.success(Unit)
                }
            },
            costCapGuard = guard,
            currentUserId = { uid },
            nowMillis = { 1_000L },
            idGenerator = { "log-${nextId++}" }
        )
    }

    @Test
    fun `failed write stays queued and counted by the cost cap`() = runTest {
        val h = Harness()
        val confirmed = h.recorder.record(usage(0.5))

        assertFalse(confirmed)
        assertEquals(1, h.recorder.failedCount.value)
        assertEquals(listOf("log-0"), h.recorder.snapshot().map { it.logId })
        assertEquals(0.5, h.guard.currentMonthSpentUsd(), 1e-9)
    }

    @Test
    fun `retry reuses the same log id and clears the queue on success`() = runTest {
        val h = Harness()
        h.recorder.record(usage(0.5))
        h.failWrites = false

        val remaining = h.recorder.retryFailed()

        assertEquals(0, remaining)
        assertEquals(listOf("log-0"), h.written)
        assertEquals(0, h.recorder.failedCount.value)
        assertEquals(0.5, h.guard.currentMonthSpentUsd(), 1e-9)
    }

    @Test
    fun `successful write is not queued`() = runTest {
        val h = Harness().apply { failWrites = false }
        assertTrue(h.recorder.record(usage(0.2)))
        assertEquals(0, h.recorder.failedCount.value)
        assertTrue(h.recorder.snapshot().isEmpty())
    }

    @Test
    fun `cancelled write stays queued`() = runTest {
        val guard = MonthlyCostCapGuard(capProvider = { 100.0 })
        val recorder = UsageLogRecorder(
            saveUsageLog = { _, _ -> throw CancellationException("left screen") },
            costCapGuard = guard,
            currentUserId = { "user-a" },
            idGenerator = { "log-x" }
        )
        try {
            recorder.record(usage(0.3))
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
        }
        assertEquals(1, recorder.failedCount.value)
    }

    @Test
    fun `markConfirmed drops entries already present in the synced ledger`() = runTest {
        val h = Harness()
        h.recorder.record(usage(0.1))
        h.recorder.record(usage(0.2))

        h.recorder.markConfirmed(listOf("log-0", "unknown"))

        assertEquals(1, h.recorder.failedCount.value)
        assertEquals(listOf("log-1"), h.recorder.snapshot().map { it.logId })
    }

    @Test
    fun `retry skips entries of another user and session start discards them`() = runTest {
        val h = Harness(uid = "user-a")
        h.recorder.record(usage(0.4))
        h.failWrites = false
        h.uid = "user-b"

        assertEquals(1, h.recorder.retryFailed())
        assertTrue(h.written.isEmpty())

        h.recorder.onUserSessionStarted("user-b")
        assertEquals(0, h.recorder.failedCount.value)
        assertTrue(h.recorder.snapshot().isEmpty())
    }

    @Test
    fun `session start re-registers the user's unconfirmed spend with a reset guard`() = runTest {
        val h = Harness(uid = "user-a")
        h.recorder.record(usage(0.7))
        h.guard.resetForUserSwitch()
        assertEquals(0.0, h.guard.currentMonthSpentUsd(), 1e-9)

        h.recorder.onUserSessionStarted("user-a")

        assertEquals(1, h.recorder.failedCount.value)
        assertEquals(0.7, h.guard.currentMonthSpentUsd(), 1e-9)
    }
}
