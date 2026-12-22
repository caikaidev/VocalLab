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

        val expectedMappings = buildMap {
            // 站会同步
            put("work_standup_update", "daily_standup")
            put("work_blocked_fixture", "daily_standup")
            put("daily_010", "daily_standup")
            // 项目进度汇报 → 站会同步
            (1..9).forEach { index -> put("work_progress_%02d".format(index), "daily_standup") }
            // 解释一个公开 PR
            put("work_pr_fallback", "explain_pr")
            put("daily_003", "explain_pr")
            // 代码评审讨论
            put("work_review_request", "code_review")
            // 雅思口语 Part 1 基线
            put("ielts_work_background", "ielts_part1")
            put("ielts_free_time", "ielts_part1")
            put("ielts_morning_study", "ielts_part1")
            put("ielts_english_motivation", "ielts_part1")
            // 每天说清一件事
            put("anchor_llm_apis", "say_one_thing")
            put("anchor_framework_code", "say_one_thing")
            put("anchor_agents_simple", "say_one_thing")
            put("anchor_measure_iterate", "say_one_thing")
            // 工作沟通：需求确认 / 听不懂 / 会议跟进
            listOf("work_confirm_", "work_unclear_", "work_followup_").forEach { prefix ->
                (1..9).forEach { index -> put("$prefix%02d".format(index), "work_meeting") }
            }
        }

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
            // 自我介绍与请假协调句集暂无对应情景
            "work_intro_01", "work_time_01",
            "custom_sentence_123"
        )

        unmappedIds.forEach { phraseId ->
            assertNull("Expected no mapping for $phraseId", PhraseScenarioMapping.scenarioIdForPhrase(phraseId))
            assertNull("Expected no scenario for $phraseId", PhraseScenarioMapping.scenarioForPhrase(phraseId))
        }
    }
}
