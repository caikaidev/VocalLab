package im.kaiye.vocalab.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwrittenDigitsTest {

    @Test
    fun `defines all ten digits 0 through 9 with valid normalized stroke polylines`() {
        assertEquals(10, HandwrittenDigitGlyphs.size)

        for (digit in '0'..'9') {
            val glyph = handwrittenGlyphFor(digit)
            assertNotNull("Missing glyph for digit $digit", glyph)
            glyph!!
            assertEquals(digit, glyph.digit)
            assertTrue("widthRatio must be positive for $digit", glyph.widthRatio in 0.3f..0.9f)
            assertTrue(
                "Digit $digit should have 1 or 2 strokes, got ${glyph.strokes.size}",
                glyph.strokes.size in 1..2
            )

            glyph.strokes.forEachIndexed { strokeIdx, stroke ->
                assertTrue(
                    "Digit $digit stroke $strokeIdx should have at least 2 points",
                    stroke.points.size >= 2
                )
                assertTrue(
                    "Digit $digit stroke $strokeIdx should have positive length",
                    stroke.normalizedLength() > 0.2f
                )
                stroke.points.forEach { pt ->
                    assertTrue("x out of [0,1] for $digit: ${pt.x}", pt.x in 0f..1f)
                    assertTrue("y out of [0,1] for $digit: ${pt.y}", pt.y in 0f..1f)
                }
            }
        }
    }

    @Test
    fun `natural handwritten stroke counts for multi-stroke digits 4 5 and 8`() {
        assertEquals(2, handwrittenGlyphFor('4')!!.strokes.size)
        assertEquals(2, handwrittenGlyphFor('5')!!.strokes.size)
        assertEquals(2, handwrittenGlyphFor('8')!!.strokes.size)
        assertEquals(1, handwrittenGlyphFor('0')!!.strokes.size)
        assertEquals(1, handwrittenGlyphFor('1')!!.strokes.size)
        assertEquals(1, handwrittenGlyphFor('7')!!.strokes.size)
    }

    @Test
    fun `two-digit score timeline sequences digits with 80ms gap and multi-stroke pen lift`() {
        val timeline = buildHandwrittenScoreTimeline(78)

        assertEquals(78, timeline.score)
        assertEquals(listOf('7', '8'), timeline.glyphs.map { it.digit })
        // '7' has 1 stroke, '8' has 2 strokes -> 3 scheduled strokes total
        assertEquals(3, timeline.scheduledStrokes.size)

        val sevenStroke = timeline.scheduledStrokes[0]
        val eightStroke1 = timeline.scheduledStrokes[1]
        val eightStroke2 = timeline.scheduledStrokes[2]

        assertEquals(0L, sevenStroke.startMs)
        assertEquals(HANDWRITTEN_TWO_DIGIT_DURATION_MS, sevenStroke.endMs)
        assertEquals(
            HANDWRITTEN_DIGIT_GAP_MS,
            eightStroke1.startMs - sevenStroke.endMs
        )
        assertEquals(
            HANDWRITTEN_STROKE_GAP_MS,
            eightStroke2.startMs - eightStroke1.endMs
        )
        assertEquals(eightStroke2.endMs, timeline.totalDurationMs)
        assertEquals(800L, timeline.totalDurationMs)
    }

    @Test
    fun `three-digit score 100 follows same digit gap rule and fits within 1500ms budget`() {
        val timeline = buildHandwrittenScoreTimeline(100)

        assertEquals(100, timeline.score)
        assertEquals(listOf('1', '0', '0'), timeline.glyphs.map { it.digit })
        assertEquals(3, timeline.scheduledStrokes.size)

        val d0 = timeline.scheduledStrokes[0]
        val d1 = timeline.scheduledStrokes[1]
        val d2 = timeline.scheduledStrokes[2]

        assertEquals(HANDWRITTEN_DIGIT_GAP_MS, d1.startMs - d0.endMs)
        assertEquals(HANDWRITTEN_DIGIT_GAP_MS, d2.startMs - d1.endMs)
        assertEquals(880L, timeline.totalDurationMs)

        // T23 report entrance (120ms) + ring delay (280ms) + handwritten start offset (150ms) + digits (880ms)
        val totalWithReportEntrance = 120L + 280L + HANDWRITTEN_REVEAL_START_OFFSET_MS + timeline.totalDurationMs
        assertTrue(
            "Total reveal sequence ($totalWithReportEntrance ms) should stay <= 1500ms",
            totalWithReportEntrance <= 1500L
        )
    }

    @Test
    fun `all scores 0 through 100 have ordered non-overlapping strokes within timing budget`() {
        for (score in 0..100) {
            val timeline = buildHandwrittenScoreTimeline(score)
            assertEquals(score, timeline.score)
            assertTrue(timeline.scheduledStrokes.isNotEmpty())

            var prevEnd = 0L
            timeline.scheduledStrokes.forEach { stroke ->
                assertTrue("Stroke start must be >= previous end for $score", stroke.startMs >= prevEnd)
                assertTrue("Stroke end must be > start for $score", stroke.endMs > stroke.startMs)
                prevEnd = stroke.endMs
            }
            assertEquals(prevEnd, timeline.totalDurationMs)

            // From report card appearing (280ms T23 delay + 150ms offset + digits)
            val fromCardAppearMs = 280L + HANDWRITTEN_REVEAL_START_OFFSET_MS + timeline.totalDurationMs
            assertTrue(
                "Score $score reveal from card appear ($fromCardAppearMs ms) exceeded 1500ms",
                fromCardAppearMs <= 1500L
            )
        }
    }

    @Test
    fun `scheduled stroke progress clamps cleanly across elapsed time and clamps out of range scores`() {
        val stroke = ScheduledStroke(digitIndex = 0, strokeIndex = 0, startMs = 100L, endMs = 300L)
        assertEquals(0f, stroke.progressAt(0f), 0.0001f)
        assertEquals(0f, stroke.progressAt(100f), 0.0001f)
        assertEquals(0.5f, stroke.progressAt(200f), 0.0001f)
        assertEquals(1f, stroke.progressAt(300f), 0.0001f)
        assertEquals(1f, stroke.progressAt(500f), 0.0001f)

        assertEquals(0, buildHandwrittenScoreTimeline(-10).score)
        assertEquals(100, buildHandwrittenScoreTimeline(125).score)
    }
}
