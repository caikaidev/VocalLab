package im.kaiye.vocalab.core

import java.util.Calendar
import java.util.TimeZone

const val VOCABULARY_MASTERY_NEW = DEFAULT_VOCABULARY_MASTERY
const val VOCABULARY_MASTERY_LEARNING = 1
const val VOCABULARY_MASTERY_MASTERED = 2

enum class VocabularyMasteryState(val level: Int, val labelZh: String) {
    NEW(VOCABULARY_MASTERY_NEW, "新词"),
    LEARNING(VOCABULARY_MASTERY_LEARNING, "学习中"),
    MASTERED(VOCABULARY_MASTERY_MASTERED, "已掌握")
}

fun masteryStateOf(mastery: Int): VocabularyMasteryState = when {
    mastery >= VOCABULARY_MASTERY_MASTERED -> VocabularyMasteryState.MASTERED
    mastery >= VOCABULARY_MASTERY_LEARNING -> VocabularyMasteryState.LEARNING
    else -> VocabularyMasteryState.NEW
}

/**
 * Converts a timestamp into a monotonic local calendar day integer (YYYYMMDD),
 * compatible with minSdk 24 without java.time desugaring.
 */
fun localCalendarDayKey(
    timeMillis: Long,
    timeZone: TimeZone = TimeZone.getDefault()
): Int {
    val cal = Calendar.getInstance(timeZone).apply {
        timeInMillis = timeMillis
    }
    val year = cal.get(Calendar.YEAR)
    val month = cal.get(Calendar.MONTH) + 1
    val day = cal.get(Calendar.DAY_OF_MONTH)
    return year * 10_000 + month * 100 + day
}

data class VocabularyMasteryTransition(
    val previousState: VocabularyMasteryState,
    val newState: VocabularyMasteryState,
    val newMastery: Int,
    val newLastPassedDayKey: Int?,
    val newlyMastered: Boolean
)

/**
 * Pure mastery state machine for T44:
 * - NEW (0) --[pass 1]--> LEARNING (1, records todayDayKey)
 * - LEARNING (1) --[pass on a later local calendar day: todayDayKey > lastPassedDayKey]--> MASTERED (2)
 * - LEARNING (1) --[pass on same day or without prior day record]--> stays LEARNING (1)
 * - MASTERED (2) --[pass]--> stays MASTERED (2)
 * - Any state --[not passed]--> unchanged
 */
fun advanceVocabularyMastery(
    currentMastery: Int,
    lastPassedDayKey: Int?,
    todayDayKey: Int,
    passed: Boolean
): VocabularyMasteryTransition {
    val prev = masteryStateOf(currentMastery)
    if (!passed) {
        return VocabularyMasteryTransition(
            previousState = prev,
            newState = prev,
            newMastery = prev.level,
            newLastPassedDayKey = lastPassedDayKey,
            newlyMastered = false
        )
    }

    return when (prev) {
        VocabularyMasteryState.NEW -> VocabularyMasteryTransition(
            previousState = prev,
            newState = VocabularyMasteryState.LEARNING,
            newMastery = VOCABULARY_MASTERY_LEARNING,
            newLastPassedDayKey = todayDayKey,
            newlyMastered = false
        )

        VocabularyMasteryState.LEARNING -> {
            val crossedCalendarDay = lastPassedDayKey != null && todayDayKey > lastPassedDayKey
            if (crossedCalendarDay) {
                VocabularyMasteryTransition(
                    previousState = prev,
                    newState = VocabularyMasteryState.MASTERED,
                    newMastery = VOCABULARY_MASTERY_MASTERED,
                    newLastPassedDayKey = todayDayKey,
                    newlyMastered = true
                )
            } else {
                VocabularyMasteryTransition(
                    previousState = prev,
                    newState = VocabularyMasteryState.LEARNING,
                    newMastery = VOCABULARY_MASTERY_LEARNING,
                    newLastPassedDayKey = lastPassedDayKey ?: todayDayKey,
                    newlyMastered = false
                )
            }
        }

        VocabularyMasteryState.MASTERED -> VocabularyMasteryTransition(
            previousState = prev,
            newState = VocabularyMasteryState.MASTERED,
            newMastery = VOCABULARY_MASTERY_MASTERED,
            newLastPassedDayKey = lastPassedDayKey ?: todayDayKey,
            newlyMastered = false
        )
    }
}
