package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PronunciationReport
import im.kaiye.vocalab.data.model.WordFeedback
import im.kaiye.vocalab.data.model.WordRating

enum class ScoreDimension(val labelZh: String, val genericFocusHintZh: String) {
    ACCURACY(
        labelZh = "音素准确",
        genericFocusHintZh = "重点打磨「音素准确」，对照示范把元音和词尾辅音发完整"
    ),
    FLUENCY(
        labelZh = "语流连贯",
        genericFocusHintZh = "重点打磨「语流连贯」，减少句中停顿，按意群顺畅说下来"
    ),
    INTONATION(
        labelZh = "语调自然",
        genericFocusHintZh = "重点打磨「语调自然」，跟着示范模仿句子的升降调起伏"
    ),
    RHYTHM(
        labelZh = "重音节奏",
        genericFocusHintZh = "重点打磨「重音节奏」，拉开关键词重读与虚词弱读的对比"
    )
}

fun weakestScoreDimension(report: PronunciationReport): ScoreDimension = listOf(
    ScoreDimension.ACCURACY to report.accuracyScore,
    ScoreDimension.FLUENCY to report.fluencyScore,
    ScoreDimension.INTONATION to report.intonationScore,
    ScoreDimension.RHYTHM to report.rhythmScore
).minBy { it.second }.first

fun pickWeakestWordFeedback(wordFeedbacks: List<WordFeedback>): WordFeedback? {
    val nonGood = wordFeedbacks.filter {
        it.rating != WordRating.GOOD && it.word.isNotBlank()
    }
    if (nonGood.isEmpty()) return null
    return nonGood.firstOrNull { it.rating == WordRating.NEEDS_WORK } ?: nonGood.first()
}

fun buildReportFocusSentence(report: PronunciationReport): String {
    val weakestDim = weakestScoreDimension(report)
    val weakestWord = pickWeakestWordFeedback(report.wordFeedbacks)
        ?: return weakestDim.genericFocusHintZh

    val word = weakestWord.word.trim()
    val cleanedTip = extractFirstClause(weakestWord.tip)
    if (cleanedTip.isNotEmpty()) {
        return "先攻『$word』（${weakestDim.labelZh}）：$cleanedTip"
    }

    val ipa = weakestWord.expectedIpa.trim()
    return if (ipa.isNotEmpty()) {
        "先攻『$word』$ipa，重点打磨${weakestDim.labelZh}"
    } else {
        "先攻『$word』，重点打磨${weakestDim.labelZh}"
    }
}

private fun extractFirstClause(rawTip: String): String {
    val trimmed = rawTip.trim().replace(Regex("\\s+"), " ")
    if (trimmed.isEmpty()) return ""
    val firstSentence = trimmed
        .split('。', '；', '\n')
        .firstOrNull { it.isNotBlank() }
        ?.trim()
        ?.trimEnd('。', '；', '，', ',', ';', '.')
        .orEmpty()
    if (firstSentence.isEmpty()) return ""
    return if (firstSentence.length > 40) {
        firstSentence.take(39) + "…"
    } else {
        firstSentence
    }
}
