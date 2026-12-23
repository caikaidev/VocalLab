package im.kaiye.vocalab.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AccentType(val code: String, val labelZh: String, val shortLabel: String) {
    US("US", "美式英语 (US)", "US 美式"),
    UK("UK", "英式英语 (UK)", "UK 英式");

    companion object {
        fun fromCode(raw: String?): AccentType =
            entries.firstOrNull { it.code == raw } ?: US
    }
}

enum class TtsEngineMode(val code: String, val labelZh: String) {
    GEMINI_TTS("GEMINI_TTS", "Gemini 3.1 TTS（高拟真）"),
    CF_RELAY("CF_RELAY", "CF 中转"),
    DEVICE_TTS("DEVICE_TTS", "系统本地朗读（零额度）");

    companion object {
        fun fromCode(raw: String?): TtsEngineMode =
            entries.firstOrNull { it.code == raw } ?: GEMINI_TTS
    }
}

enum class CurrencyMode(val code: String, val symbol: String) {
    USD("USD", "$"),
    CNY("CNY", "¥");

    companion object {
        fun fromCode(raw: String?): CurrencyMode =
            entries.firstOrNull { it.code == raw } ?: CNY
    }
}

enum class UsageOperation(val code: String, val labelZh: String) {
    ACCENT_SCORING("ACCENT_SCORING", "口音精准打分"),
    DIALOGUE_TURN("DIALOGUE_TURN", "情景语音对话"),
    GEMINI_TTS("GEMINI_TTS", "Gemini TTS 朗读");

    companion object {
        fun fromCode(raw: String?): UsageOperation =
            entries.firstOrNull { it.code == raw } ?: ACCENT_SCORING
    }
}

enum class WordRating(val code: String) {
    GOOD("GOOD"),
    FAIR("FAIR"),
    NEEDS_WORK("NEEDS_WORK");

    companion object {
        fun fromCode(raw: String?): WordRating =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: FAIR
    }
}

@Keep
@IgnoreExtraProperties
data class UserSettings(
    val userId: String = "",
    val targetAccent: String = AccentType.US.code,
    val ttsEngine: String = TtsEngineMode.GEMINI_TTS.code,
    val currency: String = CurrencyMode.CNY.code,
    val usdToCnyRate: Double = 7.25,
    val monthlyBudgetUsd: Double = 5.0,
    val inputPricePer1M: Double = 0.30,
    val outputPricePer1M: Double = 2.50,
    val ttsInputPricePer1M: Double = 0.50,
    val ttsOutputPricePer1M: Double = 10.00,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val accentEnum: AccentType get() = AccentType.fromCode(targetAccent)
    val ttsEngineEnum: TtsEngineMode get() = TtsEngineMode.fromCode(ttsEngine)
    val currencyEnum: CurrencyMode get() = CurrencyMode.fromCode(currency)

    fun calculateCostUsd(
        operation: UsageOperation,
        promptTokens: Long,
        candidatesTokens: Long,
        thoughtsTokens: Long
    ): Double {
        val outputTotal = (candidatesTokens + thoughtsTokens).coerceAtLeast(0L)
        val inputCount = promptTokens.coerceAtLeast(0L)
        return when (operation) {
            UsageOperation.GEMINI_TTS -> {
                (inputCount / 1_000_000.0) * ttsInputPricePer1M +
                    (outputTotal / 1_000_000.0) * ttsOutputPricePer1M
            }
            else -> {
                (inputCount / 1_000_000.0) * inputPricePer1M +
                    (outputTotal / 1_000_000.0) * outputPricePer1M
            }
        }
    }

    fun formatCost(costUsd: Double): String {
        val value = if (currencyEnum == CurrencyMode.CNY) costUsd * usdToCnyRate else costUsd
        val symbol = currencyEnum.symbol
        return when {
            value == 0.0 -> "${symbol}0.0000"
            value < 0.01 -> "$symbol${"%.4f".format(value)}"
            else -> "$symbol${"%.3f".format(value)}"
        }
    }
}

@Keep
@IgnoreExtraProperties
data class PracticeSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val mode: String = "ACCENT",
    val accent: String = AccentType.US.code,
    val title: String = "",
    val targetText: String = "",
    val transcript: String = "",
    val overallScore: Int = 0,
    val accuracyScore: Int = 0,
    val fluencyScore: Int = 0,
    val intonationScore: Int = 0,
    val rhythmScore: Int = 0,
    val summaryFeedback: String = "",
    val weakWords: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UsageLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val operation: String = UsageOperation.ACCENT_SCORING.code,
    val modelName: String = "",
    val promptTokens: Long = 0L,
    val candidatesTokens: Long = 0L,
    val thoughtsTokens: Long = 0L,
    val totalTokens: Long = 0L,
    val audioSeconds: Double = 0.0,
    val costUsd: Double = 0.0,
    val label: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val operationEnum: UsageOperation get() = UsageOperation.fromCode(operation)
}

data class TokenUsageResult(
    val operation: UsageOperation,
    val modelName: String,
    val promptTokens: Long,
    val candidatesTokens: Long,
    val thoughtsTokens: Long,
    val totalTokens: Long,
    val audioSeconds: Double,
    val costUsd: Double,
    val label: String
)

data class WordFeedback(
    val word: String,
    val expectedIpa: String,
    val rating: WordRating,
    val tip: String
)

enum class ScoringMode(val code: String) {
    GEMINI("GEMINI"),
    CF_TRANSCRIBE("CF_TRANSCRIBE")
}

data class PronunciationReport(
    val targetText: String,
    val transcript: String,
    val overallScore: Int,
    val accuracyScore: Int,
    val fluencyScore: Int,
    val intonationScore: Int,
    val rhythmScore: Int,
    val summaryFeedback: String,
    val wordFeedbacks: List<WordFeedback>,
    val usage: TokenUsageResult,
    val scoringMode: ScoringMode = ScoringMode.GEMINI
) {
    val isCfTranscribeMode: Boolean
        get() = scoringMode == ScoringMode.CF_TRANSCRIBE
}

data class WordPronunciationScore(
    val targetWord: String,
    val expectedIpa: String,
    val score: Int,
    val rating: WordRating,
    val heardText: String,
    val tipZh: String,
    val usage: TokenUsageResult,
    val scoringMode: ScoringMode = ScoringMode.GEMINI
) {
    val isCfTranscribeMode: Boolean
        get() = scoringMode == ScoringMode.CF_TRANSCRIBE
}

data class DialogueTurn(
    val id: String,
    val speaker: String, // "coach" or "user"
    val englishText: String,
    val chineseHint: String = "",
    val accentScore: Int? = null,
    val pronunciationTip: String = "",
    val naturalAlternative: String = "",
    val usageLabel: String = ""
)

data class PracticePhrase(
    val id: String,
    val level: PhraseLevel,
    val titleZh: String,
    val englishText: String,
    val chineseMeaning: String,
    val ipaUs: String,
    val ipaUk: String,
    val focusHintZh: String,
    val chunks: List<String> = listOf(englishText),
    val keyPhrases: List<String> = emptyList()
) {
    val effectiveChunks: List<String>
        get() = chunks.map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(englishText) }

    val effectiveKeyPhrases: List<String>
        get() = keyPhrases.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

enum class PhraseLevel(val labelZh: String) {
    ANCHOR("每日锚点"),
    WORK("工作表达"),
    IELTS("雅思口语"),
    DAILY("日常用话"),
    IMPORTED("导入语料")
}

data class DialogueScenario(
    val id: String,
    val titleZh: String,
    val subtitleZh: String,
    val roleDescription: String,
    val openingLineEn: String,
    val openingLineZh: String,
    val difficultyLabel: String,
    val starterHints: List<String>
)
