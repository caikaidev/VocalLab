package im.kaiye.vocalab.practice

data class Sentence(val id: String, val topic: String, val english: String, val chinese: String)

class PracticeBook {
    val sentences = listOf(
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
