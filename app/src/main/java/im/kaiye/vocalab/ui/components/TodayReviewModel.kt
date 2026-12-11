package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import java.util.Calendar
import java.util.TimeZone

const val TODAY_REVIEW_MAX_ITEMS = 3

enum class TodayReviewPriority(val rank: Int, val labelZh: String) {
    ACTIVE_WEAK_WORD(0, "含薄弱词"),
    PROGRESSED(1, "已进步待达标"),
    PRACTICED(2, "待巩固")
}

data class TodayReviewItem(
    val targetText: String,
    val phrase: PracticePhrase?,
    val sourceTopic: String,
    val lastIssueSummary: String,
    val priority: TodayReviewPriority,
    val lastPracticedAtMillis: Long,
    val lastOverallScore: Int,
    val activeWeakWords: List<String> = emptyList()
)

internal fun startOfDayMillis(
    timeMillis: Long,
    timeZone: TimeZone = TimeZone.getDefault()
): Long {
    return Calendar.getInstance(timeZone).apply {
        timeInMillis = timeMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

internal fun weakestDimensionOfSession(session: PracticeSession): Pair<ScoreDimension, Int> = listOf(
    ScoreDimension.ACCURACY to session.accuracyScore,
    ScoreDimension.FLUENCY to session.fluencyScore,
    ScoreDimension.INTONATION to session.intonationScore,
    ScoreDimension.RHYTHM to session.rhythmScore
).minBy { it.second }

/**
 * Pure, history-derived Today Review recommendation engine (T27 / Issue #39).
 *
 * Candidates: sentences with at least one ACCENT [PracticeSession].
 * Excluded: sentences already practiced today (including unsynced sessions with null createdAt)
 * and mastered sentences without any ungraduated weak words.
 * Priority:
 * 1. Sentences containing ungraduated weak words ([TodayReviewPriority.ACTIVE_WEAK_WORD])
 * 2. Progressed but not yet mastered sentences ([TodayReviewPriority.PROGRESSED])
 * 3. Practiced but not yet progressed sentences ([TodayReviewPriority.PRACTICED])
 * Tie-break within the same priority: earliest last-practiced timestamp first (longest time ago first).
 */
fun computeTodayReviewRecommendations(
    phrases: List<PracticePhrase>,
    sessions: List<PracticeSession>,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
    maxItems: Int = TODAY_REVIEW_MAX_ITEMS
): List<TodayReviewItem> {
    if (maxItems <= 0) return emptyList()

    val allAccentSessions = sessions.filter { it.mode == "ACCENT" && it.targetText.isNotBlank() }
    val geminiAccentSessions = allAccentSessions.filter { it.isGeminiAccentSession() }
    if (geminiAccentSessions.isEmpty()) return emptyList()

    val startOfToday = startOfDayMillis(nowMillis, timeZone)
    val phraseByText = phrases.associateBy { it.englishText.trim() }
    val wordMastery = computeWordMastery(geminiAccentSessions)

    val activeWeakWordsBySentence = LinkedHashMap<String, MutableList<String>>()
    for (entry in wordMastery.activeWeakWords) {
        for (sentence in entry.weakSentences) {
            activeWeakWordsBySentence.getOrPut(sentence) { mutableListOf() }.add(entry.word)
        }
    }

    // Both Gemini formal sessions and CF transcribe sessions count as practiced today
    // for Today Review completion judgment.
    val practicedTodayTexts = allAccentSessions
        .filter { session ->
            val millis = session.createdAt?.toDate()?.time
            millis == null || millis >= startOfToday
        }
        .mapTo(HashSet()) { it.targetText.trim() }

    val attemptsByText = geminiAccentSessions.groupBy { it.targetText.trim() }
    val candidates = ArrayList<TodayReviewItem>(attemptsByText.size)

    for ((targetText, attempts) in attemptsByText) {
        if (targetText in practicedTodayTexts) continue

        val ordered = attempts.sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
        val latest = ordered.last()
        val lastPracticedAtMillis = latest.createdAt?.toDate()?.time ?: continue

        val mastery = computeMastery(ordered)
        val isMastered = mastery.status == MasteryStatus.MASTERED
        val firstScore = ordered.first().overallScore
        val bestScore = ordered.maxOf { it.overallScore }
        val isProgressed = !isMastered && (bestScore - firstScore >= PROGRESS_SCORE_DELTA)
        val sentenceWeakWords = activeWeakWordsBySentence[targetText].orEmpty()

        val priority = when {
            sentenceWeakWords.isNotEmpty() -> TodayReviewPriority.ACTIVE_WEAK_WORD
            isProgressed -> TodayReviewPriority.PROGRESSED
            !isMastered -> TodayReviewPriority.PRACTICED
            else -> continue
        }

        val matchedPhrase = phraseByText[targetText]
        val sourceTopic = if (matchedPhrase != null) {
            "${matchedPhrase.level.labelZh} · ${matchedPhrase.titleZh}"
        } else {
            latest.title.trim().ifBlank { "自定义句" }
        }

        val (lowestDim, lowestScore) = weakestDimensionOfSession(latest)
        val latestWeakSet = latest.weakWords
            .map(::normalizeWeakWord)
            .filter { it.isNotEmpty() }
            .toSet()
        val prioritizedWeakWords = sentenceWeakWords.sortedByDescending { it in latestWeakSet }

        val lastIssueSummary = if (prioritizedWeakWords.isNotEmpty()) {
            val wordText = prioritizedWeakWords.take(2).joinToString("、")
            "薄弱词「$wordText」未毕业 · 上次${lowestDim.labelZh} ${lowestScore}分"
        } else {
            "上次最低项：${lowestDim.labelZh} ${lowestScore}分（总分 ${latest.overallScore}）"
        }

        candidates.add(
            TodayReviewItem(
                targetText = targetText,
                phrase = matchedPhrase,
                sourceTopic = sourceTopic,
                lastIssueSummary = lastIssueSummary,
                priority = priority,
                lastPracticedAtMillis = lastPracticedAtMillis,
                lastOverallScore = latest.overallScore,
                activeWeakWords = prioritizedWeakWords
            )
        )
    }

    return candidates
        .sortedWith(
            compareBy<TodayReviewItem> { it.priority.rank }
                .thenBy { it.lastPracticedAtMillis }
                .thenBy { it.targetText }
        )
        .take(maxItems)
}
