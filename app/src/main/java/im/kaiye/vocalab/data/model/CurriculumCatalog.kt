package im.kaiye.vocalab.data.model

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "CurriculumCatalog"
private const val CURRICULUM_ASSET_PATH = "curriculum.json"

object CurriculumCatalog {

    private val fallbackPhrases: List<PracticePhrase> = listOf(
        PracticePhrase(
            id = "anchor_llm_apis",
            level = PhraseLevel.ANCHOR,
            titleZh = "直接调用大模型接口",
            englishText = "We suggest that developers start by using LLM APIs directly: many patterns can be implemented in a few lines of code.",
            chineseMeaning = "我们建议开发者先直接使用大模型 API：很多模式只需几行代码就能实现。",
            ipaUs = "/wi səɡˈdʒest ðət dɪˈveləpərz stɑːrt baɪ ˈjuːzɪŋ ˌel el ˈem ˌeɪ piː ˈaɪz dəˈrektli ˈmeni ˈpætərnz kən bi ˈɪmplɪmentɪd ɪn ə fjuː laɪnz əv koʊd/",
            ipaUk = "/wiː səˈdʒest ðət dɪˈveləpəz stɑːt baɪ ˈjuːzɪŋ ˌel el ˈem ˌeɪ piː ˈaɪz daɪˈrektli ˈmeni ˈpætənz kən bi ˈɪmplɪmentɪd ɪn ə fjuː laɪnz əv kəʊd/",
            focusHintZh = "注意 developers 重音在第二音节 /dɪˈveləpərz/，LLM APIs 字母缩写读清晰，冒号处做自然意群停顿，lines of 连读为 /laɪnzəv/。",
            chunks = listOf(
                "We suggest",
                "that developers start",
                "by using LLM APIs directly:",
                "many patterns",
                "can be implemented",
                "in a few lines of code."
            )
        ),
        PracticePhrase(
            id = "work_standup_update",
            level = PhraseLevel.WORK,
            titleZh = "站会同步昨日与今日进展",
            englishText = "Yesterday I finished the structured output for the result file, and today I'm wiring it into the main flow.",
            chineseMeaning = "昨天我完成了结果文件的结构化输出，今天正在把它接入主流程。",
            ipaUs = "/ˈjestərdeɪ aɪ ˈfɪnɪʃt ðə ˈstrʌktʃərd ˈaʊtpʊt fər ðə rɪˈzʌlt faɪl ənd təˈdeɪ aɪm ˈwaɪərɪŋ ɪt ˈɪntə ðə meɪn floʊ/",
            ipaUk = "/ˈjestədeɪ aɪ ˈfɪnɪʃt ðə ˈstrʌktʃəd ˈaʊtpʊt fə ðə rɪˈzʌlt faɪl ənd təˈdeɪ aɪm ˈwaɪərɪŋ ɪt ˈɪntə ðə meɪn fləʊ/",
            focusHintZh = "Yesterday 与 today 形成时间对比重读；finished 尾音是清辅音 /t/，wiring it into 注意自然连读 /ˈwaɪərɪŋ ɪt ˈɪntə/。",
            chunks = listOf(
                "Yesterday I finished",
                "the structured output",
                "for the result file,",
                "and today I'm wiring it",
                "into the main flow."
            )
        )
    )

    private val fallbackScenarios: List<DialogueScenario> = listOf(
        DialogueScenario(
            id = "say_one_thing",
            titleZh = "每天说清一件事",
            subtitleZh = "60–90 秒讲清一件事 + 一个追问",
            roleDescription = "A focused speaking coach who gives the learner one clear everyday or work topic to explain in 60-90 seconds, listens for clarity and structure, and responds with a brief acknowledgement followed by exactly one targeted follow-up question.",
            openingLineEn = "Let's do today's 60-to-90-second drill. Pick one thing you solved or learned recently, explain the context, what you did, and the takeaway—whenever you're ready.",
            openingLineZh = "开始今天的 60–90 秒表达练习。选一件你最近解决或学到的事，讲清背景、你的做法和收获——准备好就可以开始。",
            difficultyLabel = "每日锚点",
            starterHints = listOf(
                "Recently I spent some time debugging a tricky issue, and here is how I narrowed it down...",
                "One useful thing I learned this week is how to keep an implementation simple before adding abstractions..."
            )
        )
    )

    @Volatile
    var phrases: List<PracticePhrase> = fallbackPhrases

    @Volatile
    var scenarios: List<DialogueScenario> = fallbackScenarios

    fun load(context: Context) {
        try {
            val rawJson = context.assets.open(CURRICULUM_ASSET_PATH)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val root = JSONObject(rawJson)
            val parsedPhrases = parsePhrases(root.optJSONArray("phrases"))
            val parsedScenarios = parseScenarios(root.optJSONArray("scenarios"))
            phrases = parsedPhrases.ifEmpty { fallbackPhrases }
            scenarios = parsedScenarios.ifEmpty { fallbackScenarios }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load $CURRICULUM_ASSET_PATH, using minimal fallback curriculum", e)
            phrases = fallbackPhrases
            scenarios = fallbackScenarios
        }
    }

    internal fun parsePhrases(array: JSONArray?): List<PracticePhrase> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                val levelName = item.optString("level").trim()
                val level = PhraseLevel.entries.firstOrNull { it.name == levelName } ?: continue
                val englishText = item.optString("englishText").trim()
                if (id.isEmpty() || englishText.isEmpty()) continue
                val chunksArray = item.optJSONArray("chunks")
                val parsedChunks = buildList {
                    if (chunksArray != null) {
                        for (j in 0 until chunksArray.length()) {
                            val chunk = chunksArray.optString(j).trim()
                            if (chunk.isNotEmpty()) add(chunk)
                        }
                    }
                }.ifEmpty { listOf(englishText) }
                val keyPhrasesArray = item.optJSONArray("keyPhrases")
                val parsedKeyPhrases = buildList {
                    if (keyPhrasesArray != null) {
                        for (j in 0 until keyPhrasesArray.length()) {
                            val keyPhrase = keyPhrasesArray.optString(j).trim()
                            if (keyPhrase.isNotEmpty()) add(keyPhrase)
                        }
                    }
                }
                add(
                    PracticePhrase(
                        id = id,
                        level = level,
                        titleZh = item.optString("titleZh"),
                        englishText = englishText,
                        chineseMeaning = item.optString("chineseMeaning"),
                        ipaUs = item.optString("ipaUs"),
                        ipaUk = item.optString("ipaUk"),
                        focusHintZh = item.optString("focusHintZh"),
                        chunks = parsedChunks,
                        keyPhrases = parsedKeyPhrases
                    )
                )
            }
        }
    }

    private fun parseScenarios(array: JSONArray?): List<DialogueScenario> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                val titleZh = item.optString("titleZh").trim()
                if (id.isEmpty() || titleZh.isEmpty()) continue
                val hintsArray = item.optJSONArray("starterHints")
                val starterHints = buildList {
                    if (hintsArray != null) {
                        for (j in 0 until hintsArray.length()) {
                            val hint = hintsArray.optString(j).trim()
                            if (hint.isNotEmpty()) add(hint)
                        }
                    }
                }
                add(
                    DialogueScenario(
                        id = id,
                        titleZh = titleZh,
                        subtitleZh = item.optString("subtitleZh"),
                        roleDescription = item.optString("roleDescription"),
                        openingLineEn = item.optString("openingLineEn"),
                        openingLineZh = item.optString("openingLineZh"),
                        difficultyLabel = item.optString("difficultyLabel"),
                        starterHints = starterHints
                    )
                )
            }
        }
    }
}
