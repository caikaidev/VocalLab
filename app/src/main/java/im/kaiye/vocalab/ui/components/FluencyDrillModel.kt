package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import im.kaiye.vocalab.data.model.PronunciationReport
import kotlin.math.roundToInt

enum class FluencyDrillStage(val stepIndex: Int, val labelZh: String) {
    WARMUP(0, "热身"),
    DRILL(1, "拆解练习"),
    RETEST(2, "复测")
}

enum class FluencyDrillSubStep(val labelZh: String) {
    CHUNK_SHADOWING("意群断句跟读"),
    SPEED_LADDER("速度阶梯")
}

enum class SpeedLadderStep(val speedLabel: String, val titleZh: String, val slowMode: Boolean) {
    SLOW_08X("0.8x", "0.8x 慢速跟读", true),
    NORMAL_10X("1.0x", "1.0x 原速跟读", false)
}

data class FluencyDrillSession(
    val phrase: PracticePhrase,
    val entryFluencyScore: Int,
    val hasEntryRecording: Boolean,
    val stage: FluencyDrillStage = FluencyDrillStage.WARMUP,
    val drillSubStep: FluencyDrillSubStep = FluencyDrillSubStep.CHUNK_SHADOWING,
    val chunkIndex: Int = 0,
    val isChunkFullSentencePass: Boolean = false,
    val speedLadderStep: SpeedLadderStep = SpeedLadderStep.SLOW_08X,
    val retestReport: PronunciationReport? = null
) {
    val chunks: List<String>
        get() = phrase.effectiveChunks

    val currentChunk: String
        get() = chunks.getOrElse(chunkIndex.coerceIn(0, chunks.lastIndex)) { phrase.englishText }
}

data class FluencyRetestSummary(
    val entryBand: ScoreBand,
    val retestBand: ScoreBand,
    val bandTransitionText: String,
    val statusMessageZh: String
)

fun buildFluencyRetestSummary(
    entryFluencyScore: Int,
    retestFluencyScore: Int
): FluencyRetestSummary {
    val entryBand = scoreBand(entryFluencyScore)
    val retestBand = scoreBand(retestFluencyScore)
    val transitionText = "语流连贯：${entryBand.labelZh} → ${retestBand.labelZh}"
    val message = when {
        retestBand.minScore > entryBand.minScore ->
            "已完成本轮流利度专练与整句复测，语流连贯达到「${retestBand.labelZh}」档位，记录已同步。"
        retestBand.minScore == entryBand.minScore ->
            "已完成本轮流利度专练与整句复测，本次记录已同步到练习历史。"
        else ->
            "已完成本轮流利度专练与整句复测。提速初期偶有波动很常见，本次记录已同步。"
    }
    return FluencyRetestSummary(
        entryBand = entryBand,
        retestBand = retestBand,
        bandTransitionText = transitionText,
        statusMessageZh = message
    )
}

fun computeRecentFluencyAverage(
    sessions: List<PracticeSession>,
    limit: Int = 10
): Int? {
    val safeLimit = limit.coerceAtLeast(1)
    val accentSessions = sessions
        .filter { it.isGeminiAccentSession() }
        .sortedWith(
            Comparator { a, b ->
                val ta = a.createdAt
                val tb = b.createdAt
                when {
                    ta == null && tb == null -> 0
                    ta == null -> -1
                    tb == null -> 1
                    else -> tb.compareTo(ta)
                }
            }
        )
        .take(safeLimit)
    if (accentSessions.isEmpty()) return null
    return accentSessions
        .map { it.fluencyScore.coerceIn(0, 100) }
        .average()
        .roundToInt()
}
