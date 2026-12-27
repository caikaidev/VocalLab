package im.kaiye.vocalab.data.audio

import kotlinx.coroutines.delay

enum class SpeechSpeed(val rate: Float, val label: String) {
    NORMAL(1f, "正常速"),
    SLOW(0.9f, "慢速");

    companion object {
        fun fromStored(value: String): SpeechSpeed? = when (value) {
            "SPEED_0_6", "SPEED_0_8", "0.6x", "0.8x", SLOW.name, SLOW.label -> SLOW
            "SPEED_1_0", "SPEED_1_2", "1.0x", "1.2x", NORMAL.name, NORMAL.label -> NORMAL
            else -> null
        }
    }
}

internal const val SPEECH_GAP_MS = 500L

private val clauseStarts = setOf("and", "but", "so", "or", "because", "when", "while", "if", "although", "which", "then")
private val phraseStarts = setOf("at", "in", "on", "for", "with", "from", "before", "after", "to", "about", "by")
private val unfinished = phraseStarts + setOf("a", "the", "my", "your", "an", "and", "of")
private val titles = setOf("mr", "ms", "mrs", "dr", "prof", "e.g", "i.e", "u.s", "u.k")

/** Inclusive word ranges. Only trust curriculum boundaries when all words still match. */
internal fun speechGroups(tokens: List<KaraokeWordToken>, chunks: List<String> = emptyList()): List<IntRange> {
    if (tokens.isEmpty()) return emptyList()
    if (chunks.size > 1) {
        val parts = chunks.map(::tokenizeSentenceWords).filter { it.isNotEmpty() }
        if (parts.flatten().map { it.cleanWord } == tokens.map { it.cleanWord }) {
            var offset = 0
            return parts.map { part -> (offset until offset + part.size).also { offset += part.size } }
        }
    }
    val groups = mutableListOf<IntRange>()
    var start = 0
    fun finish(end: Int) {
        while (end - start >= 6) {
            val choices = (start + 3)..minOf(start + 7, end - 3)
            val clause = choices.firstOrNull { tokens[it].cleanWord in clauseStarts }
            if (clause == null && end - start <= 8) break
            val next = clause ?: choices.firstOrNull { tokens[it].cleanWord in phraseStarts }
                ?: choices.lastOrNull { tokens[it - 1].cleanWord !in unfinished }
                ?: (start + 5)
            groups.add(start until next)
            start = next
        }
        if (start < end) groups.add(start until end)
        start = end
    }
    tokens.forEachIndexed { i, token ->
        val last = token.displayText.trimEnd('"', '”', '’', ')', '\'').lastOrNull()
        if (last in listOf(',', ';', ':', '!', '?', '—', '。', '，') ||
            (last == '.' && token.cleanWord !in titles)
        ) finish(i + 1)
    }
    finish(tokens.size)
    return groups
}

/** Each local utterance has its own character offsets and clock. Hold the last word between them. */
internal suspend fun playSpeechGroups(
    text: String,
    speed: SpeechSpeed,
    chunks: List<String> = emptyList(),
    onProgress: (Int, Float) -> Unit = { _, _ -> },
    speak: suspend (String, List<KaraokeWordToken>, (Int, Float) -> Unit) -> Unit
) {
    val tokens = tokenizeSentenceWords(text)
    if (tokens.isEmpty()) return
    if (speed == SpeechSpeed.NORMAL) return speak(text, tokens, onProgress)
    for (range in speechGroups(tokens, chunks)) {
        if (range.first > 0) delay(SPEECH_GAP_MS)
        val part = text.substring(tokens[range.first].startChar, tokens[range.last].endChar)
        speak(part, tokenizeSentenceWords(part)) { word, fraction ->
            onProgress(range.first + word, (range.first + fraction * (range.last - range.first + 1)) / tokens.size)
        }
        onProgress(range.last, (range.last + 1f) / tokens.size)
    }
}
