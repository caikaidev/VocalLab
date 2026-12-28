package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.core.normalizeVocabularyWordKey

// Exact word forms checked against curriculum.json's ipaUs. Avoid aligning sentence
// tokens at runtime (e.g. LLM spans multiple sounds) or guessing stress from spelling.
private val curriculumUsIpa = mapOf(
    "actually" to "ˈæktʃuəli",
    "afternoon" to "ˌæftɚˈnun",
    "anything" to "ˈɛniθɪŋ",
    "appointment" to "əˈpɔɪntmənt",
    "approvals" to "əˈpruvəlz",
    "architecture" to "ˈɑrkəˌtɛktʃər",
    "automatic" to "ˌɔtəˈmætɪk",
    "building" to "ˈbɪldɪŋ",
    "codebase" to "ˈkoʊdˌbeɪs",
    "connection" to "kəˈnɛkʃən",
    "correctly" to "kəˈrɛktli",
    "crashing" to "ˈkræʃɪŋ",
    "deadline" to "ˈdɛdˌlaɪn",
    "developer" to "dɪˈvɛləpɚ",
    "developers" to "dɪˈvɛləpɚz",
    "directly" to "dɪˈrɛktli",
    "documentation" to "ˌdɑkjəmənˈteɪʃən",
    "everyone" to "ˈɛvriˌwʌn",
    "everything" to "ˈɛvriθɪŋ",
    "experience" to "ɪkˈspɪriəns",
    "explored" to "ɪkˈsplɔrd",
    "fallback" to "ˈfɔlˌbæk",
    "familiar" to "fəˈmɪljɚ",
    "features" to "ˈfitʃɚz",
    "finished" to "ˈfɪnɪʃt",
    "following" to "ˈfɑloʊɪŋ",
    "framework" to "ˈfreɪmˌwɝk",
    "handling" to "ˈhændlɪŋ",
    "implementation" to "ˌɪmpləmənˈteɪʃən",
    "implementations" to "ˌɪmpləmənˈteɪʃənz",
    "implemented" to "ˈɪmpləˌmɛntɪd",
    "insurance" to "ɪnˈʃʊrəns",
    "interface" to "ˈɪntɚˌfeɪs",
    "iterating" to "ˈɪtəˌreɪtɪŋ",
    "languages" to "ˈlæŋɡwɪdʒɪz",
    "learning" to "ˈlɝnɪŋ",
    "measuring" to "ˈmɛʒɚɪŋ",
    "necessary" to "ˈnɛsəˌsɛri",
    "organized" to "ˈɔrɡəˌnaɪzd",
    "organize" to "ˈɔrɡəˌnaɪz",
    "patterns" to "ˈpætɚnz",
    "performance" to "pɚˈfɔrməns",
    "pointless" to "ˈpɔɪntləs",
    "question" to "ˈkwɛstʃən",
    "questions" to "ˈkwɛstʃənz",
    "requirements" to "rɪˈkwaɪrmənts",
    "reschedule" to "riˈskɛdʒul",
    "response" to "rɪˈspɑns",
    "responsible" to "rɪˈspɑnsəbəl",
    "schedule" to "ˈskɛdʒul",
    "settings" to "ˈsɛtɪŋz",
    "shopping" to "ˈʃɑpɪŋ",
    "smoothly" to "ˈsmuðli",
    "something" to "ˈsʌmθɪŋ",
    "sophisticated" to "səˈfɪstəˌkeɪtɪd",
    "straightforward" to "ˌstreɪtˈfɔrwɚd",
    "structured" to "ˈstrʌktʃɚd",
    "studying" to "ˈstʌdiɪŋ",
    "thursday" to "ˈθɝzdeɪ",
    "tomorrow" to "təˈmɑroʊ",
    "training" to "ˈtreɪnɪŋ",
    "uncomfortable" to "ʌnˈkʌmftəbəl",
    "underlying" to "ˌʌndɚˈlaɪɪŋ",
    "understand" to "ˌʌndɚˈstænd",
    "understood" to "ˌʌndɚˈstʊd",
    "vacation" to "veˈkeɪʃən",
    "wednesday" to "ˈwɛnzdeɪ",
    "yesterday" to "ˈjɛstɚˌdeɪ"
)

internal fun wordCardUsIpa(word: String, ipa: String): String {
    val supplied = ipa.trim()
    if ('ˈ' in supplied) return supplied
    val fallback = curriculumUsIpa[normalizeVocabularyWordKey(word)] ?: return supplied
    return "/$fallback/"
}

// Emphasize the marked onset and vowel, without trying to infer syllable
// boundaries between adjacent consonants. Unknown IPA symbols remain untouched.
internal val markedUsSounds = Regex("[ˈˌ][pbtdkɡgfvθðszʃʒhmnŋlɫrɹwj]*(?:eɪ|aɪ|ɔɪ|aʊ|oʊ|[iɪɛæɑɔʊuʌəɚɝeo])")
