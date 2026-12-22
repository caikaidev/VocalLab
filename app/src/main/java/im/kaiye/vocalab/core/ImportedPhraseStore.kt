package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

private const val IMPORTED_PHRASES_PREFS_NAME = "vocalab_imported_phrases_prefs"
const val KEY_IMPORTED_PHRASES_JSON = "imported_phrases_json"
const val IMPORTED_PHRASES_SCHEMA_VERSION = 1

/**
 * Merges built-in curriculum phrases with user-imported phrases.
 * Preserves built-in order first, followed by imported phrases in stored order,
 * ensuring no duplicate phrase IDs exist in the combined list.
 */
fun mergePhrases(
    builtIn: List<PracticePhrase>,
    imported: List<PracticePhrase>
): List<PracticePhrase> {
    if (imported.isEmpty()) return builtIn
    val seenIds = HashSet<String>(builtIn.size + imported.size)
    val merged = ArrayList<PracticePhrase>(builtIn.size + imported.size)
    for (phrase in builtIn) {
        if (seenIds.add(phrase.id)) {
            merged.add(phrase)
        }
    }
    for (phrase in imported) {
        if (seenIds.add(phrase.id)) {
            merged.add(phrase)
        }
    }
    return merged
}

fun serializeImportedPhrases(phrases: List<PracticePhrase>): String {
    val normalized = deduplicateImportedPhrases(phrases)
    val array = JSONArray()
    for (phrase in normalized) {
        val obj = JSONObject()
        obj.put("id", phrase.id)
        obj.put("level", phrase.level.name)
        obj.put("titleZh", phrase.titleZh)
        obj.put("englishText", phrase.englishText)
        obj.put("chineseMeaning", phrase.chineseMeaning)
        obj.put("ipaUs", phrase.ipaUs)
        obj.put("ipaUk", phrase.ipaUk)
        obj.put("focusHintZh", phrase.focusHintZh)
        val chunksArray = JSONArray()
        phrase.effectiveChunks.forEach { chunksArray.put(it) }
        obj.put("chunks", chunksArray)
        val keyPhrasesArray = JSONArray()
        phrase.effectiveKeyPhrases.forEach { keyPhrasesArray.put(it) }
        if (keyPhrasesArray.length() > 0) {
            obj.put("keyPhrases", keyPhrasesArray)
        }
        array.put(obj)
    }
    val root = JSONObject()
    root.put("version", IMPORTED_PHRASES_SCHEMA_VERSION)
    root.put("phrases", array)
    return root.toString()
}

fun deserializeImportedPhrases(rawJson: String?): List<PracticePhrase> {
    val trimmed = rawJson?.trim().orEmpty()
    if (trimmed.isEmpty()) return emptyList()

    val array = runCatching {
        if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            root.optJSONArray("phrases") ?: JSONArray()
        }
    }.getOrNull() ?: return emptyList()

    val parsed = ArrayList<PracticePhrase>(array.length())
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val id = obj.optCleanStringField("id")
        val englishText = obj.optCleanStringField("englishText")
        val chineseMeaning = obj.optCleanStringField("chineseMeaning")
        val titleZh = obj.optCleanStringField("titleZh")
        if (id.isEmpty() || englishText.isEmpty() || chineseMeaning.isEmpty() || titleZh.isEmpty()) {
            continue
        }
        val levelName = obj.optCleanStringField("level")
        val level = PhraseLevel.entries.firstOrNull { it.name.equals(levelName, ignoreCase = true) }
            ?: PhraseLevel.IMPORTED
        val chunksArray = obj.optJSONArray("chunks")
        val parsedChunks = buildList {
            if (chunksArray != null) {
                for (j in 0 until chunksArray.length()) {
                    val chunk = (chunksArray.opt(j) as? String)?.trim().orEmpty()
                    if (chunk.isNotEmpty()) add(chunk)
                }
            }
        }.ifEmpty { listOf(englishText) }
        val keyPhrasesArray = obj.optJSONArray("keyPhrases")
        val parsedKeyPhrases = buildList {
            if (keyPhrasesArray != null) {
                for (j in 0 until keyPhrasesArray.length()) {
                    val keyPhrase = (keyPhrasesArray.opt(j) as? String)?.trim().orEmpty()
                    if (keyPhrase.isNotEmpty()) add(keyPhrase)
                }
            }
        }

        parsed.add(
            PracticePhrase(
                id = id,
                level = level,
                titleZh = titleZh,
                englishText = englishText,
                chineseMeaning = chineseMeaning,
                ipaUs = obj.optCleanStringField("ipaUs"),
                ipaUk = obj.optCleanStringField("ipaUk"),
                focusHintZh = obj.optCleanStringField("focusHintZh"),
                chunks = parsedChunks,
                keyPhrases = parsedKeyPhrases
            )
        )
    }
    return deduplicateImportedPhrases(parsed)
}

internal fun deduplicateImportedPhrases(phrases: List<PracticePhrase>): List<PracticePhrase> {
    val seenIds = HashSet<String>(phrases.size)
    val seenTexts = HashSet<String>(phrases.size)
    val result = ArrayList<PracticePhrase>(phrases.size)
    for (phrase in phrases) {
        val cleanedId = phrase.id.trim()
        val cleanedEnglish = phrase.englishText.trim()
        val cleanedMeaning = phrase.chineseMeaning.trim()
        val cleanedTitle = phrase.titleZh.trim()
        if (cleanedId.isEmpty() || cleanedEnglish.isEmpty() || cleanedMeaning.isEmpty() || cleanedTitle.isEmpty()) {
            continue
        }
        val textKey = normalizeEnglishTextKey(cleanedEnglish)
        if (!seenIds.add(cleanedId) || !seenTexts.add(textKey)) {
            continue
        }
        val cleanedChunks = phrase.chunks.map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { listOf(cleanedEnglish) }
        result.add(
            phrase.copy(
                id = cleanedId,
                titleZh = cleanedTitle,
                englishText = cleanedEnglish,
                chineseMeaning = cleanedMeaning,
                ipaUs = phrase.ipaUs.trim(),
                ipaUk = phrase.ipaUk.trim(),
                focusHintZh = phrase.focusHintZh.trim(),
                chunks = cleanedChunks,
                keyPhrases = phrase.effectiveKeyPhrases
            )
        )
    }
    return result
}

/**
 * Local-only persistence for user-imported phrases (T48 / Issue #69), stored in SharedPreferences
 * alongside VocabularyBookStore. Never modifies assets/curriculum.json or Firestore.
 */
class ImportedPhraseStore internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(
            IMPORTED_PHRASES_PREFS_NAME,
            Context.MODE_PRIVATE
        )
    )

    private val _phrases = MutableStateFlow(readFromPrefs())
    val phrases: StateFlow<List<PracticePhrase>> = _phrases.asStateFlow()

    @Synchronized
    fun containsId(phraseId: String): Boolean {
        val trimmed = phraseId.trim()
        if (trimmed.isEmpty()) return false
        return _phrases.value.any { it.id == trimmed }
    }

    /**
     * Appends [newPhrases] (skipping any duplicate IDs or normalized englishText)
     * and returns the number of phrases actually added.
     */
    @Synchronized
    fun addPhrases(newPhrases: List<PracticePhrase>): Int {
        if (newPhrases.isEmpty()) return 0
        val current = _phrases.value
        val updated = deduplicateImportedPhrases(current + newPhrases)
        val addedCount = (updated.size - current.size).coerceAtLeast(0)
        if (addedCount == 0) return 0
        persist(updated)
        return addedCount
    }

    /**
     * Removes a single imported phrase by [phraseId].
     * Returns `true` if a phrase was removed, `false` otherwise.
     */
    @Synchronized
    fun removePhrase(phraseId: String): Boolean {
        val trimmed = phraseId.trim()
        if (trimmed.isEmpty()) return false
        val current = _phrases.value
        val updated = current.filterNot { it.id == trimmed }
        if (updated.size == current.size) return false
        persist(updated)
        return true
    }

    /**
     * Removes all imported phrases and returns how many were cleared.
     */
    @Synchronized
    fun clearAll(): Int {
        val count = _phrases.value.size
        if (count == 0) return 0
        persist(emptyList())
        return count
    }

    private fun readFromPrefs(): List<PracticePhrase> =
        deserializeImportedPhrases(prefs.getString(KEY_IMPORTED_PHRASES_JSON, null))

    private fun persist(updated: List<PracticePhrase>) {
        prefs.edit()
            .putString(KEY_IMPORTED_PHRASES_JSON, serializeImportedPhrases(updated))
            .apply()
        _phrases.value = updated
    }
}

/**
 * Process-scoped holder so VocaLabViewModel and EarTrainingRuntime (including EarTrainingPlaybackService)
 * always observe the exact same ImportedPhraseStore instance.
 */
object ImportedPhraseRuntime {
    @Volatile
    private var sharedStore: ImportedPhraseStore? = null

    fun store(context: Context): ImportedPhraseStore {
        return sharedStore ?: synchronized(this) {
            sharedStore ?: ImportedPhraseStore(context.applicationContext).also { sharedStore = it }
        }
    }
}
