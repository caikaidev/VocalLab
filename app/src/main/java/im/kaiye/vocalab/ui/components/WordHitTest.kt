package im.kaiye.vocalab.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult

data class WordHit(
    val word: String,
    val start: Int,
    val endExclusive: Int
)

private fun isCoreWordChar(ch: Char): Boolean = ch.isLetterOrDigit()

private fun isWordJoiner(ch: Char): Boolean = ch == '\'' || ch == '\u2019' || ch == '-'

/**
 * Extracts the English word and its [start, endExclusive) bounds around [rawOffset].
 * Handles contractions (e.g. "doesn't", "I'm") and hyphenated words (e.g. "empty-result")
 * while stripping surrounding spaces and punctuation.
 */
fun extractWordAtOffset(text: String, rawOffset: Int): WordHit? {
    if (text.isEmpty() || rawOffset < 0 || rawOffset > text.length) return null

    val anchor = when {
        rawOffset < text.length && isCoreWordChar(text[rawOffset]) -> rawOffset
        rawOffset < text.length &&
            isWordJoiner(text[rawOffset]) &&
            rawOffset > 0 &&
            rawOffset + 1 < text.length &&
            isCoreWordChar(text[rawOffset - 1]) &&
            isCoreWordChar(text[rawOffset + 1]) -> rawOffset
        rawOffset > 0 && isCoreWordChar(text[rawOffset - 1]) -> rawOffset - 1
        else -> return null
    }

    var start = anchor
    while (start > 0) {
        val prev = text[start - 1]
        when {
            isCoreWordChar(prev) -> start--
            start >= 2 && isWordJoiner(prev) && isCoreWordChar(text[start - 2]) -> start--
            else -> break
        }
    }

    var end = anchor + 1
    while (end < text.length) {
        val curr = text[end]
        when {
            isCoreWordChar(curr) -> end++
            end + 1 < text.length && isWordJoiner(curr) && isCoreWordChar(text[end + 1]) -> end++
            else -> break
        }
    }

    val word = text.substring(start, end)
    if (!word.any { it.isLetter() }) return null
    return WordHit(word = word, start = start, endExclusive = end)
}

/**
 * Maps a pointer position inside a laid-out sentence Text to the hit word,
 * ignoring empty whitespace past line bounds.
 */
fun hitTestWordAtPosition(
    text: String,
    layoutResult: TextLayoutResult,
    position: Offset,
    horizontalTolerancePx: Float = 16f
): WordHit? {
    if (text.isEmpty() || layoutResult.lineCount <= 0) return null
    if (position.y < 0f || position.y > layoutResult.size.height.toFloat()) return null

    val line = layoutResult.getLineForVerticalPosition(position.y)
    val lineLeft = layoutResult.getLineLeft(line)
    val lineRight = layoutResult.getLineRight(line)
    if (position.x < lineLeft - horizontalTolerancePx || position.x > lineRight + horizontalTolerancePx) {
        return null
    }

    val offset = layoutResult.getOffsetForPosition(position)
    return extractWordAtOffset(text, offset)
}
