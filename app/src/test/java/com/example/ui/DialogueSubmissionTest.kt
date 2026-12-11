package com.example.ui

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
        delay(8_000)
        assertEquals(0, requests)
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
