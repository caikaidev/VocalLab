package im.kaiye.vocalab.data.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhraseScenarioMappingTest {

    @Test
    fun `mapped phrases resolve to expected scenarios in curriculum asset`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        CurriculumCatalog.load(context)

        val expectedMappings = mapOf(
            "work_standup_update" to "daily_standup",
            "work_blocked_fixture" to "daily_standup",
            "daily_010" to "daily_standup",
            "work_pr_fallback" to "explain_pr",
            "daily_003" to "explain_pr",
            "work_review_request" to "code_review",
            "ielts_work_background" to "ielts_part1",
            "ielts_free_time" to "ielts_part1",
            "ielts_morning_study" to "ielts_part1",
            "ielts_english_motivation" to "ielts_part1",
            "anchor_llm_apis" to "say_one_thing",
            "anchor_framework_code" to "say_one_thing",
            "anchor_agents_simple" to "say_one_thing",
            "anchor_measure_iterate" to "say_one_thing"
        )

        assertEquals(expectedMappings, PhraseScenarioMapping.PHRASE_TO_SCENARIO_ID)

        expectedMappings.forEach { (phraseId, expectedScenarioId) ->
            assertEquals(expectedScenarioId, PhraseScenarioMapping.scenarioIdForPhrase(phraseId))
            val scenario = PhraseScenarioMapping.scenarioForPhrase(phraseId)
            assertNotNull("Expected scenario for $phraseId", scenario)
            assertEquals(expectedScenarioId, scenario?.id)
        }
    }

    @Test
    fun `unmapped daily and unknown phrases return null`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        CurriculumCatalog.load(context)

        val unmappedIds = listOf(
            "daily_001", "daily_002", "daily_004", "daily_005", "daily_006",
            "daily_007", "daily_008", "daily_009", "daily_011", "daily_012", "daily_013",
            "custom_sentence_123"
        )

        unmappedIds.forEach { phraseId ->
            assertNull("Expected no mapping for $phraseId", PhraseScenarioMapping.scenarioIdForPhrase(phraseId))
            assertNull("Expected no scenario for $phraseId", PhraseScenarioMapping.scenarioForPhrase(phraseId))
        }
    }
}
