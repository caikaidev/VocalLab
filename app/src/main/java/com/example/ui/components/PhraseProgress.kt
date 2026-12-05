package com.example.ui.components

import com.example.data.model.PracticePhrase
import com.example.data.model.PracticeSession

enum class PhraseLearningState(val labelZh: String) {
    UNLEARNED("未学习"),
    PRACTICED("练习过"),
    MASTERED("已达标")
}

data class PhraseProgress(
    val state: PhraseLearningState = PhraseLearningState.UNLEARNED,
    val bestScore: Int? = null,
    val attemptCount: Int = 0,
    val lastPracticedAt: Long? = null,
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
    val attemptsByText = sessions
        .filter { it.mode == "ACCENT" && it.targetText in catalogTexts }
        .groupBy { it.targetText }

    return phrases.associate { phrase ->
        val attempts = attemptsByText[phrase.englishText].orEmpty()
        phrase.englishText to computeSinglePhraseProgress(attempts)
    }
}

private fun computeSinglePhraseProgress(attempts: List<PracticeSession>): PhraseProgress {
    if (attempts.isEmpty()) {
        return PhraseProgress()
    }

    val ordered = attempts.sortedWith(SessionCreatedAtAscending)
    val mastery = computeMastery(ordered)
    val isMastered = mastery.status == MasteryStatus.MASTERED
    val state = if (isMastered) PhraseLearningState.MASTERED else PhraseLearningState.PRACTICED
    val bestScore = ordered.maxOf { it.overallScore }
    val lastPracticedAt = ordered.last().createdAt?.toDate()?.time
    val masteredAt = if (isMastered) {
        val firstMasteredIdx = ordered.indices.firstOrNull { idx ->
            computeMastery(ordered.subList(0, idx + 1)).status == MasteryStatus.MASTERED
        } ?: ordered.lastIndex
        ordered[firstMasteredIdx].createdAt?.toDate()?.time
    } else {
        null
    }

    return PhraseProgress(
        state = state,
        bestScore = bestScore,
        attemptCount = ordered.size,
        lastPracticedAt = lastPracticedAt,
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
