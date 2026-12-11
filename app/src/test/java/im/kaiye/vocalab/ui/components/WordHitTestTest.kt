package im.kaiye.vocalab.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordHitTestTest {

    @Test
    fun `extracts regular word and trailing punctuation boundary`() {
        val sentence = "We suggest that developers start by using LLM APIs directly: many patterns."
        val devStart = sentence.indexOf("developers")
        assertEquals(
            WordHit("developers", devStart, devStart + "developers".length),
            extractWordAtOffset(sentence, devStart + 3)
        )

        val directlyStart = sentence.indexOf("directly")
        val colonIndex = directlyStart + "directly".length
        assertEquals(
            WordHit("directly", directlyStart, colonIndex),
            extractWordAtOffset(sentence, colonIndex)
        )
    }

    @Test
    fun `preserves contractions and hyphenated compounds`() {
        val sentence = "I'm blocked on the test data — the fixture doesn't cover the empty-result case yet."

        val imStart = sentence.indexOf("I'm")
        assertEquals(
            WordHit("I'm", imStart, imStart + 3),
            extractWordAtOffset(sentence, imStart + 1)
        )

        val doesntStart = sentence.indexOf("doesn't")
        assertEquals(
            WordHit("doesn't", doesntStart, doesntStart + "doesn't".length),
            extractWordAtOffset(sentence, doesntStart + 5)
        )

        val hyphenStart = sentence.indexOf("empty-result")
        assertEquals(
            WordHit("empty-result", hyphenStart, hyphenStart + "empty-result".length),
            extractWordAtOffset(sentence, hyphenStart + 5)
        )
    }

    @Test
    fun `strips surrounding quotes and ignores punctuation-only hits`() {
        val sentence = "Try 'quoted' words — 2026!"
        val quotedStart = sentence.indexOf("quoted")
        assertEquals(
            WordHit("quoted", quotedStart, quotedStart + "quoted".length),
            extractWordAtOffset(sentence, quotedStart)
        )

        val dashIndex = sentence.indexOf('—')
        assertNull(extractWordAtOffset(sentence, dashIndex))

        val yearIndex = sentence.indexOf("2026")
        assertNull(extractWordAtOffset(sentence, yearIndex + 1))

        assertNull(extractWordAtOffset("", 0))
        assertNull(extractWordAtOffset(sentence, -1))
        assertNull(extractWordAtOffset(sentence, sentence.length + 1))
    }

    @Test
    fun `handles offset at end of sentence with and without punctuation`() {
        val noPunct = "Hello world"
        assertEquals(
            WordHit("world", 6, 11),
            extractWordAtOffset(noPunct, noPunct.length)
        )

        val withPunct = "Hello world."
        assertNull(extractWordAtOffset(withPunct, withPunct.length))
        assertEquals(
            WordHit("world", 6, 11),
            extractWordAtOffset(withPunct, withPunct.length - 1)
        )
    }
}
