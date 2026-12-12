package im.kaiye.vocalab.ui

import im.kaiye.vocalab.data.firestore.matchesSavedPractice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PracticeOutboxTest {
    @get:Rule val temp = TemporaryFolder()

    private fun session(mode: String) = PendingSessionSave(
        mode, "US", "Tea", "Two teas", "Two teas", 81, 82, 83, 84, 85, "Try again", listOf("tea")
    )

    @Test fun serverAcknowledgementRequiresTheSameOwnerAndContent() {
        val local = mapOf("userId" to "owner", "mode" to "ACCENT", "overallScore" to 81,
            "weakWords" to listOf("tea"), "createdAt" to "pending")
        val saved = local + mapOf("overallScore" to 81L, "createdAt" to "confirmed")
        assertTrue(matchesSavedPractice(local, saved))
        assertFalse(matchesSavedPractice(local, saved + ("userId" to "other")))
        assertFalse(matchesSavedPractice(local, saved + ("overallScore" to 82L)))
        assertFalse(matchesSavedPractice(local, saved - "weakWords"))
    }

    @Test fun concurrentFailureSurvivesBothOutcomesOfAnOlderRetry() = runBlocking {
        for (success in listOf(true, false)) {
            val owner = "owner-$success"
            val queue = PracticeOutbox(temp.root, owner)
            val a = session("TYPING")
            val b = session("DIALOGUE")
            queue.submit(a) { false }
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val retry = launch {
                queue.retry {
                    started.complete(Unit)
                    release.await()
                    success
                }
            }
            started.await()
            queue.submit(b) { false }
            release.complete(Unit)
            retry.join()
            val recovered = mutableSetOf<PendingSessionSave>()
            PracticeOutbox(temp.root, owner).retry { recovered.add(it); true }
            assertEquals(if (success) setOf(b) else setOf(a, b), recovered)
        }
    }

    @Test fun accountIsolationAndAckLossKeepStableIdsAcrossRestart() = runBlocking {
        val queue = PracticeOutbox(temp.root, "owner")
        val server = mutableMapOf<String, PendingSessionSave>()
        val items = List(12) { session("ACCENT") }
        items.forEach { item ->
            queue.submit(item) { server[it.id] = it; false }
        }
        PracticeOutbox(temp.root, "other").retry { error("Cross-account write") }
        val restarted = PracticeOutbox(temp.root, "owner")
        restarted.restore()
        assertNotNull(restarted.warning)
        var attempts = 0
        restarted.retry {
            attempts++
            assertEquals(it, server[it.id])
            true
        }
        assertEquals(12, attempts)
        assertNull(restarted.warning)
        PracticeOutbox(temp.root, "owner").retry { error("Already acknowledged") }
    }

    @Test fun cancellationAfterLocalWriteLeavesAnEditableRetry() = runBlocking {
        val item = session("DIALOGUE")
        val started = CompletableDeferred<Unit>()
        val job = launch {
            PracticeOutbox(temp.root, "owner").submit(item) {
                started.complete(Unit)
                kotlinx.coroutines.awaitCancellation()
            }
        }
        started.await()
        job.cancel()
        job.join()
        val restored = mutableListOf<PendingSessionSave>()
        PracticeOutbox(temp.root, "owner").retry { restored.add(it); true }
        assertEquals(listOf(item), restored)
    }
}
