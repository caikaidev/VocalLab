package im.kaiye.vocalab.data.ai

import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.DialogueScenario
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.UserSettings
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToLong

const val LIVE_MODEL = "gemini-3.8-live"
const val LIVE_FALLBACK_MODEL = "gemini-3.1-flash-live-preview"

/** GPT Live 经 CPA Codex 中继的 Realtime 模型（WebSocket 路径；gpt-live-1-codex 为 WebRTC 专用不可用）。 */
const val GPT_LIVE_MODEL = "gpt-realtime-2.1"

const val GPT_LIVE_NOT_CONFIGURED_MESSAGE =
    "GPT Live 尚未配置，请到「设置 → 实时对话引擎」填写 CPA 地址与 Key 后使用。"

/** Single live session hard duration cap: 10 minutes (also matches Firestore audioSeconds <= 600.0). */
const val LIVE_MAX_DURATION_SECONDS = 600

/** Maximum number of per-sentence review items generated after a live session. */
const val LIVE_REVIEW_MAX_ITEMS = 5

const val LIVE_FIREBASE_ONLY_MESSAGE =
    "实时对话暂只支持 Firebase 路线，请到「设置 → 账号与连接」切换为 Firebase AI 后使用。"

/**
 * 实时对话双向音频 token 估算口径（按会话时长估算，用于记账与月度费用上限守卫）：
 * - 输入音频（用户麦克风上行，约 32 tokens/秒）：1,920 tokens/分钟
 * - 输出音频（模型语音下行，按约 50% 回复占比折算）：1,500 tokens/分钟
 * - 双向合计：约 3,420 tokens/分钟
 *
 * 注：Firebase AI Logic Live API 的 startAudioConversation() 不返回单次会话 token 明细，
 * 会话结束后按实际通话时长折算并记录到既有 UsageOperation.DIALOGUE_TURN（遵守 Firestore 规则枚举）。
 */
const val LIVE_ESTIMATED_INPUT_TOKENS_PER_MINUTE: Long = 1_920L
const val LIVE_ESTIMATED_OUTPUT_TOKENS_PER_MINUTE: Long = 1_500L

enum class LiveSpeaker {
    USER,
    MODEL
}

data class LiveTranscriptEntry(
    val id: String,
    val speaker: LiveSpeaker,
    val text: String
)

data class LiveReviewItem(
    val originalSentence: String,
    val issueZh: String,
    val naturalExpression: String
)

data class LiveDialogueReviewResult(
    val summaryZh: String,
    val items: List<LiveReviewItem>,
    val usage: TokenUsageResult
)

fun isLiveRouteSupported(routeMode: AiRouteMode): Boolean =
    routeMode == AiRouteMode.FIREBASE_AI_LOGIC

/** Matches existing Gemini TTS voice mapping in GeminiAiService: US -> Kore, UK -> Aoede. */
fun liveVoiceNameForAccent(accent: AccentType): String =
    if (accent == AccentType.UK) "Aoede" else "Kore"

/** GPT Realtime voice mapping: US -> marin, UK -> cedar. */
fun gptLiveVoiceNameForAccent(accent: AccentType): String =
    if (accent == AccentType.UK) "cedar" else "marin"

fun clampLiveDurationSeconds(
    elapsedSeconds: Int,
    maxSeconds: Int = LIVE_MAX_DURATION_SECONDS
): Int = elapsedSeconds.coerceIn(0, maxSeconds.coerceAtLeast(0))

fun isLiveDurationCapReached(
    elapsedSeconds: Int,
    maxSeconds: Int = LIVE_MAX_DURATION_SECONDS
): Boolean = maxSeconds <= 0 || elapsedSeconds >= maxSeconds

fun formatLiveDuration(elapsedSeconds: Int): String {
    val safe = elapsedSeconds.coerceAtLeast(0)
    val minutes = safe / 60
    val seconds = safe % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

/**
 * Estimates bidirectional audio token usage and cost for a completed live dialogue session.
 * Always writes under [UsageOperation.DIALOGUE_TURN] to comply with Firestore usage_logs rules.
 */
fun estimateLiveSessionUsage(
    durationSeconds: Int,
    modelName: String,
    scenarioTitleZh: String,
    settings: UserSettings,
    labelPrefixZh: String = "实时对话",
    zeroCost: Boolean = false
): TokenUsageResult {
    val clampedSeconds = clampLiveDurationSeconds(durationSeconds, LIVE_MAX_DURATION_SECONDS)
    val cleanModel = modelName.trim().ifBlank { LIVE_MODEL }.take(80)
    val cleanLabel = "$labelPrefixZh · ${scenarioTitleZh.trim().ifBlank { "自由对话" }}".take(120)
    if (clampedSeconds <= 0) {
        return TokenUsageResult(
            operation = UsageOperation.DIALOGUE_TURN,
            modelName = cleanModel,
            promptTokens = 0L,
            candidatesTokens = 0L,
            thoughtsTokens = 0L,
            totalTokens = 0L,
            audioSeconds = 0.0,
            costUsd = 0.0,
            label = cleanLabel
        )
    }

    val minutes = clampedSeconds / 60.0
    val promptTokens = (minutes * LIVE_ESTIMATED_INPUT_TOKENS_PER_MINUTE).roundToLong().coerceAtLeast(1L)
    val candidatesTokens = (minutes * LIVE_ESTIMATED_OUTPUT_TOKENS_PER_MINUTE).roundToLong().coerceAtLeast(1L)
    val totalTokens = promptTokens + candidatesTokens
    // GPT Live 走订阅额度、边际成本为 0：仍按时长估算 token 记账，但 cost 记 0。
    val costUsd = if (zeroCost) {
        0.0
    } else {
        settings.calculateCostUsd(
            operation = UsageOperation.DIALOGUE_TURN,
            promptTokens = promptTokens,
            candidatesTokens = candidatesTokens,
            thoughtsTokens = 0L
        )
    }

    return TokenUsageResult(
        operation = UsageOperation.DIALOGUE_TURN,
        modelName = cleanModel,
        promptTokens = promptTokens,
        candidatesTokens = candidatesTokens,
        thoughtsTokens = 0L,
        totalTokens = totalTokens,
        audioSeconds = clampedSeconds.toDouble(),
        costUsd = costUsd,
        label = cleanLabel
    )
}

/**
 * Merges streaming transcription fragments into speaker-grouped turns.
 * Preserves BPE leading whitespace while avoiding duplicated blanks and inserting a space
 * when two sentence-level chunks join across terminal punctuation without whitespace.
 */
fun appendLiveTranscriptChunk(
    current: List<LiveTranscriptEntry>,
    speaker: LiveSpeaker,
    rawChunk: String?,
    nextEntryId: () -> String
): List<LiveTranscriptEntry> {
    if (rawChunk.isNullOrBlank()) return current

    val last = current.lastOrNull()
    if (last != null && last.speaker == speaker) {
        val mergedText = mergeTranscriptChunkText(last.text, rawChunk)
        if (mergedText == last.text) return current
        val updated = current.toMutableList()
        updated[updated.lastIndex] = last.copy(text = mergedText)
        return updated
    }

    val cleanedStart = rawChunk.trimStart()
    if (cleanedStart.isEmpty()) return current
    return current + LiveTranscriptEntry(
        id = nextEntryId(),
        speaker = speaker,
        text = cleanedStart
    )
}

internal fun mergeTranscriptChunkText(existing: String, rawChunk: String): String {
    if (rawChunk.isBlank()) return existing
    if (existing.isEmpty()) return rawChunk.trimStart()
    val prevChar = existing.last()
    val nextChar = rawChunk.first()
    val needsSpace = (prevChar == '.' || prevChar == '!' || prevChar == '?') &&
        nextChar.isLetterOrDigit() &&
        nextChar.code < 128
    return if (needsSpace) "$existing $rawChunk" else "$existing$rawChunk"
}

/** Stateful thread-safe accumulator for streaming input/output audio transcripts. */
class LiveTranscriptAccumulator {
    private val lock = Any()
    private var entries: List<LiveTranscriptEntry> = emptyList()
    private var nextIdSeq: Int = 0

    fun append(speaker: LiveSpeaker, rawChunk: String?): List<LiveTranscriptEntry> {
        if (rawChunk.isNullOrBlank()) return snapshot()
        return synchronized(lock) {
            entries = appendLiveTranscriptChunk(
                current = entries,
                speaker = speaker,
                rawChunk = rawChunk,
                nextEntryId = { "live_turn_${++nextIdSeq}" }
            )
            entries
        }
    }

    fun snapshot(): List<LiveTranscriptEntry> = synchronized(lock) { entries }

    fun clear(): List<LiveTranscriptEntry> = synchronized(lock) {
        entries = emptyList()
        nextIdSeq = 0
        entries
    }
}

fun hasReviewableUserTranscript(entries: List<LiveTranscriptEntry>): Boolean =
    entries.any { it.speaker == LiveSpeaker.USER && it.text.trim().isNotEmpty() }

fun formatLiveTranscriptForReview(entries: List<LiveTranscriptEntry>): String =
    entries
        .mapNotNull { entry ->
            val cleaned = entry.text.trim()
            if (cleaned.isEmpty()) {
                null
            } else {
                val role = if (entry.speaker == LiveSpeaker.USER) "Learner" else "Partner"
                "$role: $cleaned"
            }
        }
        .joinToString("\n")

fun buildLiveSystemInstruction(
    scenario: DialogueScenario,
    accent: AccentType
): String {
    val accentSpec = if (accent == AccentType.UK) {
        "British English (UK)"
    } else {
        "American English (US)"
    }
    return """
        You are VocaLab, a warm, natural live English conversation partner.
        Scenario: ${scenario.titleZh} — ${scenario.roleDescription}
        Target Accent: $accentSpec

        Strict conversation rules:
        1. Speak in simple, everyday spoken English appropriate for a learner.
        2. Keep each reply short and conversational (1-3 brief sentences). Never lecture or give long explanations.
        3. Ask AT MOST ONE clear question per turn so the learner can respond easily.
        4. Accept mixed Chinese and English (中英混说) and brief pauses patiently—understand the learner's meaning first.
        5. If the learner makes a noticeable error in grammar or phrasing, naturally recast the correct English once before continuing (at most ONE correction per turn; do not correct minor slips or list multiple errors).
        6. Stay in character throughout the conversation.
    """.trimIndent()
}

fun buildLiveReviewPrompt(
    scenario: DialogueScenario,
    entries: List<LiveTranscriptEntry>,
    accent: AccentType
): String {
    val accentSpec = if (accent == AccentType.UK) {
        "British English (UK)"
    } else {
        "American English (US)"
    }
    val transcriptText = formatLiveTranscriptForReview(entries).take(12_000)
    return """
        Scenario: ${scenario.titleZh} — ${scenario.roleDescription}
        Target Accent: $accentSpec

        Live conversation transcript:
        $transcriptText

        Review ONLY the Learner's turns above. Pick up to $LIVE_REVIEW_MAX_ITEMS highest-value sentences that can be improved (grammar, word choice, Chinglish, or mixed Chinese-English parts).
        For each item, provide:
        - originalSentence: the learner's original sentence from the transcript
        - issueZh: a concise explanation of the issue in Simplified Chinese
        - naturalExpression: a more natural, everyday English way to express the same idea
        If the learner's sentences are already natural and clear, return an empty items list with an encouraging summaryZh.
    """.trimIndent()
}

internal fun parseLiveReviewJson(rawText: String): Pair<String, List<LiveReviewItem>> {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) {
        throw IllegalStateException("模型未返回复盘内容，请重试。")
    }
    val normalizedJsonText = if (trimmed.startsWith("```")) {
        trimmed
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    } else {
        trimmed
    }
    val json = JSONObject(normalizedJsonText)
    val summaryZh = if (json.isNull("summaryZh")) "" else json.optString("summaryZh", "").trim()
    val itemsArray = json.optJSONArray("items")
    val items = buildList {
        if (itemsArray != null) {
            for (i in 0 until itemsArray.length()) {
                val obj = itemsArray.optJSONObject(i) ?: continue
                val original = if (obj.isNull("originalSentence")) "" else obj.optString("originalSentence", "").trim()
                val issue = if (obj.isNull("issueZh")) "" else obj.optString("issueZh", "").trim()
                val natural = if (obj.isNull("naturalExpression")) "" else obj.optString("naturalExpression", "").trim()
                if (original.isNotEmpty() && (issue.isNotEmpty() || natural.isNotEmpty())) {
                    add(
                        LiveReviewItem(
                            originalSentence = original,
                            issueZh = issue,
                            naturalExpression = natural
                        )
                    )
                }
            }
        }
    }.take(LIVE_REVIEW_MAX_ITEMS)
    return summaryZh to items
}

fun formatLiveConnectionFailureMessage(
    primaryModel: String,
    primaryError: Throwable,
    fallbackModel: String,
    fallbackError: Throwable
): String {
    val primaryReason = primaryError.localizedMessage?.trim().orEmpty().ifBlank { primaryError.javaClass.simpleName }
    val fallbackReason = fallbackError.localizedMessage?.trim().orEmpty().ifBlank { fallbackError.javaClass.simpleName }
    return "实时对话连接失败（已尝试 $primaryModel 与 $fallbackModel）。\n" +
        "• $primaryModel：$primaryReason\n" +
        "• $fallbackModel：$fallbackReason"
}
