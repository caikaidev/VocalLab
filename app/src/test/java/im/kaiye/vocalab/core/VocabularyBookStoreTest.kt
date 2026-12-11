package im.kaiye.vocalab.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VocabularyBookStoreTest {

    @Test
    fun `addWord deduplicates case-insensitively and sorts by createdAt descending`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_vocab_dedup_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        var fakeNow = 1_700_000_001_000L
        val store = VocabularyBookStore(prefs = prefs, clock = { fakeNow })

        assertTrue(
            store.addWord(
                word = "actually",
                ipa = "/ˈæktʃuəli/",
                meaning = "实际上；其实",
                sourceSentence = "I actually prefer working from home."
            )
        )

        // Duplicate with different casing and surrounding whitespace must be rejected
        fakeNow = 1_700_000_002_000L
        assertFalse(
            store.addWord(
                word = "  Actually ",
                ipa = "/ˈæktʃuəli/",
                meaning = "重复释义",
                sourceSentence = "Another sentence."
            )
        )
        assertFalse(
            store.addWord(
                word = "   ",
                ipa = "",
                meaning = "空白词",
                sourceSentence = ""
            )
        )

        fakeNow = 1_700_000_003_000L
        assertTrue(
            store.addWord(
                word = "schedule",
                ipa = "/ˈskedʒuːl/",
                meaning = "日程安排",
                sourceSentence = "Let me check my schedule for tomorrow."
            )
        )

        assertTrue(store.containsWord("ACTUALLY"))
        assertTrue(store.containsWord("schedule"))
        assertFalse(store.containsWord("missing"))

        val entries = store.entries.value
        assertEquals(2, entries.size)
        // Reverse chronological order: newest first
        assertEquals("schedule", entries[0].word)
        assertEquals(1_700_000_003_000L, entries[0].createdAt)
        assertEquals("actually", entries[1].word)
        assertEquals("实际上；其实", entries[1].meaning)
        assertEquals("I actually prefer working from home.", entries[1].sourceSentence)
        assertEquals(DEFAULT_VOCABULARY_MASTERY, entries[1].mastery)
    }

    @Test
    fun `removeWord deletes single entry case-insensitively and persists removal`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_vocab_delete_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val store = VocabularyBookStore(prefs)
        store.addWord(
            word = "clarify",
            ipa = "/ˈklærəfaɪ/",
            meaning = "澄清；说明",
            sourceSentence = "Could you clarify the timeline?",
            createdAt = 1000L
        )
        store.addWord(
            word = "deadline",
            ipa = "/ˈdedlaɪn/",
            meaning = "截止日期",
            sourceSentence = "We need to meet the deadline.",
            createdAt = 2000L
        )

        assertFalse(store.removeWord("nonexistent"))
        assertTrue(store.removeWord("CLARIFY"))
        assertFalse(store.containsWord("clarify"))
        assertTrue(store.containsWord("deadline"))
        assertEquals(1, store.entries.value.size)

        val reloaded = VocabularyBookStore(prefs)
        assertEquals(1, reloaded.entries.value.size)
        assertEquals("deadline", reloaded.entries.value.first().word)
    }

    @Test
    fun `persistence round-trip preserves all fields including reserved mastery field`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_vocab_roundtrip_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val original = listOf(
            VocabularyEntry(
                word = "nuance",
                ipa = "/ˈnjuːɑːns/",
                meaning = "细微差别",
                sourceSentence = "That captures the exact nuance of the phrase.",
                createdAt = 1_700_000_010_000L,
                mastery = 2
            ),
            VocabularyEntry(
                word = "concise",
                ipa = "/kənˈsaɪs/",
                meaning = "简明扼要的",
                sourceSentence = "Try to keep your summary concise.",
                createdAt = 1_700_000_005_000L,
                mastery = DEFAULT_VOCABULARY_MASTERY
            )
        )

        val json = serializeVocabularyEntries(original)
        val restoredFromJson = deserializeVocabularyEntries(json)
        assertEquals(original, restoredFromJson)

        val store = VocabularyBookStore(prefs)
        store.addEntry(original[1])
        store.addEntry(original[0])

        val reloaded = VocabularyBookStore(prefs)
        assertEquals(original, reloaded.entries.value)
    }

    @Test
    fun `deserialization defaults missing mastery, ignores unknown future fields, and handles corrupt json`() {
        val legacyAndFutureJson = """
            {
              "version": 1,
              "entries": [
                {
                  "word": "resilient",
                  "ipa": "/rɪˈzɪliənt/",
                  "meaning": "有韧性的",
                  "sourceSentence": "The team remained resilient under pressure.",
                  "createdAt": 5000,
                  "futureT44ReviewIntervalDays": 7
                },
                {
                  "word": "RESILIENT",
                  "ipa": "/dup/",
                  "meaning": "重复旧记录",
                  "sourceSentence": "Older duplicate",
                  "createdAt": 1000
                },
                {
                  "word": "   ",
                  "meaning": "blank should be skipped",
                  "createdAt": 9000
                }
              ]
            }
        """.trimIndent()

        val parsed = deserializeVocabularyEntries(legacyAndFutureJson)
        assertEquals(1, parsed.size)
        assertEquals("resilient", parsed[0].word)
        assertEquals(DEFAULT_VOCABULARY_MASTERY, parsed[0].mastery)
        assertEquals(5000L, parsed[0].createdAt)

        assertTrue(deserializeVocabularyEntries(null).isEmpty())
        assertTrue(deserializeVocabularyEntries("").isEmpty())
        assertTrue(deserializeVocabularyEntries("{not valid json").isEmpty())
    }

    @Test
    fun `recordStudyResult persists cross-day mastery transitions, manual reset, and study session count`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_vocab_t44_mastery_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        fun ts(year: Int, month: Int, day: Int, hour: Int): Long =
            Calendar.getInstance(tz).apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

        var fakeNow = ts(2026, 12, 8, 10)
        val store = VocabularyBookStore(
            prefs = prefs,
            clock = { fakeNow },
            timeZoneProvider = { tz }
        )

        store.addWord(
            word = "iterate",
            ipa = "/ˈɪtəreɪt/",
            meaning = "迭代；反复改进",
            sourceSentence = "We iterate on implementations quickly."
        )

        // Day 1 pass #1: NEW -> LEARNING
        val t1 = store.recordStudyResult("iterate", passed = true)
        assertNotNull(t1)
        assertEquals(VocabularyMasteryState.LEARNING, t1!!.newState)
        assertFalse(t1.newlyMastered)
        assertEquals(VOCABULARY_MASTERY_LEARNING, store.entries.value.first().mastery)

        // Day 1 pass #2 (same calendar day): stays LEARNING
        fakeNow = ts(2026, 12, 8, 22)
        val t2 = store.recordStudyResult("ITERATE", passed = true)
        assertEquals(VocabularyMasteryState.LEARNING, t2!!.newState)
        assertFalse(t2.newlyMastered)

        // Reload store on Day 2 and pass: LEARNING -> MASTERED
        fakeNow = ts(2026, 12, 9, 8)
        val reloaded = VocabularyBookStore(
            prefs = prefs,
            clock = { fakeNow },
            timeZoneProvider = { tz }
        )
        val t3 = reloaded.recordStudyResult("iterate", passed = true)
        assertEquals(VocabularyMasteryState.MASTERED, t3!!.newState)
        assertTrue(t3.newlyMastered)
        assertEquals(VOCABULARY_MASTERY_MASTERED, reloaded.entries.value.first().mastery)

        // Manual reset back to LEARNING on Day 2
        assertTrue(reloaded.resetMasteryToLearning("iterate"))
        assertEquals(VOCABULARY_MASTERY_LEARNING, reloaded.entries.value.first().mastery)

        // Passing on same day as reset stays LEARNING; passing on Day 3 graduates to MASTERED
        val tResetSameDay = reloaded.recordStudyResult("iterate", passed = true)
        assertEquals(VocabularyMasteryState.LEARNING, tResetSameDay!!.newState)
        assertFalse(tResetSameDay.newlyMastered)

        fakeNow = ts(2026, 12, 10, 9)
        val tResetNextDay = reloaded.recordStudyResult("iterate", passed = true)
        assertEquals(VocabularyMasteryState.MASTERED, tResetNextDay!!.newState)
        assertTrue(tResetNextDay.newlyMastered)

        // Local cumulative study session count persists across reload
        assertEquals(0, reloaded.studySessionCount.value)
        assertEquals(1, reloaded.incrementStudySessionCount())
        assertEquals(2, reloaded.incrementStudySessionCount())
        val reloadedAgain = VocabularyBookStore(prefs = prefs, clock = { fakeNow }, timeZoneProvider = { tz })
        assertEquals(2, reloadedAgain.studySessionCount.value)
        assertEquals(VOCABULARY_MASTERY_MASTERED, reloadedAgain.entries.value.first().mastery)
    }
}
