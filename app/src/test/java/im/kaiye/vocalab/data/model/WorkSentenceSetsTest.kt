package im.kaiye.vocalab.data.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Content contract for the six work-scenario sentence sets (A2-B1, Chinese meanings
 * and key phrases) added for a new hire joining an English-speaking team.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WorkSentenceSetsTest {

    private val setPrefixes = linkedMapOf(
        "work_intro_" to "自我介绍",
        "work_progress_" to "进度汇报",
        "work_confirm_" to "需求确认",
        "work_unclear_" to "听不懂",
        "work_followup_" to "会议跟进",
        "work_time_" to "请假协调"
    )

    private fun loadCatalog(): List<PracticePhrase> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        CurriculumCatalog.load(context)
        return CurriculumCatalog.phrases
    }

    @Test
    fun `each work sentence set has 8 to 10 A2-B1 sentences with full learning fields`() {
        val allPhrases = loadCatalog()
        setPrefixes.forEach { (prefix, labelZh) ->
            val setPhrases = allPhrases.filter { it.id.startsWith(prefix) }
            assertTrue(
                "Set $labelZh ($prefix) should have 8..10 sentences but had ${setPhrases.size}",
                setPhrases.size in 8..10
            )
            setPhrases.forEach { phrase ->
                assertEquals("Phrase ${phrase.id} should be WORK level", PhraseLevel.WORK, phrase.level)
                assertTrue(
                    "Phrase ${phrase.id} title should start with the set label $labelZh",
                    phrase.titleZh.startsWith(labelZh)
                )
                val wordCount = phrase.englishText.trim().split(Regex("\\s+")).size
                assertTrue(
                    "Phrase ${phrase.id} should stay within A2-B1 length (4..18 words) but had $wordCount",
                    wordCount in 4..18
                )
                assertTrue("Phrase ${phrase.id} needs a Chinese meaning", phrase.chineseMeaning.isNotBlank())
                assertTrue(
                    "Phrase ${phrase.id} ipaUs should be slash-wrapped",
                    phrase.ipaUs.length > 2 && phrase.ipaUs.startsWith("/") && phrase.ipaUs.endsWith("/")
                )
                assertTrue(
                    "Phrase ${phrase.id} ipaUk should be slash-wrapped",
                    phrase.ipaUk.length > 2 && phrase.ipaUk.startsWith("/") && phrase.ipaUk.endsWith("/")
                )
                assertTrue("Phrase ${phrase.id} needs a pronunciation focus hint", phrase.focusHintZh.isNotBlank())
                assertEquals(
                    "Chunks for ${phrase.id} should join to englishText",
                    phrase.englishText,
                    phrase.chunks.joinToString(" ")
                )
                val keyPhrases = phrase.effectiveKeyPhrases
                assertTrue(
                    "Phrase ${phrase.id} should carry 1..3 key phrases but had ${keyPhrases.size}",
                    keyPhrases.size in 1..3
                )
                keyPhrases.forEach { keyPhrase ->
                    assertTrue(
                        "Key phrase '$keyPhrase' of ${phrase.id} should follow 'english · 中文'",
                        keyPhrase.contains(" · ")
                    )
                    val (en, zh) = keyPhrase.split(" · ", limit = 2)
                    assertTrue("Key phrase of ${phrase.id} needs an English part", en.isNotBlank())
                    assertTrue(
                        "Key phrase '$keyPhrase' of ${phrase.id} needs a Chinese gloss",
                        zh.any { it.code in 0x4E00..0x9FFF }
                    )
                }
            }
        }
    }

    @Test
    fun `work sentence set ids and english texts are unique across the whole curriculum`() {
        val allPhrases = loadCatalog()
        val ids = allPhrases.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        val normalizedTexts = allPhrases.map { it.englishText.trim().replace(Regex("\\s+"), " ").lowercase() }
        assertEquals(normalizedTexts.size, normalizedTexts.distinct().size)
    }

    @Test
    fun `new work sets are appended after the original four WORK phrases without touching them`() {
        val allPhrases = loadCatalog()
        val workPhrases = allPhrases.filter { it.level == PhraseLevel.WORK }
        assertEquals(58, workPhrases.size)

        val originalWorkIds = listOf("work_standup_update", "work_pr_fallback", "work_blocked_fixture", "work_review_request")
        assertEquals(originalWorkIds, workPhrases.take(4).map { it.id })
        // New sets follow the original WORK block in stable id order.
        val expectedNewOrder = workPhrases.drop(4).map { it.id }
        val builtNewOrder = setPrefixes.keys.flatMap { prefix ->
            workPhrases.filter { it.id.startsWith(prefix) }.map { it.id }
        }
        assertEquals(expectedNewOrder, builtNewOrder)

        // Pre-existing curriculum stays intact: all 25 original phrases keep their relative order.
        val originalIds = listOf(
            "anchor_llm_apis", "anchor_framework_code", "anchor_agents_simple", "anchor_measure_iterate",
            "work_standup_update", "work_pr_fallback", "work_blocked_fixture", "work_review_request",
            "ielts_work_background", "ielts_free_time", "ielts_morning_study", "ielts_english_motivation"
        ) + (1..13).map { "daily_%03d".format(it) }
        assertEquals(originalIds, allPhrases.filter { it.id in originalIds }.map { it.id })
        // 4 anchor + 4 original work + 4 ielts + 13 daily = 25 pre-existing phrases preserved.
        assertEquals(25, allPhrases.count { it.id in originalIds })
    }

    @Test
    fun `work scenario mappings route progress and meeting sentences to dialogues`() {
        loadCatalog()
        setPrefixes.keys.forEach { prefix ->
            val ids = CurriculumCatalog.phrases.map { it.id }.filter { it.startsWith(prefix) }
            ids.forEach { id ->
                when (prefix) {
                    "work_progress_" -> assertEquals("daily_standup", PhraseScenarioMapping.scenarioIdForPhrase(id))
                    "work_confirm_", "work_unclear_", "work_followup_" ->
                        assertEquals("work_meeting", PhraseScenarioMapping.scenarioIdForPhrase(id))
                    else -> assertEquals(null, PhraseScenarioMapping.scenarioIdForPhrase(id))
                }
            }
        }
        // The mapped work_meeting scenario itself must exist in the catalog.
        val scenario = PhraseScenarioMapping.scenarioForPhrase("work_confirm_01")
        assertEquals("work_meeting", scenario?.id)
        assertEquals("工作表达", scenario?.difficultyLabel)
    }
}
