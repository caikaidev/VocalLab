package im.kaiye.vocalab.practice

data class Sentence(val id: String, val topic: String, val english: String, val chinese: String)

class PracticeBook {
    val sentences = listOf(
        Sentence("anchor_llm_apis", "直接调用大模型接口", "We suggest that developers start by using LLM APIs directly: many patterns can be implemented in a few lines of code.", "我们建议开发者先直接使用大模型 API：很多模式只需几行代码就能实现。"),
        Sentence("anchor_framework_code", "理解框架底层实现", "If you do use a framework, ensure you understand the underlying code.", "如果你确实要使用框架，请确保自己理解它的底层代码。"),
        Sentence("anchor_agents_simple", "复杂任务与简洁实现", "Agents can handle sophisticated tasks, but their implementation is often straightforward.", "智能体能够处理复杂任务，但它们的实现往往很直接。"),
        Sentence("anchor_measure_iterate", "度量效果并持续迭代", "The key to success, as with any LLM features, is measuring performance and iterating on implementations.", "与所有大模型功能一样，成功的关键在于评估效果并持续迭代实现。"),
        Sentence("ielts_work_background", "Part 1 · 职业与工作年限", "I work as an Android developer, and I've been in this field for over six years.", "我是一名 Android 开发者，在这个领域已经工作六年多了。"),
        Sentence("ielts_free_time", "Part 1 · 业余时间安排", "In my free time, I usually go to the gym or spend time with my family.", "空闲时间我通常会去健身房，或者陪陪家人。"),
        Sentence("ielts_morning_study", "Part 1 · 偏好晨间学习", "I prefer studying in the morning, because my mind is clearer and the house is quiet.", "我更喜欢在早上学习，因为头脑更清醒，家里也很安静。"),
        Sentence("ielts_english_motivation", "Part 1 · 学英语的职业动力", "Learning English matters to me because it opens up more options in my career.", "学英语对我很重要，因为它能为我的职业发展打开更多选择。"),
        Sentence("tea", "咖啡店", "Could I have a little less ice, please?", "请帮我少放一点冰，好吗？"),
        Sentence("seat", "咖啡店", "Is it okay if I sit here?", "我可以坐在这里吗？"),
        Sentence("time", "约时间", "Would tomorrow morning work for you?", "明天上午你方便吗？"),
        Sentence("delay", "约时间", "I'm running a few minutes late.", "我会晚到几分钟。"),
        Sentence("repeat", "日常交流", "Could you say that a little more slowly?", "你能再说慢一点吗？"),
        Sentence("plan", "日常交流", "I was going to cook, but we went out instead.", "本来想做饭，后来我们出去吃了。")
    )

    fun resume(savedId: String): Sentence = sentences.firstOrNull { it.id == savedId } ?: sentences.first()

    fun next(currentId: String): Sentence =
        sentences[(sentences.indexOfFirst { it.id == currentId } + 1) % sentences.size]

    fun acceptsRecording(duration: Double): Boolean = duration.isFinite() && duration >= 0.5

    fun completedCount(savedIds: List<String>): Int = sentences.count { it.id in savedIds }
}
