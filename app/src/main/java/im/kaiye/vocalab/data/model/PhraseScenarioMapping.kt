package im.kaiye.vocalab.data.model

object PhraseScenarioMapping {

    val PHRASE_TO_SCENARIO_ID: Map<String, String> = mapOf(
        // 站会同步
        "work_standup_update" to "daily_standup",
        "work_blocked_fixture" to "daily_standup",
        "daily_010" to "daily_standup",
        // 项目进度汇报
        "work_progress_01" to "daily_standup",
        "work_progress_02" to "daily_standup",
        "work_progress_03" to "daily_standup",
        "work_progress_04" to "daily_standup",
        "work_progress_05" to "daily_standup",
        "work_progress_06" to "daily_standup",
        "work_progress_07" to "daily_standup",
        "work_progress_08" to "daily_standup",
        "work_progress_09" to "daily_standup",
        // 解释一个公开 PR
        "work_pr_fallback" to "explain_pr",
        "daily_003" to "explain_pr",
        // 代码评审讨论
        "work_review_request" to "code_review",
        // 雅思口语 Part 1 基线
        "ielts_work_background" to "ielts_part1",
        "ielts_free_time" to "ielts_part1",
        "ielts_morning_study" to "ielts_part1",
        "ielts_english_motivation" to "ielts_part1",
        // 每天说清一件事
        "anchor_llm_apis" to "say_one_thing",
        "anchor_framework_code" to "say_one_thing",
        "anchor_agents_simple" to "say_one_thing",
        "anchor_measure_iterate" to "say_one_thing",
        // 工作沟通：需求确认 / 听不懂 / 会议跟进
        "work_confirm_01" to "work_meeting",
        "work_confirm_02" to "work_meeting",
        "work_confirm_03" to "work_meeting",
        "work_confirm_04" to "work_meeting",
        "work_confirm_05" to "work_meeting",
        "work_confirm_06" to "work_meeting",
        "work_confirm_07" to "work_meeting",
        "work_confirm_08" to "work_meeting",
        "work_confirm_09" to "work_meeting",
        "work_unclear_01" to "work_meeting",
        "work_unclear_02" to "work_meeting",
        "work_unclear_03" to "work_meeting",
        "work_unclear_04" to "work_meeting",
        "work_unclear_05" to "work_meeting",
        "work_unclear_06" to "work_meeting",
        "work_unclear_07" to "work_meeting",
        "work_unclear_08" to "work_meeting",
        "work_unclear_09" to "work_meeting",
        "work_followup_01" to "work_meeting",
        "work_followup_02" to "work_meeting",
        "work_followup_03" to "work_meeting",
        "work_followup_04" to "work_meeting",
        "work_followup_05" to "work_meeting",
        "work_followup_06" to "work_meeting",
        "work_followup_07" to "work_meeting",
        "work_followup_08" to "work_meeting",
        "work_followup_09" to "work_meeting"
    )

    fun scenarioIdForPhrase(phraseId: String): String? =
        PHRASE_TO_SCENARIO_ID[phraseId]

    fun scenarioForPhrase(
        phraseId: String,
        scenarios: List<DialogueScenario> = CurriculumCatalog.scenarios
    ): DialogueScenario? {
        val scenarioId = scenarioIdForPhrase(phraseId) ?: return null
        return scenarios.firstOrNull { it.id == scenarioId }
    }
}
