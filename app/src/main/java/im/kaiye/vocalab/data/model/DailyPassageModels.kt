package im.kaiye.vocalab.data.model

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private const val TAG = "DailyPassageCatalog"
private const val DAILY_PASSAGES_ASSET_PATH = "daily_passages.json"

enum class DailyPassageCategory(val labelZh: String) {
    WORK("工作场景"),
    DAILY("日常场景");

    companion object {
        fun fromCode(raw: String?): DailyPassageCategory? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

data class PassageKeyPhrase(
    val phrase: String,
    val meaningZh: String
)

data class PassageSentence(
    val index: Int,
    val english: String,
    val chinese: String
)

data class DailyPassage(
    val id: String,
    val category: DailyPassageCategory,
    val level: String,
    val titleZh: String,
    val titleEn: String,
    val summaryZh: String,
    val retellPromptZh: String,
    val keyPhrases: List<PassageKeyPhrase>,
    val sentences: List<PassageSentence>
) {
    val fullEnglishText: String
        get() = sentences.joinToString(" ") { it.english.trim() }

    val fullChineseText: String
        get() = sentences.joinToString("") { it.chinese.trim() }

    val wordCount: Int
        get() = countEnglishWords(fullEnglishText)
}

private val ENGLISH_WORD_REGEX = Regex("[A-Za-z0-9]+(?:['\\u2019-][A-Za-z0-9]+)*")

fun countEnglishWords(text: String): Int {
    if (text.isBlank()) return 0
    return ENGLISH_WORD_REGEX.findAll(text).count()
}

/**
 * Formats a local calendar day key (`YYYY-MM-DD`) for check-in persistence and daily recommendations.
 */
fun localDayKey(
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): String {
    val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
    val year = cal.get(Calendar.YEAR)
    val month = cal.get(Calendar.MONTH) + 1
    val day = cal.get(Calendar.DAY_OF_MONTH)
    return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
}

/**
 * Deterministic daily recommendation cycling through [passages] once per local calendar day.
 */
fun recommendDailyPassage(
    passages: List<DailyPassage>,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): DailyPassage? {
    if (passages.isEmpty()) return null
    val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
    val year = cal.get(Calendar.YEAR)
    val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
    val ordinalDay = (year * 366 + dayOfYear).coerceAtLeast(0)
    return passages[ordinalDay % passages.size]
}

object DailyPassageCatalog {

    private val fallbackPassages: List<DailyPassage> = listOf(
        DailyPassage(
            id = "work_standup_sprint",
            category = DailyPassageCategory.WORK,
            level = "A2-B1",
            titleZh = "每日站会与迭代同步",
            titleEn = "A Smooth Morning Standup",
            summaryZh = "介绍了一个软件团队每天早上九点的十分钟站会流程：成员依次简短同步昨天完成的任务、今天的工作重点以及遇到的阻碍，把细节留到会后专项沟通。",
            retellPromptZh = "用 2–3 句英文复述这个团队的站会流程，试着用上 stay on track、run into a blocker、follow up after。",
            keyPhrases = listOf(
                PassageKeyPhrase("stay on track", "保持进度正常"),
                PassageKeyPhrase("wrap up", "收尾、完成"),
                PassageKeyPhrase("run into a blocker", "遇到阻碍/卡点"),
                PassageKeyPhrase("follow up after", "会后跟进"),
                PassageKeyPhrase("keep it brief", "保持简短")
            ),
            sentences = listOf(
                PassageSentence(
                    0,
                    "Every morning at nine, our engineering team meets for a quick ten-minute standup.",
                    "每天早上九点，我们的工程团队都会开一个十分钟的快速站会。"
                ),
                PassageSentence(
                    1,
                    "The goal is simple: everyone shares a brief update so the whole sprint stays on track.",
                    "目标很简单：每个人简短同步一下进展，确保整个迭代保持正常进度。"
                ),
                PassageSentence(
                    2,
                    "I usually start by mentioning what I wrapped up yesterday, like fixing a login bug or reviewing a pull request.",
                    "我通常会先说昨天收尾的工作，比如修复了一个登录缺陷，或者评审了一个合并请求。"
                ),
                PassageSentence(
                    3,
                    "Next, I explain my main priority for today so my teammates know what I am focusing on.",
                    "接着，我会说明今天的首要任务，让同事清楚我的工作重心。"
                ),
                PassageSentence(
                    4,
                    "If I run into a blocker, such as a missing test account or a slow API, I bring it up right away.",
                    "如果我遇到了阻碍，比如缺少测试账号或接口响应很慢，我会马上提出来。"
                ),
                PassageSentence(
                    5,
                    "Instead of solving deep technical problems during the call, we keep it brief and follow up after in a smaller chat.",
                    "我们不会在站会上展开解决复杂的技术细节，而是保持简短，会后拉小群单独跟进。"
                ),
                PassageSentence(
                    6,
                    "This simple habit saves time and helps everyone start the workday with clear focus.",
                    "这个简单的习惯既省时间，又能让每个人带着清晰的目标开启一天的工作。"
                )
            )
        )
    )

    @Volatile
    var passages: List<DailyPassage> = fallbackPassages

    fun load(context: Context) {
        try {
            val rawJson = context.assets.open(DAILY_PASSAGES_ASSET_PATH)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val parsed = parsePassagesJson(rawJson)
            passages = parsed.ifEmpty { fallbackPassages }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load $DAILY_PASSAGES_ASSET_PATH, using fallback", e)
            passages = fallbackPassages
        }
    }

    internal fun parsePassagesJson(rawJson: String): List<DailyPassage> {
        val root = JSONObject(rawJson)
        return parsePassages(root.optJSONArray("passages"))
    }

    internal fun parsePassages(array: JSONArray?): List<DailyPassage> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                val category = DailyPassageCategory.fromCode(item.optString("category")) ?: continue
                val titleZh = item.optString("titleZh").trim()
                val titleEn = item.optString("titleEn").trim()
                val sentencesArray = item.optJSONArray("sentences")
                val sentences = buildList {
                    if (sentencesArray != null) {
                        for (j in 0 until sentencesArray.length()) {
                            val sObj = sentencesArray.optJSONObject(j) ?: continue
                            val en = sObj.optString("english").trim()
                            val zh = sObj.optString("chinese").trim()
                            if (en.isNotEmpty()) {
                                add(PassageSentence(index = size, english = en, chinese = zh))
                            }
                        }
                    }
                }
                if (id.isEmpty() || titleZh.isEmpty() || sentences.isEmpty()) continue
                val keyPhrasesArray = item.optJSONArray("keyPhrases")
                val keyPhrases = buildList {
                    if (keyPhrasesArray != null) {
                        for (k in 0 until keyPhrasesArray.length()) {
                            val kpObj = keyPhrasesArray.optJSONObject(k) ?: continue
                            val phrase = kpObj.optString("phrase").trim()
                            val meaningZh = kpObj.optString("meaningZh").trim()
                            if (phrase.isNotEmpty() && meaningZh.isNotEmpty()) {
                                add(PassageKeyPhrase(phrase = phrase, meaningZh = meaningZh))
                            }
                        }
                    }
                }
                add(
                    DailyPassage(
                        id = id,
                        category = category,
                        level = item.optString("level").trim().ifBlank { "A2-B1" },
                        titleZh = titleZh,
                        titleEn = titleEn.ifBlank { titleZh },
                        summaryZh = item.optString("summaryZh").trim(),
                        retellPromptZh = item.optString("retellPromptZh").trim(),
                        keyPhrases = keyPhrases,
                        sentences = sentences
                    )
                )
            }
        }
    }
}
