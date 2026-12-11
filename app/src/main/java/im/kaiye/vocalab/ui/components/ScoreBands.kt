package im.kaiye.vocalab.ui.components

import androidx.compose.ui.graphics.Color
import im.kaiye.vocalab.data.model.PracticeSession
import im.kaiye.vocalab.ui.theme.SemanticScoreColors

const val PASS_LINE = 80
const val FLOOR_LINE = 60
const val FAST_PASS_LINE = 85

enum class BandTier {
    GOOD,
    FAIR,
    NEEDS_WORK
}

enum class ScoreBand(
    val minScore: Int,
    val labelZh: String,
    val interpretationZh: String,
    val tier: BandTier
) {
    NATIVE(90, "母语级", "几乎听不出非母语口音，听者毫不费力", BandTier.GOOD),
    EXCELLENT(80, "优秀", "母语者能轻松听懂，偶有小瑕疵不影响理解", BandTier.GOOD),
    GOOD(70, "良好", "能顺利听懂，个别音和语调还能更地道", BandTier.FAIR),
    PASS(60, "及格", "大意能听懂，但对方要稍微用点力，个别词可能听错", BandTier.FAIR),
    IMPROVE(0, "待提升", "经常被听不清或听错，先逐词跟读，别整句硬录", BandTier.NEEDS_WORK)
}

fun scoreBand(score: Int): ScoreBand {
    val clamped = score.coerceIn(0, 100)
    return ScoreBand.entries
        .filter { clamped >= it.minScore }
        .maxByOrNull { it.minScore }
        ?: ScoreBand.IMPROVE
}

fun SemanticScoreColors.colorFor(tier: BandTier): Color = when (tier) {
    BandTier.GOOD -> good
    BandTier.FAIR -> fair
    BandTier.NEEDS_WORK -> needsWork
}

fun SemanticScoreColors.containerColorFor(tier: BandTier): Color = when (tier) {
    BandTier.GOOD -> goodContainer
    BandTier.FAIR -> fairContainer
    BandTier.NEEDS_WORK -> needsWorkContainer
}

enum class MasteryStatus {
    MASTERED,
    ONE_MORE,
    BLOCKED,
    NONE
}

data class PhraseMastery(
    val status: MasteryStatus,
    val blockedLabel: String? = null,
    val viaStreak: Boolean = false
)

fun computeMastery(attempts: List<PracticeSession>): PhraseMastery {
    val accentAttempts = attempts.filter { it.isGeminiAccentSession() }
    if (accentAttempts.isEmpty()) return PhraseMastery(MasteryStatus.NONE)

    val ordered = accentAttempts.sortedWith(
        Comparator { a, b ->
            val ta = a.createdAt
            val tb = b.createdAt
            when {
                ta == null && tb == null -> 0
                ta == null -> 1
                tb == null -> -1
                else -> ta.compareTo(tb)
            }
        }
    )

    fun minSubscore(session: PracticeSession): Int = minOf(
        minOf(session.accuracyScore, session.fluencyScore),
        minOf(session.intonationScore, session.rhythmScore)
    )

    fun qualifies(session: PracticeSession): Boolean =
        session.overallScore >= PASS_LINE && minSubscore(session) >= FLOOR_LINE

    val hasFastPass = ordered.any {
        it.overallScore >= FAST_PASS_LINE && minSubscore(it) >= FLOOR_LINE
    }
    if (hasFastPass) {
        return PhraseMastery(status = MasteryStatus.MASTERED, viaStreak = false)
    }

    val hasStreak = ordered.size >= 2 &&
        qualifies(ordered[ordered.lastIndex]) &&
        qualifies(ordered[ordered.lastIndex - 1])
    if (hasStreak) {
        return PhraseMastery(status = MasteryStatus.MASTERED, viaStreak = true)
    }

    val latest = ordered.last()
    if (qualifies(latest)) {
        return PhraseMastery(status = MasteryStatus.ONE_MORE)
    }

    if (latest.overallScore >= PASS_LINE) {
        val subscores = listOf(
            "音素准确" to latest.accuracyScore,
            "语流连贯" to latest.fluencyScore,
            "语调自然" to latest.intonationScore,
            "重音节奏" to latest.rhythmScore
        )
        val lowestBlocked = subscores
            .filter { it.second < FLOOR_LINE }
            .minByOrNull { it.second }
        if (lowestBlocked != null) {
            return PhraseMastery(
                status = MasteryStatus.BLOCKED,
                blockedLabel = lowestBlocked.first
            )
        }
    }

    return PhraseMastery(status = MasteryStatus.NONE)
}
