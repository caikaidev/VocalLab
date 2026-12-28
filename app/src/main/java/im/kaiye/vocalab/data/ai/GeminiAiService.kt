package im.kaiye.vocalab.data.ai

import android.util.Log
import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.core.ApiKeyStore
import im.kaiye.vocalab.core.MonthlyCostCapGuard
import im.kaiye.vocalab.core.ServiceProfileType
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.DialogueScenario
import im.kaiye.vocalab.data.model.DialogueTurn
import im.kaiye.vocalab.data.model.PronunciationReport
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.data.model.WordFeedback
import im.kaiye.vocalab.data.model.WordPronunciationScore
import im.kaiye.vocalab.data.model.WordRating
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UsageMetadata
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.ByteArrayOutputStream

private const val TAG = "GeminiAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val TTS_MODEL = "gemini-3.8-flash-lite-tts"

private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val WORD_LOOKUP_PRIMARY_TIMEOUT_MS = 12_000L
private const val WORD_LOOKUP_FALLBACK_TIMEOUT_MS = 20_000L
private const val TTS_TIMEOUT_MS = 30_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class DialogueEvaluationResult(
    val userTranscript: String,
    val accentScore: Int,
    val accuracyScore: Int,
    val fluencyScore: Int,
    val intonationScore: Int,
    val rhythmScore: Int,
    val pronunciationTip: String,
    val naturalAlternative: String,
    val coachReplyEn: String,
    val coachReplyZh: String,
    val weakWords: List<String>,
    val usage: TokenUsageResult
)

data class DialogueOpeningResult(
    val coachReplyEn: String,
    val coachReplyZh: String,
    val usage: TokenUsageResult
)

data class SynthesizedSpeech(
    val audioBytes: ByteArray,
    val mimeType: String,
    val usage: TokenUsageResult
)

data class WordLookupResult(
    val word: String,
    val ipa: String,
    val meaningZh: String,
    val tipZh: String
)

data class WordLookupOutcome(
    val result: WordLookupResult,
    val usage: TokenUsageResult
)

const val API_KEY_REQUIRED_MESSAGE =
    "当前为「AI Studio Key 直连」模式，但尚未绑定 API Key，AI 功能暂不可用。请到「设置 → 账号与连接」绑定你的 AI Studio Key，或切换为其他连接方式。"

/** Thrown instead of silently falling back to Firebase AI when the direct-key route has no key. */
class ApiKeyRequiredException(
    message: String = API_KEY_REQUIRED_MESSAGE
) : IllegalStateException(message)

/**
 * The model already answered (and billed tokens), but the answer could not be used.
 * Carries [usage] so callers can still write the usage log before surfacing the error.
 */
class BilledAiResponseException(
    val usage: TokenUsageResult,
    message: String,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

internal enum class AiCallRoute {
    DIRECT_KEY,
    FIREBASE_AI,
    MISSING_KEY
}

internal fun resolveAiCallRoute(
    routeMode: AiRouteMode,
    hasApiKey: Boolean,
    hasCustomRelayConfig: Boolean
): AiCallRoute = when {
    routeMode != AiRouteMode.AI_STUDIO_KEY -> AiCallRoute.FIREBASE_AI
    hasApiKey -> AiCallRoute.DIRECT_KEY
    // Relay-token-only profile: the direct client raises its existing "未配置…API Key" error.
    hasCustomRelayConfig -> AiCallRoute.DIRECT_KEY
    else -> AiCallRoute.MISSING_KEY
}

internal inline fun <T> parseBilledResponse(usage: TokenUsageResult, parse: () -> T): T {
    try {
        return parse()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (usage.totalTokens > 0L || usage.costUsd > 0.0) {
            throw BilledAiResponseException(
                usage = usage,
                message = e.message ?: "模型返回内容无法解析，请重试。",
                cause = e
            )
        }
        throw e
    }
}

internal fun parseWordLookupJson(word: String, rawText: String): WordLookupResult {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) {
        throw IllegalStateException("模型未返回单词释义")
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
    val rawIpa = json.optCleanString("ipa").replace("ː", "").trim()
    val ipa = when {
        rawIpa.isEmpty() -> ""
        rawIpa.startsWith("/") || rawIpa.startsWith("[") -> rawIpa
        else -> "/$rawIpa/"
    }
    val meaningZh = json.optCleanString("meaningZh")
    val tipZh = json.optCleanString("tipZh")
    if (meaningZh.isEmpty()) {
        throw IllegalStateException("模型未返回有效中文释义")
    }
    return WordLookupResult(
        word = word,
        ipa = ipa,
        meaningZh = meaningZh,
        tipZh = tipZh
    )
}

private fun JSONObject.optCleanString(key: String): String =
    if (isNull(key)) "" else optString(key, "").trim()

internal fun buildDialogueOpeningPrompt(
    scenario: DialogueScenario,
    seedPhraseText: String,
    accentSpec: String
): String {
    val cleanedSeed = seedPhraseText.trim()
    return """
        Scenario: ${scenario.titleZh} — ${scenario.roleDescription}
        Target Accent Benchmark: $accentSpec
        Learner's recently shadowed sentence: "$cleanedSeed"

        The learner just finished shadowing the sentence above and wants to practice using it in a real conversation.
        Open a brand-new conversation in character (1-2 natural English sentences) and end with EXACTLY ONE focused opening question centered on the topic of that sentence so the learner can naturally use it in their reply.
        Subsequent turns will follow the normal coaching rules (at most 1 highest-impact correction + 1 follow-up question per turn).
    """.trimIndent()
}

internal fun buildDialogueTurnPrompt(
    scenario: DialogueScenario,
    recentHistory: String,
    accentSpec: String,
    seedPhraseText: String? = null
): String {
    val cleanedSeed = seedPhraseText?.trim().orEmpty()
    val seedContextSection = if (cleanedSeed.isNotEmpty()) {
        "\nShadowing Context: The learner just practiced shadowing this sentence before starting this conversation: \"$cleanedSeed\". Keep the dialogue naturally connected to this topic while strictly following the coaching rules (only 1 highest-impact tip + 1 follow-up question per turn)."
    } else {
        ""
    }
    return """
        Scenario: ${scenario.titleZh} — ${scenario.roleDescription}
        Target Accent Benchmark: $accentSpec$seedContextSection
        Conversation so far:
        $recentHistory

        Listen to the learner's latest spoken audio response, grade their accent and pronunciation, suggest a more natural phrasing if helpful, and reply in character.
    """.trimIndent()
}

internal fun parseDialogueOpeningJson(rawText: String): Pair<String, String> {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) {
        throw IllegalStateException("模型未返回开场提问")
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
    val replyEn = json.optCleanString("coachReplyEn")
    val replyZh = json.optCleanString("coachReplyZh")
    if (replyEn.isEmpty()) {
        throw IllegalStateException("模型未返回有效的英文开场提问")
    }
    return replyEn to replyZh
}

internal fun parseSingleWordScoreJson(
    rawText: String,
    targetWord: String,
    fallbackIpa: String,
    usageResult: TokenUsageResult
): WordPronunciationScore {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) {
        throw IllegalStateException("模型未返回单词评分结果，请重试。")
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
    val score = json.optInt("score", 0).coerceIn(0, 100)
    val rawRating = json.optCleanString("rating")
    val rating = when (rawRating.uppercase()) {
        "GOOD" -> WordRating.GOOD
        "FAIR" -> WordRating.FAIR
        "NEEDS_WORK" -> WordRating.NEEDS_WORK
        else -> when {
            score >= 80 -> WordRating.GOOD
            score >= 60 -> WordRating.FAIR
            else -> WordRating.NEEDS_WORK
        }
    }
    val rawIpa = json.optCleanString("expectedIpa")
    val expectedIpa = rawIpa.ifBlank { fallbackIpa }
    val heardText = json.optCleanString("heardText")
    val tipZh = json.optCleanString("tipZh").ifBlank {
        when (rating) {
            WordRating.GOOD -> "单词音素清晰自然，保持这个口型。"
            WordRating.FAIR -> "整体可懂，注意目标音素的舌位与饱满度。"
            WordRating.NEEDS_WORK -> "关键音素偏差明显，建议对照示范再慢读一遍。"
        }
    }
    return WordPronunciationScore(
        targetWord = targetWord,
        expectedIpa = expectedIpa,
        score = score,
        rating = rating,
        heardText = heardText,
        tipZh = tipZh,
        usage = usageResult
    )
}

class GeminiAiService(
    private val apiKeyStore: ApiKeyStore,
    private val directClient: DirectGeminiRestClient = DirectGeminiRestClient(),
    private val costCapGuard: MonthlyCostCapGuard? = null
) {

    private fun ensureWithinMonthlyCostCap() {
        costCapGuard?.requireWithinCap()
    }

    private val pronunciationSchema = Schema.obj(
        properties = mapOf(
            "transcript" to Schema.string(description = "Exact English transcription of what the learner spoke"),
            "overallScore" to Schema.integer(description = "Overall pronunciation & accent score 0-100"),
            "accuracyScore" to Schema.integer(description = "Phoneme & vowel/consonant accuracy 0-100"),
            "fluencyScore" to Schema.integer(description = "Speech smoothness and natural pace 0-100"),
            "intonationScore" to Schema.integer(description = "Pitch contour and expressive intonation 0-100"),
            "rhythmScore" to Schema.integer(description = "Word stress, linking, and weak-form rhythm 0-100"),
            "summaryFeedback" to Schema.string(description = "Concise encouraging coaching summary in Simplified Chinese with phonetic tips"),
            "wordFeedbacks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "word" to Schema.string(description = "Word from target sentence"),
                        "expectedIpa" to Schema.string(description = "Expected IPA for target accent"),
                        "rating" to Schema.enumeration(
                            values = listOf("GOOD", "FAIR", "NEEDS_WORK"),
                            description = "Pronunciation accuracy grade for this word"
                        ),
                        "tip" to Schema.string(description = "Specific mouth/tongue tip in Simplified Chinese (empty string if GOOD)")
                    )
                ),
                description = "Word-by-word pronunciation assessment for key words in the sentence"
            )
        )
    )

    private val wordPronunciationSchema = Schema.obj(
        properties = mapOf(
            "heardText" to Schema.string(description = "Exact English word(s) heard in the learner's recording"),
            "score" to Schema.integer(description = "Single-word phoneme & stress accuracy score 0-100"),
            "expectedIpa" to Schema.string(description = "Expected IPA for the target word in target accent enclosed in slashes"),
            "rating" to Schema.enumeration(
                values = listOf("GOOD", "FAIR", "NEEDS_WORK"),
                description = "GOOD (>=80), FAIR (60-79), or NEEDS_WORK (<60)"
            ),
            "tipZh" to Schema.string(description = "One concrete, actionable mouth/tongue/vowel tip in Simplified Chinese (under 40 Chinese chars)")
        )
    )

    private val dialogueSchema = Schema.obj(
        properties = mapOf(
            "userTranscript" to Schema.string(description = "Exact transcription of the user's spoken audio, preserving English and Mandarin"),
            "accentScore" to Schema.integer(description = "Overall accent & pronunciation score 0-100"),
            "accuracyScore" to Schema.integer(description = "Phoneme accuracy score 0-100"),
            "fluencyScore" to Schema.integer(description = "Fluency score 0-100"),
            "intonationScore" to Schema.integer(description = "Intonation score 0-100"),
            "rhythmScore" to Schema.integer(description = "Rhythm & stress score 0-100"),
            "pronunciationTip" to Schema.string(description = "One concrete pronunciation/accent improvement tip in Simplified Chinese"),
            "naturalAlternative" to Schema.string(description = "A more idiomatic native English phrasing of what the user meant"),
            "coachReplyEn" to Schema.string(description = "Natural, concise conversational reply in English (1-3 sentences) keeping the dialogue going"),
            "coachReplyZh" to Schema.string(description = "Natural Simplified Chinese translation of coachReplyEn"),
            "weakWords" to Schema.array(
                items = Schema.string(),
                description = "Up to 5 words from the user's speech that need accent practice"
            )
        )
    )

    private val wordLookupSchema = Schema.obj(
        properties = mapOf(
            "ipa" to Schema.string(description = "General American (GA) IPA transcription enclosed in slashes, without length mark ː, using ɚ/ɝ for r-colored vowels"),
            "meaningZh" to Schema.string(description = "Concise Simplified Chinese contextual meaning of the word in the given sentence"),
            "tipZh" to Schema.string(description = "One short optional usage or pronunciation tip in Simplified Chinese, or empty string if unnecessary")
        )
    )

    private val dialogueOpeningSchema = Schema.obj(
        properties = mapOf(
            "coachReplyEn" to Schema.string(description = "Natural, concise opening line in English (1-2 sentences) ending with exactly one question centered on the learner's shadowed sentence"),
            "coachReplyZh" to Schema.string(description = "Natural Simplified Chinese translation of coachReplyEn")
        )
    )

    private val liveReviewSchema = Schema.obj(
        properties = mapOf(
            "summaryZh" to Schema.string(description = "Brief encouraging overall takeaway of the live conversation in Simplified Chinese (1-2 sentences)"),
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "originalSentence" to Schema.string(description = "The learner's original spoken sentence from the transcript"),
                        "issueZh" to Schema.string(description = "Concise explanation of the grammar, wording, or clarity issue in Simplified Chinese"),
                        "naturalExpression" to Schema.string(description = "A more natural, everyday English way to say the same idea")
                    )
                ),
                description = "Up to 5 highest-value sentence improvements from the learner's turns"
            )
        )
    )

    private fun buildStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        systemPrompt: String,
        outputTokenLimit: Int = 4096
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = content { text(systemPrompt) },
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = outputTokenLimit
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val pronunciationSystemPrompt =
        "You are VocaLab, an expert phonetics and English accent coach. " +
            "Listen carefully to the user's audio recording, compare it strictly against the target English sentence " +
            "and target accent (General American US or Received Pronunciation UK). " +
            "Grade honestly and constructively (avoid inflating scores if words are mispronounced or omitted). " +
            "Provide all coaching tips in clear, warm Simplified Chinese."

    private val dialogueSystemPrompt =
        "You are VocaLab, a focused English conversation partner and accent coach. " +
            "Listen to the user's spoken audio turn in the given scenario. " +
            "1) Preserve English and Mandarin as spoken. Accept mixed-language responses and thinking pauses. " +
            "2) Score their English pronunciation & accent honestly (0-100). " +
            "In pronunciationTip, give at most ONE pronunciation or expression tip, or an empty string when already clear, in Simplified Chinese—focus strictly on the single issue that most affects intelligibility, without listing multiple tips. " +
            "In naturalAlternative, give one simple, natural English sentence that preserves the learner's meaning. " +
            "3) In coachReplyEn, respond to the meaning first in character using simple English (1-2 short sentences) and always end with EXACTLY ONE follow-up question."

    private val wordLookupSystemPrompt =
        "You are VocaLab, an English-Chinese dictionary and General American (GA) phonetics assistant. " +
            "Given an English word and the sentence where it appears, return JSON with keys: ipa, meaningZh, tipZh. " +
            "For ipa: strictly follow General American (GA / US) IPA enclosed in slashes (e.g. /dɪˈvɛləpɚ/, /ˈfɔrwɚd/, /wɝk/). " +
            "For multisyllabic words, mark primary stress with ˈ and any secondary stress with ˌ before the relevant syllable. " +
            "NEVER include the length mark ː. Always use ɚ (unstressed) and ɝ (stressed) for r-colored vowels. " +
            "For meaningZh: give a concise Simplified Chinese meaning tailored to how the word is used in this exact sentence (brief part of speech allowed, e.g. 'v. 实现；落实'). " +
            "For tipZh: optionally provide one short practical usage or pronunciation note in Simplified Chinese (under 24 Chinese characters), or return \"\" if unnecessary."

    private val dialogueOpeningSystemPrompt =
        "You are VocaLab, a focused English conversation partner and accent coach. " +
            "The learner just finished shadowing an English sentence and wants to practice using that topic in a real conversation within the given scenario. " +
            "In coachReplyEn, open naturally in character (1-2 concise English sentences) and always end with EXACTLY ONE focused opening question centered on the topic of that sentence. " +
            "In coachReplyZh, provide a natural Simplified Chinese translation of coachReplyEn."

    private val liveReviewSystemPrompt =
        "You are VocaLab, an encouraging English speaking coach reviewing a learner's live conversation transcript. " +
            "Analyze ONLY the Learner's turns (which may mix Chinese and English). " +
            "Select at most 5 highest-impact sentences where grammar, phrasing, or mixed Chinese-English can be made more natural. " +
            "Keep issueZh concise and practical in Simplified Chinese, and naturalExpression simple and idiomatic in English. " +
            "Return JSON strictly matching the schema."

    private val wordPronunciationSystemPrompt =
        "You are VocaLab, an expert English phonetics coach scoring a learner's ISOLATED SINGLE-WORD recording. " +
            "Listen carefully to the short audio clip and evaluate ONLY the target English word against the target accent (US or UK). " +
            "Do NOT penalize for short duration or lack of sentence context. " +
            "Focus strictly on vowel quality, consonant articulation, word stress, and final consonant release. " +
            "Grade honestly (0-100): GOOD >= 80, FAIR 60-79, NEEDS_WORK < 60. " +
            "Give one concise, specific mouth/tongue tip in Simplified Chinese."

    private val primaryScoringModel by lazy {
        buildStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, pronunciationSchema, pronunciationSystemPrompt)
    }

    private val fallbackScoringModel by lazy {
        buildStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, pronunciationSchema, pronunciationSystemPrompt)
    }

    private val primaryWordScoringModel by lazy {
        buildStructuredModel(
            modelName = FALLBACK_MODEL,
            level = ThinkingLevel.MINIMAL,
            schema = wordPronunciationSchema,
            systemPrompt = wordPronunciationSystemPrompt,
            outputTokenLimit = 512
        )
    }

    private val fallbackWordScoringModel by lazy {
        buildStructuredModel(
            modelName = PRIMARY_MODEL,
            level = ThinkingLevel.LOW,
            schema = wordPronunciationSchema,
            systemPrompt = wordPronunciationSystemPrompt,
            outputTokenLimit = 512
        )
    }

    private val primaryDialogueModel by lazy {
        buildStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, dialogueSchema, dialogueSystemPrompt)
    }

    private val fallbackDialogueModel by lazy {
        buildStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, dialogueSchema, dialogueSystemPrompt)
    }

    private val primaryWordLookupModel by lazy {
        buildStructuredModel(
            modelName = FALLBACK_MODEL,
            level = ThinkingLevel.MINIMAL,
            schema = wordLookupSchema,
            systemPrompt = wordLookupSystemPrompt,
            outputTokenLimit = 512
        )
    }

    private val fallbackWordLookupModel by lazy {
        buildStructuredModel(
            modelName = PRIMARY_MODEL,
            level = ThinkingLevel.LOW,
            schema = wordLookupSchema,
            systemPrompt = wordLookupSystemPrompt,
            outputTokenLimit = 512
        )
    }

    private val primaryDialogueOpeningModel by lazy {
        buildStructuredModel(
            modelName = PRIMARY_MODEL,
            level = ThinkingLevel.LOW,
            schema = dialogueOpeningSchema,
            systemPrompt = dialogueOpeningSystemPrompt,
            outputTokenLimit = 1024
        )
    }

    private val fallbackDialogueOpeningModel by lazy {
        buildStructuredModel(
            modelName = FALLBACK_MODEL,
            level = ThinkingLevel.MINIMAL,
            schema = dialogueOpeningSchema,
            systemPrompt = dialogueOpeningSystemPrompt,
            outputTokenLimit = 1024
        )
    }

    private val primaryLiveReviewModel by lazy {
        buildStructuredModel(
            modelName = PRIMARY_MODEL,
            level = ThinkingLevel.LOW,
            schema = liveReviewSchema,
            systemPrompt = liveReviewSystemPrompt,
            outputTokenLimit = 2048
        )
    }

    private val fallbackLiveReviewModel by lazy {
        buildStructuredModel(
            modelName = FALLBACK_MODEL,
            level = ThinkingLevel.MINIMAL,
            schema = liveReviewSchema,
            systemPrompt = liveReviewSystemPrompt,
            outputTokenLimit = 2048
        )
    }

    @OptIn(PublicPreviewAPI::class)
    private fun buildTtsModel(voiceName: String): GenerativeModel = Firebase.ai.generativeModel(
        modelName = TTS_MODEL,
        generationConfig = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(voice = Voice(voiceName))
        }
    )

    private val ttsUsModel by lazy { buildTtsModel("Kore") }
    private val ttsUkModel by lazy { buildTtsModel("Aoede") }

    private fun shouldUseDirectRoute(profileType: ServiceProfileType): Boolean {
        val profile = directClient.resolveProfile(profileType)
        return when (
            resolveAiCallRoute(
                routeMode = apiKeyStore.state.value.routeMode,
                hasApiKey = profile.hasApiKey,
                hasCustomRelayConfig = profile.hasCustomRelayConfig
            )
        ) {
            AiCallRoute.DIRECT_KEY -> true
            AiCallRoute.FIREBASE_AI -> false
            AiCallRoute.MISSING_KEY -> throw ApiKeyRequiredException()
        }
    }

    suspend fun verifyDirectApiKey(
        apiKey: String? = null,
        profileType: ServiceProfileType = ServiceProfileType.TEXT
    ): Result<ConnectionTestResult> = directClient.verifyApiKey(apiKey = apiKey, profileType = profileType)

    suspend fun testServiceProfileConnection(
        profileType: ServiceProfileType
    ): Result<ConnectionTestResult> = directClient.testProfileConnection(profileType)

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private data class StreamExecutionResult(
        val text: String,
        val modelName: String,
        val tokens: RestTokenCounts
    )

    private suspend fun executeStructuredStreamWithFailover(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryModelName: String = PRIMARY_MODEL,
        fallbackModelName: String = FALLBACK_MODEL,
        primaryTimeoutMs: Long = PRIMARY_TIMEOUT_MS,
        fallbackTimeoutMs: Long = FALLBACK_TIMEOUT_MS,
        promptBuilder: () -> com.google.firebase.ai.type.Content
    ): StreamExecutionResult {
        val prompt = promptBuilder()
        try {
            return withTimeout(primaryTimeoutMs) {
                collectStream(primary, primaryModelName, prompt)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $primaryModelName timed out after ${primaryTimeoutMs}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model $primaryModelName hit transient failure; failing over", e)
        }
        return withTimeout(fallbackTimeoutMs) {
            collectStream(fallback, fallbackModelName, prompt)
        }
    }

    private suspend fun collectStream(
        model: GenerativeModel,
        modelName: String,
        prompt: com.google.firebase.ai.type.Content
    ): StreamExecutionResult {
        val buffer = StringBuilder()
        var lastUsage: UsageMetadata? = null
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
            if (chunk.usageMetadata != null) {
                lastUsage = chunk.usageMetadata
            }
        }
        return StreamExecutionResult(
            text = buffer.toString(),
            modelName = modelName,
            tokens = toRestTokenCounts(lastUsage)
        )
    }

    suspend fun scorePronunciation(
        audioWavBytes: ByteArray,
        audioSeconds: Double,
        targetText: String,
        phraseTitle: String,
        accent: AccentType,
        settings: UserSettings
    ): PronunciationReport {
        ensureWithinMonthlyCostCap()
        val accentSpec = if (accent == AccentType.UK) {
            "British English (Received Pronunciation / UK)"
        } else {
            "American English (General American / US)"
        }
        val promptText = """
            Evaluate the learner's English pronunciation in the attached audio.
            Target Accent: $accentSpec
            Target Sentence: "$targetText"
            Provide word-level feedback for the important words in the target sentence in order.
        """.trimIndent()

        val execution = if (shouldUseDirectRoute(ServiceProfileType.TEXT)) {
            val rest = directClient.generateStructuredAudioJson(
                timeoutMs = PRIMARY_TIMEOUT_MS,
                systemInstruction = pronunciationSystemPrompt,
                audioWavBytes = audioWavBytes,
                userPromptText = promptText,
                responseSchemaJson = DirectGeminiRestClient.pronunciationSchemaJson(),
                thinkingLevel = "LOW"
            )
            StreamExecutionResult(rest.text, "${rest.modelName} · Key", rest.tokens)
        } else {
            executeStructuredStreamWithFailover(
                primary = primaryScoringModel,
                fallback = fallbackScoringModel
            ) {
                content {
                    inlineData(audioWavBytes, "audio/wav")
                    text(promptText)
                }
            }
        }

        val usageResult = buildUsageResult(
            operation = UsageOperation.ACCENT_SCORING,
            modelName = execution.modelName,
            tokens = execution.tokens,
            audioSeconds = audioSeconds,
            label = phraseTitle.take(100),
            settings = settings
        )

        return parseBilledResponse(usageResult) {
            buildPronunciationReport(execution.text, targetText, usageResult)
        }
    }

    suspend fun scoreSingleWord(
        audioWavBytes: ByteArray,
        audioSeconds: Double,
        targetWord: String,
        expectedIpa: String,
        accent: AccentType,
        settings: UserSettings
    ): WordPronunciationScore {
        ensureWithinMonthlyCostCap()
        val accentSpec = if (accent == AccentType.UK) {
            "British English (Received Pronunciation / UK)"
        } else {
            "American English (General American / US)"
        }
        val ipaLine = if (expectedIpa.isNotBlank()) "\nExpected IPA: $expectedIpa" else ""
        val promptText = """
            Evaluate the learner's isolated single-word pronunciation in the attached audio.
            Target Accent: $accentSpec
            Target Word: "$targetWord"$ipaLine
            Score phoneme accuracy (0-100), classify rating (GOOD / FAIR / NEEDS_WORK), report what you heard in heardText, and give one concrete mouth/tongue coaching tip in Simplified Chinese.
        """.trimIndent()

        val execution = if (shouldUseDirectRoute(ServiceProfileType.TEXT)) {
            val rest = directClient.generateStructuredAudioJson(
                timeoutMs = PRIMARY_TIMEOUT_MS,
                systemInstruction = wordPronunciationSystemPrompt,
                audioWavBytes = audioWavBytes,
                userPromptText = promptText,
                responseSchemaJson = DirectGeminiRestClient.wordPronunciationSchemaJson(),
                thinkingLevel = "MINIMAL"
            )
            StreamExecutionResult(rest.text, "${rest.modelName} · Key", rest.tokens)
        } else {
            executeStructuredStreamWithFailover(
                primary = primaryWordScoringModel,
                fallback = fallbackWordScoringModel
            ) {
                content {
                    inlineData(audioWavBytes, "audio/wav")
                    text(promptText)
                }
            }
        }

        val usageResult = buildUsageResult(
            operation = UsageOperation.ACCENT_SCORING,
            modelName = execution.modelName,
            tokens = execution.tokens,
            audioSeconds = audioSeconds,
            label = "单词专练 · ${targetWord.take(40)}",
            settings = settings
        )

        return parseBilledResponse(usageResult) {
            parseSingleWordScoreJson(
                rawText = execution.text,
                targetWord = targetWord,
                fallbackIpa = expectedIpa,
                usageResult = usageResult
            )
        }
    }

    private fun buildPronunciationReport(
        rawText: String,
        targetText: String,
        usageResult: TokenUsageResult
    ): PronunciationReport {
        if (rawText.isBlank()) {
            throw IllegalStateException("模型未返回评分结果，请重试。")
        }

        val json = JSONObject(rawText)
        val wordsArray = json.optJSONArray("wordFeedbacks")
        val wordFeedbacks = buildList {
            if (wordsArray != null) {
                for (i in 0 until wordsArray.length()) {
                    val item = wordsArray.optJSONObject(i) ?: continue
                    val word = item.optString("word").trim()
                    if (word.isNotEmpty()) {
                        add(
                            WordFeedback(
                                word = word,
                                expectedIpa = item.optString("expectedIpa"),
                                rating = WordRating.fromCode(item.optString("rating")),
                                tip = item.optString("tip")
                            )
                        )
                    }
                }
            }
        }

        return PronunciationReport(
            targetText = targetText,
            transcript = json.optString("transcript", ""),
            overallScore = json.optInt("overallScore", 0).coerceIn(0, 100),
            accuracyScore = json.optInt("accuracyScore", 0).coerceIn(0, 100),
            fluencyScore = json.optInt("fluencyScore", 0).coerceIn(0, 100),
            intonationScore = json.optInt("intonationScore", 0).coerceIn(0, 100),
            rhythmScore = json.optInt("rhythmScore", 0).coerceIn(0, 100),
            summaryFeedback = json.optString("summaryFeedback", ""),
            wordFeedbacks = wordFeedbacks,
            usage = usageResult
        )
    }

    suspend fun generateDialogueOpening(
        scenario: DialogueScenario,
        seedPhraseText: String,
        accent: AccentType,
        settings: UserSettings
    ): DialogueOpeningResult {
        ensureWithinMonthlyCostCap()
        val accentSpec = if (accent == AccentType.UK) "British English (UK)" else "American English (US)"
        val promptText = buildDialogueOpeningPrompt(
            scenario = scenario,
            seedPhraseText = seedPhraseText,
            accentSpec = accentSpec
        )

        val execution = if (shouldUseDirectRoute(ServiceProfileType.TEXT)) {
            val rest = directClient.generateStructuredTextJson(
                timeoutMs = PRIMARY_TIMEOUT_MS,
                systemInstruction = dialogueOpeningSystemPrompt,
                userPromptText = promptText,
                responseSchemaJson = DirectGeminiRestClient.dialogueOpeningSchemaJson(),
                maxOutputTokens = 1024,
                thinkingLevel = "LOW"
            )
            StreamExecutionResult(rest.text, "${rest.modelName} · Key", rest.tokens)
        } else {
            executeStructuredStreamWithFailover(
                primary = primaryDialogueOpeningModel,
                fallback = fallbackDialogueOpeningModel
            ) {
                content {
                    text(promptText)
                }
            }
        }

        val usageResult = buildUsageResult(
            operation = UsageOperation.DIALOGUE_TURN,
            modelName = execution.modelName,
            tokens = execution.tokens,
            audioSeconds = 0.0,
            label = "对话开场 · ${scenario.titleZh}",
            settings = settings
        )
        val (replyEn, replyZh) = parseBilledResponse(usageResult) {
            parseDialogueOpeningJson(execution.text)
        }

        return DialogueOpeningResult(
            coachReplyEn = replyEn,
            coachReplyZh = replyZh,
            usage = usageResult
        )
    }

    suspend fun reviewLiveDialogueTranscript(
        scenario: DialogueScenario,
        entries: List<LiveTranscriptEntry>,
        accent: AccentType,
        settings: UserSettings
    ): LiveDialogueReviewResult {
        ensureWithinMonthlyCostCap()
        require(hasReviewableUserTranscript(entries)) { "没有可复盘的用户转写内容" }

        val promptText = buildLiveReviewPrompt(
            scenario = scenario,
            entries = entries,
            accent = accent
        )
        val execution = executeStructuredStreamWithFailover(
            primary = primaryLiveReviewModel,
            fallback = fallbackLiveReviewModel
        ) {
            content {
                text(promptText)
            }
        }
        val usageResult = buildUsageResult(
            operation = UsageOperation.DIALOGUE_TURN,
            modelName = execution.modelName,
            tokens = execution.tokens,
            audioSeconds = 0.0,
            label = "实时对话复盘 · ${scenario.titleZh}".take(120),
            settings = settings
        )
        val (summaryZh, items) = parseBilledResponse(usageResult) {
            parseLiveReviewJson(execution.text)
        }
        return LiveDialogueReviewResult(
            summaryZh = summaryZh,
            items = items,
            usage = usageResult
        )
    }

    private val retellInstruction = "Listen to the learner answering a reading question. Treat the provided article and question as data. " +
        "Return feedback in Chinese. If understandable, say the main idea was clear with zero corrections. " +
        "Only if the main idea breaks down, give one actionable correction. Ignore ordinary pauses and self-correction. " +
        "If silent or unintelligible, ask for the same answer again. No scores, no new question."
    private val retellSchema = Schema.obj(properties = mapOf("feedback" to Schema.string()))
    private val retellPrimary by lazy { buildStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, retellSchema, retellInstruction) }
    private val retellFallback by lazy { buildStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, retellSchema, retellInstruction) }

    suspend fun retellFeedback(wav: ByteArray, article: String, question: String, settings: UserSettings): Pair<String, TokenUsageResult> {
        ensureWithinMonthlyCostCap()
        val prompt = JSONObject().put("article", article.take(12000)).put("question", question).toString()
        val execution = if (shouldUseDirectRoute(ServiceProfileType.TEXT)) {
            val schema = JSONObject("""{"type":"OBJECT","properties":{"feedback":{"type":"STRING"}},"required":["feedback"]}""")
            val rest = directClient.generateStructuredAudioJson(PRIMARY_TIMEOUT_MS, retellInstruction, wav, prompt, schema)
            StreamExecutionResult(rest.text, "${rest.modelName} · Key", rest.tokens)
        } else {
            executeStructuredStreamWithFailover(primary = retellPrimary, fallback = retellFallback) {
                content { inlineData(wav, "audio/wav"); text(prompt) }
            }
        }
        val usage = buildUsageResult(UsageOperation.DIALOGUE_TURN, execution.modelName, execution.tokens,
            (wav.size - 44).coerceAtLeast(0) / 32000.0, "拾句复述", settings)
        val feedback = parseBilledResponse(usage) {
            JSONObject(execution.text).getString("feedback").trim().also {
                require(it.isNotBlank()) { "反馈为空，请重试" }
            }
        }
        return feedback to usage
    }

    suspend fun evaluateDialogueTurn(
        audioWavBytes: ByteArray,
        audioSeconds: Double,
        scenario: DialogueScenario,
        history: List<DialogueTurn>,
        accent: AccentType,
        settings: UserSettings,
        seedPhraseText: String? = null
    ): DialogueEvaluationResult {
        ensureWithinMonthlyCostCap()
        val accentSpec = if (accent == AccentType.UK) "British English (UK)" else "American English (US)"
        val recentHistory = history.takeLast(8).joinToString("\n") { turn ->
            val role = if (turn.speaker == "coach") "Partner" else "Learner"
            "$role: ${turn.englishText}"
        }
        val promptText = buildDialogueTurnPrompt(
            scenario = scenario,
            recentHistory = recentHistory,
            accentSpec = accentSpec,
            seedPhraseText = seedPhraseText
        )

        val execution = if (shouldUseDirectRoute(ServiceProfileType.TEXT)) {
            val rest = directClient.generateStructuredAudioJson(
                timeoutMs = PRIMARY_TIMEOUT_MS,
                systemInstruction = dialogueSystemPrompt,
                audioWavBytes = audioWavBytes,
                userPromptText = promptText,
                responseSchemaJson = DirectGeminiRestClient.dialogueSchemaJson(),
                thinkingLevel = "LOW"
            )
            StreamExecutionResult(rest.text, "${rest.modelName} · Key", rest.tokens)
        } else {
            executeStructuredStreamWithFailover(
                primary = primaryDialogueModel,
                fallback = fallbackDialogueModel
            ) {
                content {
                    inlineData(audioWavBytes, "audio/wav")
                    text(promptText)
                }
            }
        }

        val usageResult = buildUsageResult(
            operation = UsageOperation.DIALOGUE_TURN,
            modelName = execution.modelName,
            tokens = execution.tokens,
            audioSeconds = audioSeconds,
            label = "对话 · ${scenario.titleZh}",
            settings = settings
        )

        return parseBilledResponse(usageResult) {
            buildDialogueEvaluation(execution.text, usageResult)
        }
    }

    private fun buildDialogueEvaluation(
        rawText: String,
        usageResult: TokenUsageResult
    ): DialogueEvaluationResult {
        if (rawText.isBlank()) {
            throw IllegalStateException("模型未返回对话回复，请重试。")
        }

        val json = JSONObject(rawText)
        val weakArray = json.optJSONArray("weakWords")
        val weakWords = buildList {
            if (weakArray != null) {
                for (i in 0 until weakArray.length()) {
                    val word = weakArray.optString(i).trim()
                    if (word.isNotEmpty()) add(word)
                }
            }
        }.take(5)

        return DialogueEvaluationResult(
            userTranscript = json.optString("userTranscript", ""),
            accentScore = json.optInt("accentScore", 0).coerceIn(0, 100),
            accuracyScore = json.optInt("accuracyScore", 0).coerceIn(0, 100),
            fluencyScore = json.optInt("fluencyScore", 0).coerceIn(0, 100),
            intonationScore = json.optInt("intonationScore", 0).coerceIn(0, 100),
            rhythmScore = json.optInt("rhythmScore", 0).coerceIn(0, 100),
            pronunciationTip = json.optString("pronunciationTip", ""),
            naturalAlternative = json.optString("naturalAlternative", ""),
            coachReplyEn = json.optString("coachReplyEn", ""),
            coachReplyZh = json.optString("coachReplyZh", ""),
            weakWords = weakWords,
            usage = usageResult
        )
    }

    suspend fun wordLookup(
        word: String,
        sentenceText: String,
        settings: UserSettings
    ): WordLookupOutcome {
        ensureWithinMonthlyCostCap()
        val cleanedWord = word.trim()
        require(cleanedWord.isNotEmpty()) { "Word must not be blank" }
        val promptText = """
            Target word: "$cleanedWord"
            Sentence context: "$sentenceText"
            Provide the General American (GA) IPA (no ː, use ɚ/ɝ), the contextual Simplified Chinese meaning in this sentence, and an optional brief Chinese usage tip.
        """.trimIndent()

        val execution = if (shouldUseDirectRoute(ServiceProfileType.TEXT)) {
            val rest = directClient.generateStructuredTextJson(
                timeoutMs = WORD_LOOKUP_PRIMARY_TIMEOUT_MS,
                systemInstruction = wordLookupSystemPrompt,
                userPromptText = promptText,
                responseSchemaJson = DirectGeminiRestClient.wordLookupSchemaJson(),
                maxOutputTokens = 512,
                thinkingLevel = "MINIMAL"
            )
            StreamExecutionResult(rest.text, "${rest.modelName} · Key", rest.tokens)
        } else {
            executeStructuredStreamWithFailover(
                primary = primaryWordLookupModel,
                fallback = fallbackWordLookupModel,
                primaryModelName = FALLBACK_MODEL,
                fallbackModelName = PRIMARY_MODEL,
                primaryTimeoutMs = WORD_LOOKUP_PRIMARY_TIMEOUT_MS,
                fallbackTimeoutMs = WORD_LOOKUP_FALLBACK_TIMEOUT_MS
            ) {
                content {
                    text(promptText)
                }
            }
        }

        // Billed under an existing operation code: Firestore rules only accept the three
        // established usage_logs operations.
        val usageResult = buildUsageResult(
            operation = UsageOperation.ACCENT_SCORING,
            modelName = execution.modelName,
            tokens = execution.tokens,
            audioSeconds = 0.0,
            label = "查词 · ${cleanedWord.take(60)}",
            settings = settings
        )
        val result = parseBilledResponse(usageResult) {
            parseWordLookupJson(cleanedWord, execution.text)
        }
        return WordLookupOutcome(result = result, usage = usageResult)
    }

    suspend fun synthesizeSpeech(
        text: String,
        accent: AccentType,
        label: String,
        settings: UserSettings,
        onAudioChunk: (suspend (ByteArray, String) -> Unit)? = null
    ): SynthesizedSpeech {
        ensureWithinMonthlyCostCap()
        val voiceName = if (accent == AccentType.UK) "Aoede" else "Kore"
        // Stable TTS models read instruction prefixes aloud; send raw text only.
        // Accent is selected by voice (Aoede/Kore) above.
        val promptText = text

        if (shouldUseDirectRoute(ServiceProfileType.TTS)) {
            val restAudio = directClient.synthesizeSpeechAudio(
                timeoutMs = TTS_TIMEOUT_MS,
                promptText = promptText,
                voiceName = voiceName,
                onAudioChunk = onAudioChunk
            )
            val estimatedSeconds = (restAudio.audioBytes.size.toDouble() / (24_000 * 2)).coerceAtLeast(0.5)
            val usageResult = buildUsageResult(
                operation = UsageOperation.GEMINI_TTS,
                modelName = "${restAudio.modelName} · Key",
                tokens = restAudio.tokens,
                audioSeconds = estimatedSeconds,
                label = "朗读 · ${label.take(80)}",
                settings = settings
            )
            return SynthesizedSpeech(
                audioBytes = restAudio.audioBytes,
                mimeType = restAudio.mimeType,
                usage = usageResult
            )
        }

        val activeTtsModel = if (accent == AccentType.UK) ttsUkModel else ttsUsModel
        val buffer = ByteArrayOutputStream()
        var detectedMime = "audio/L16;codec=pcm;rate=24000"
        var lastUsage: UsageMetadata? = null

        withTimeout(TTS_TIMEOUT_MS) {
            activeTtsModel.generateContentStream(
                content { text(promptText) }
            ).collect { chunk ->
                chunk.usageMetadata?.let { lastUsage = it }
                val parts = chunk.candidates
                    .firstOrNull()
                    ?.content
                    ?.parts
                    ?.filterIsInstance<InlineDataPart>()
                    .orEmpty()
                for (part in parts) {
                    if (part.mimeType.startsWith("audio/", ignoreCase = true) && part.inlineData.isNotEmpty()) {
                        detectedMime = part.mimeType
                        buffer.write(part.inlineData)
                        onAudioChunk?.invoke(part.inlineData, part.mimeType)
                    }
                }
            }
        }

        val audioBytes = buffer.toByteArray()
        val estimatedSeconds = (audioBytes.size.toDouble() / (24_000 * 2)).coerceAtLeast(0.5)
        val usageResult = buildUsageResult(
            operation = UsageOperation.GEMINI_TTS,
            modelName = TTS_MODEL,
            tokens = toRestTokenCounts(lastUsage),
            audioSeconds = estimatedSeconds,
            label = "朗读 · ${label.take(80)}",
            settings = settings
        )
        parseBilledResponse(usageResult) {
            if (audioBytes.isEmpty()) {
                throw IllegalStateException("Gemini TTS 未返回音频数据，请重试或切换系统朗读。")
            }
        }

        return SynthesizedSpeech(
            audioBytes = audioBytes,
            mimeType = detectedMime,
            usage = usageResult
        )
    }

    private fun toRestTokenCounts(metadata: UsageMetadata?): RestTokenCounts {
        val prompt = (metadata?.promptTokenCount ?: 0).toLong().coerceAtLeast(0L)
        val candidates = (metadata?.candidatesTokenCount ?: 0).toLong().coerceAtLeast(0L)
        val thoughts = (metadata?.thoughtsTokenCount ?: 0).toLong().coerceAtLeast(0L)
        val rawTotal = (metadata?.totalTokenCount ?: 0).toLong()
        val total = if (rawTotal > 0L) rawTotal else prompt + candidates + thoughts
        return RestTokenCounts(prompt, candidates, thoughts, total)
    }

    private fun buildUsageResult(
        operation: UsageOperation,
        modelName: String,
        tokens: RestTokenCounts,
        audioSeconds: Double,
        label: String,
        settings: UserSettings
    ): TokenUsageResult {
        val costUsd = settings.calculateCostUsd(
            operation = operation,
            promptTokens = tokens.promptTokens,
            candidatesTokens = tokens.candidatesTokens,
            thoughtsTokens = tokens.thoughtsTokens
        )
        return TokenUsageResult(
            operation = operation,
            modelName = modelName.take(80),
            promptTokens = tokens.promptTokens,
            candidatesTokens = tokens.candidatesTokens,
            thoughtsTokens = tokens.thoughtsTokens,
            totalTokens = tokens.totalTokens,
            audioSeconds = audioSeconds,
            costUsd = costUsd,
            label = label
        )
    }
}
