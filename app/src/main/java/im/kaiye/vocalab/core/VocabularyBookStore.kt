package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone

private const val VOCABULARY_BOOK_PREFS_NAME = "vocalab_vocabulary_book_prefs"
const val KEY_VOCABULARY_BOOK_ENTRIES = "vocabulary_book_entries_json"
const val KEY_VOCABULARY_LAST_PASSED_DAYS = "vocabulary_last_passed_days_json"
const val KEY_VOCABULARY_STUDY_SESSION_COUNT = "vocabulary_study_session_count"
const val VOCABULARY_BOOK_SCHEMA_VERSION = 1
const val DEFAULT_VOCABULARY_MASTERY = 0

/**
 * A user-collected vocabulary item (T43 / Issue #62).
 *
 * Strictly isolated from T32 `WordMastery` (pronunciation weak words) and from
 * `VocaLabViewModel.wordLookupCache`.
 *
 * [mastery] is reserved with a default value ([DEFAULT_VOCABULARY_MASTERY]) so T44
 * can track vocabulary mastery directly on the same store without breaking existing records.
 */
data class VocabularyEntry(
    val word: String,
    val ipa: String,
    val meaning: String,
    val sourceSentence: String,
    val createdAt: Long,
    val mastery: Int = DEFAULT_VOCABULARY_MASTERY
)

fun normalizeVocabularyWordKey(word: String): String =
    word.trim().lowercase(Locale.ROOT)

internal fun sortAndDeduplicateVocabularyEntries(
    entries: List<VocabularyEntry>
): List<VocabularyEntry> {
    val sorted = entries
        .mapNotNull { entry ->
            val cleanedWord = entry.word.trim()
            if (cleanedWord.isEmpty()) return@mapNotNull null
            entry.copy(
                word = cleanedWord,
                ipa = entry.ipa.trim(),
                meaning = entry.meaning.trim(),
                sourceSentence = entry.sourceSentence.trim(),
                createdAt = entry.createdAt.coerceAtLeast(0L),
                mastery = entry.mastery.coerceAtLeast(DEFAULT_VOCABULARY_MASTERY)
            )
        }
        .sortedByDescending { it.createdAt }

    val seenKeys = LinkedHashSet<String>(sorted.size)
    val deduplicated = ArrayList<VocabularyEntry>(sorted.size)
    for (entry in sorted) {
        val key = normalizeVocabularyWordKey(entry.word)
        if (seenKeys.add(key)) {
            deduplicated.add(entry)
        }
    }
    return deduplicated
}

fun serializeVocabularyEntries(entries: List<VocabularyEntry>): String {
    val normalized = sortAndDeduplicateVocabularyEntries(entries)
    val array = JSONArray()
    for (entry in normalized) {
        val obj = JSONObject()
        obj.put("word", entry.word)
        obj.put("ipa", entry.ipa)
        obj.put("meaning", entry.meaning)
        obj.put("sourceSentence", entry.sourceSentence)
        obj.put("createdAt", entry.createdAt)
        obj.put("mastery", entry.mastery)
        array.put(obj)
    }
    val root = JSONObject()
    root.put("version", VOCABULARY_BOOK_SCHEMA_VERSION)
    root.put("entries", array)
    return root.toString()
}

fun deserializeVocabularyEntries(rawJson: String?): List<VocabularyEntry> {
    val trimmed = rawJson?.trim().orEmpty()
    if (trimmed.isEmpty()) return emptyList()

    val array = runCatching {
        if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            root.optJSONArray("entries") ?: JSONArray()
        }
    }.getOrNull() ?: return emptyList()

    val parsed = ArrayList<VocabularyEntry>(array.length())
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val word = obj.optCleanString("word")
        if (word.isEmpty()) continue
        val ipa = obj.optCleanString("ipa")
        val meaning = obj.optCleanString("meaning")
        val sourceSentence = obj.optCleanString("sourceSentence")
        val createdAt = obj.optLong("createdAt", 0L).coerceAtLeast(0L)
        val mastery = obj.optInt("mastery", DEFAULT_VOCABULARY_MASTERY)
            .coerceAtLeast(DEFAULT_VOCABULARY_MASTERY)
        parsed.add(
            VocabularyEntry(
                word = word,
                ipa = ipa,
                meaning = meaning,
                sourceSentence = sourceSentence,
                createdAt = createdAt,
                mastery = mastery
            )
        )
    }
    return sortAndDeduplicateVocabularyEntries(parsed)
}

private fun JSONObject.optCleanString(key: String): String =
    if (isNull(key)) "" else optString(key, "").trim()

/**
 * Local-only persistence for the Vocabulary Book (生词本), stored in SharedPreferences
 * alongside AccuracyDrillStore, FluencyDrillStore, EarTrainingStore, and MonthlyCostCapStore.
 */
class VocabularyBookStore internal constructor(
    private val prefs: SharedPreferences,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() }
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(
            VOCABULARY_BOOK_PREFS_NAME,
            Context.MODE_PRIVATE
        )
    )

    private val _entries = MutableStateFlow(readEntriesFromPrefs())
    val entries: StateFlow<List<VocabularyEntry>> = _entries.asStateFlow()

    private val _studySessionCount = MutableStateFlow(
        prefs.getInt(KEY_VOCABULARY_STUDY_SESSION_COUNT, 0).coerceAtLeast(0)
    )
    val studySessionCount: StateFlow<Int> = _studySessionCount.asStateFlow()

    private var lastPassedDays: MutableMap<String, Int> = readLastPassedDaysFromPrefs()

    @Synchronized
    fun containsWord(word: String): Boolean {
        val key = normalizeVocabularyWordKey(word)
        if (key.isEmpty()) return false
        return _entries.value.any { normalizeVocabularyWordKey(it.word) == key }
    }

    /**
     * Adds [entry] if no word with the same case-insensitive key exists.
     * Returns `true` if added, `false` if blank or already present.
     */
    @Synchronized
    fun addEntry(entry: VocabularyEntry): Boolean {
        val cleanedWord = entry.word.trim()
        val key = normalizeVocabularyWordKey(cleanedWord)
        if (key.isEmpty()) return false

        val current = _entries.value
        if (current.any { normalizeVocabularyWordKey(it.word) == key }) {
            return false
        }

        val normalizedEntry = entry.copy(
            word = cleanedWord,
            ipa = entry.ipa.trim(),
            meaning = entry.meaning.trim(),
            sourceSentence = entry.sourceSentence.trim(),
            createdAt = entry.createdAt.coerceAtLeast(0L),
            mastery = entry.mastery.coerceAtLeast(DEFAULT_VOCABULARY_MASTERY)
        )
        val updated = sortAndDeduplicateVocabularyEntries(current + normalizedEntry)
        if (normalizedEntry.mastery == DEFAULT_VOCABULARY_MASTERY && lastPassedDays.remove(key) != null) {
            persistLastPassedDays()
        }
        persist(updated)
        return true
    }

    @Synchronized
    fun addWord(
        word: String,
        ipa: String,
        meaning: String,
        sourceSentence: String,
        createdAt: Long = clock(),
        mastery: Int = DEFAULT_VOCABULARY_MASTERY
    ): Boolean = addEntry(
        VocabularyEntry(
            word = word,
            ipa = ipa,
            meaning = meaning,
            sourceSentence = sourceSentence,
            createdAt = createdAt,
            mastery = mastery
        )
    )

    /**
     * Removes the entry matching [word] (case-insensitive).
     * Returns `true` if an entry was removed, `false` otherwise.
     */
    @Synchronized
    fun removeWord(word: String): Boolean {
        val key = normalizeVocabularyWordKey(word)
        if (key.isEmpty()) return false

        val current = _entries.value
        val updated = current.filterNot { normalizeVocabularyWordKey(it.word) == key }
        if (updated.size == current.size) {
            return false
        }
        if (lastPassedDays.remove(key) != null) {
            persistLastPassedDays()
        }
        persist(updated)
        return true
    }

    /**
     * Records a vocabulary study outcome for [word] using the reserved [VocabularyEntry.mastery]
     * field without modifying the T43 entry JSON schema.
     *
     * State machine:
     * - NEW (0) --[pass]--> LEARNING (1)
     * - LEARNING (1) --[pass on a later local calendar day]--> MASTERED (2)
     */
    @Synchronized
    fun recordStudyResult(
        word: String,
        passed: Boolean,
        nowMillis: Long = clock(),
        timeZone: TimeZone = timeZoneProvider()
    ): VocabularyMasteryTransition? {
        val key = normalizeVocabularyWordKey(word)
        if (key.isEmpty()) return null

        val current = _entries.value
        val index = current.indexOfFirst { normalizeVocabularyWordKey(it.word) == key }
        if (index < 0) return null

        val entry = current[index]
        val todayDayKey = localCalendarDayKey(nowMillis, timeZone)
        val transition = advanceVocabularyMastery(
            currentMastery = entry.mastery,
            lastPassedDayKey = lastPassedDays[key],
            todayDayKey = todayDayKey,
            passed = passed
        )

        if (passed) {
            val newDayKey = transition.newLastPassedDayKey
            var dayChanged = false
            if (newDayKey != null && lastPassedDays[key] != newDayKey) {
                lastPassedDays[key] = newDayKey
                dayChanged = true
            }
            if (entry.mastery != transition.newMastery) {
                val updated = current.toMutableList()
                updated[index] = entry.copy(mastery = transition.newMastery)
                persist(sortAndDeduplicateVocabularyEntries(updated))
            }
            if (dayChanged) {
                persistLastPassedDays()
            }
        }
        return transition
    }

    /**
     * Manually resets a word (typically MASTERED) back to LEARNING so it re-enters regular study sessions.
     */
    @Synchronized
    fun resetMasteryToLearning(
        word: String,
        nowMillis: Long = clock(),
        timeZone: TimeZone = timeZoneProvider()
    ): Boolean {
        val key = normalizeVocabularyWordKey(word)
        if (key.isEmpty()) return false

        val current = _entries.value
        val index = current.indexOfFirst { normalizeVocabularyWordKey(it.word) == key }
        if (index < 0) return false

        val entry = current[index]
        val todayDayKey = localCalendarDayKey(nowMillis, timeZone)
        val updated = current.toMutableList()
        updated[index] = entry.copy(mastery = VOCABULARY_MASTERY_LEARNING)
        lastPassedDays[key] = todayDayKey
        persistLastPassedDays()
        persist(sortAndDeduplicateVocabularyEntries(updated))
        return true
    }

    @Synchronized
    fun incrementStudySessionCount(): Int {
        val next = (_studySessionCount.value + 1).coerceAtLeast(1)
        prefs.edit().putInt(KEY_VOCABULARY_STUDY_SESSION_COUNT, next).apply()
        _studySessionCount.value = next
        return next
    }

    private fun readEntriesFromPrefs(): List<VocabularyEntry> =
        deserializeVocabularyEntries(prefs.getString(KEY_VOCABULARY_BOOK_ENTRIES, null))

    private fun readLastPassedDaysFromPrefs(): MutableMap<String, Int> {
        val raw = prefs.getString(KEY_VOCABULARY_LAST_PASSED_DAYS, null)?.trim().orEmpty()
        if (raw.isEmpty()) return LinkedHashMap()
        val result = LinkedHashMap<String, Int>()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val day = obj.optInt(k, 0)
                if (k.isNotBlank() && day > 0) {
                    result[k] = day
                }
            }
        }
        return result
    }

    private fun persistLastPassedDays() {
        val obj = JSONObject()
        for ((k, v) in lastPassedDays) {
            obj.put(k, v)
        }
        prefs.edit()
            .putString(KEY_VOCABULARY_LAST_PASSED_DAYS, obj.toString())
            .apply()
    }

    private fun persist(updated: List<VocabularyEntry>) {
        prefs.edit()
            .putString(KEY_VOCABULARY_BOOK_ENTRIES, serializeVocabularyEntries(updated))
            .apply()
        _entries.value = updated
    }
}
