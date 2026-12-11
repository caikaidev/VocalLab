package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession

const val PROGRESS_SCORE_DELTA = 10

enum class PhraseLearningState(val labelZh: String) {
    UNLEARNED("未学习"),
    PRACTICED("练习过"),
    PROGRESSED("已进步"),
    MASTERED("已达标")
}

data class PhraseProgress(
    val state: PhraseLearningState = PhraseLearningState.UNLEARNED,
    val bestScore: Int? = null,
    val firstScore: Int? = null,
    val attemptCount: Int = 0,
    val lastPracticedAt: Long? = null,
    val progressedAt: Long? = null,
    val masteredAt: Long? = null
)

data class PhraseLearningGroup(
    val state: PhraseLearningState,
    val phrases: List<PracticePhrase>
)

private val SessionCreatedAtAscending = Comparator<PracticeSession> { a, b ->
    val ta = a.createdAt
    val tb = b.createdAt
    when {
        ta == null && tb == null -> 0
        ta == null -> 1
        tb == null -> -1
        else -> ta.compareTo(tb)
    }
}

fun computePhraseProgressMap(
    phrases: List<PracticePhrase>,
    sessions: List<PracticeSession>
): Map<String, PhraseProgress> {
    if (phrases.isEmpty()) return emptyMap()

    val catalogTexts = phrases.mapTo(HashSet(phrases.size)) { it.englishText }
    val allAccentByText = sessions
        .filter { it.mode == "ACCENT" && it.targetText in catalogTexts }
        .groupBy { it.targetText }

    return phrases.associate { phrase ->
        val allAttempts = allAccentByText[phrase.englishText].orEmpty()
        phrase.englishText to computeSinglePhraseProgress(allAttempts)
    }
}

private fun computeSinglePhraseProgress(allAttempts: List<PracticeSession>): PhraseProgress {
    if (allAttempts.isEmpty()) {
        return PhraseProgress()
    }

    val allOrdered = allAttempts.sortedWith(SessionCreatedAtAscending)
    val totalAttemptCount = allOrdered.size
    val lastPracticedAt = allOrdered.last().createdAt?.toDate()?.time

    val geminiOrdered = allOrdered.filter { it.isGeminiAccentSession() }
    if (geminiOrdered.isEmpty()) {
        return PhraseProgress(
            state = PhraseLearningState.UNLEARNED,
            bestScore = null,
            firstScore = null,
            attemptCount = totalAttemptCount,
            lastPracticedAt = lastPracticedAt,
            progressedAt = null,
            masteredAt = null
        )
    }

    val mastery = computeMastery(geminiOrdered)
    val isMastered = mastery.status == MasteryStatus.MASTERED
    val firstScore = geminiOrdered.first().overallScore
    val bestScore = geminiOrdered.maxOf { it.overallScore }
    val isProgressed = !isMastered && (bestScore - firstScore >= PROGRESS_SCORE_DELTA)
    val state = when {
        isMastered -> PhraseLearningState.MASTERED
        isProgressed -> PhraseLearningState.PROGRESSED
        else -> PhraseLearningState.PRACTICED
    }
    val progressedAt = if (isProgressed) {
        val firstProgressedIdx = geminiOrdered.indices.firstOrNull { idx ->
            geminiOrdered[idx].overallScore - firstScore >= PROGRESS_SCORE_DELTA
        } ?: geminiOrdered.lastIndex
        geminiOrdered[firstProgressedIdx].createdAt?.toDate()?.time
    } else {
        null
    }
    val masteredAt = if (isMastered) {
        val firstMasteredIdx = geminiOrdered.indices.firstOrNull { idx ->
            computeMastery(geminiOrdered.subList(0, idx + 1)).status == MasteryStatus.MASTERED
        } ?: geminiOrdered.lastIndex
        geminiOrdered[firstMasteredIdx].createdAt?.toDate()?.time
    } else {
        null
    }

    return PhraseProgress(
        state = state,
        bestScore = bestScore,
        firstScore = firstScore,
        attemptCount = totalAttemptCount,
        lastPracticedAt = lastPracticedAt,
        progressedAt = progressedAt,
        masteredAt = masteredAt
    )
}

fun pickContinueLearningPhrase(
    phrases: List<PracticePhrase>,
    progressByText: Map<String, PhraseProgress>
): PracticePhrase {
    require(phrases.isNotEmpty()) { "phrases must not be empty" }

    val practiced = phrases.filter { phrase ->
        progressByText[phrase.englishText]?.state == PhraseLearningState.PRACTICED
    }
    if (practiced.isNotEmpty()) {
        return practiced.maxBy { phrase ->
            progressByText[phrase.englishText]?.lastPracticedAt ?: Long.MAX_VALUE
        }
    }

    val firstUnlearned = phrases.firstOrNull { phrase ->
        (progressByText[phrase.englishText]?.state ?: PhraseLearningState.UNLEARNED) ==
            PhraseLearningState.UNLEARNED
    }
    if (firstUnlearned != null) {
        return firstUnlearned
    }

    val progressed = phrases.filter { phrase ->
        progressByText[phrase.englishText]?.state == PhraseLearningState.PROGRESSED
    }
    if (progressed.isNotEmpty()) {
        return progressed.minBy { phrase ->
            val progress = progressByText[phrase.englishText]
            progress?.progressedAt ?: progress?.lastPracticedAt ?: Long.MAX_VALUE
        }
    }

    return phrases.minBy { phrase ->
        val progress = progressByText[phrase.englishText]
        progress?.masteredAt ?: progress?.lastPracticedAt ?: Long.MAX_VALUE
    }
}

fun groupPhrasesByLearningState(
    phrases: List<PracticePhrase>,
    progressByText: Map<String, PhraseProgress>
): List<PhraseLearningGroup> {
    val grouped = phrases.groupBy { phrase ->
        progressByText[phrase.englishText]?.state ?: PhraseLearningState.UNLEARNED
    }
    return PhraseLearningState.entries.mapNotNull { state ->
        val items = grouped[state].orEmpty()
        if (items.isEmpty()) null else PhraseLearningGroup(state = state, phrases = items)
    }
}
