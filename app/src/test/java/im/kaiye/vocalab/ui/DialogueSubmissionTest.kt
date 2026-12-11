package im.kaiye.vocalab.ui

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class DialogueSubmissionTest {
    @Test fun pauseFailureAndLocalReviewKeepTheOriginalTurn() = runTest {
        val submission = DialogueSubmission<ByteArray>()
        val audio = byteArrayOf(1, 2, 3)
        var requests = 0
        var formalTurns = 0
        val review = mutableMapOf<String, ByteArray>()
        var hitLimit: (() -> Unit)? = null
        var finishes = 0
        onDialogueMicTap(false, finish = { finishes++ }) { hitLimit = it }
        delay(8_000)
        assertEquals(0, finishes)
        requireNotNull(hitLimit).invoke()
        assertEquals(0, finishes)
        assertEquals(0, requests)
        onDialogueMicTap(true, finish = { finishes++ }) { error("Unexpected second capture") }
        assertEquals(1, finishes)
        try {
            submission.finish(null, { error("Unexpected review") }, { audio }) {
                requests++
                throw IOException("Simulated offline")
            }
            fail("Expected offline failure")
        } catch (_: IOException) {
            assertSame(audio, submission.pending)
        }
        val retake = byteArrayOf(4, 5)
        submission.finish("original", { review[it] = retake }, { error("Unexpected scoring turn") }) { formalTurns++ }
        assertSame(retake, review["original"])
        assertSame(audio, submission.pending)
        assertEquals(1, requests)
        assertEquals(0, formalTurns)
    }
}
