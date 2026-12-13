import im.kaiye.vocalab.practice.PracticeBook
import kotlin.test.*

class PracticeBookTest {
    private val book = PracticeBook()

    @Test fun resumeAndWrap() {
        assertEquals(book.sentences.first(), book.resume("retired-id"))
        assertEquals("time", book.resume("time").id)
        assertEquals(book.sentences.first(), book.next(book.sentences.last().id))
        assertEquals(book.sentences.size, book.sentences.map { it.id }.distinct().size)
    }

    @Test fun partialOrDuplicateAttemptsDoNotInflateProgress() {
        assertFalse(book.acceptsRecording(0.49))
        assertFalse(book.acceptsRecording(Double.NaN))
        assertTrue(book.acceptsRecording(0.5))
        assertEquals(2, book.completedCount(listOf("tea", "seat", "tea", "retired-id")))
    }
}
