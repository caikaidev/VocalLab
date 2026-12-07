package com.example.data.audio

import com.example.data.model.PhraseLevel
import com.example.data.model.PracticePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import kotlin.random.Random

class EarTrainingModelsTest {

    private fun samplePhrases(): List<PracticePhrase> = listOf(
        phrase("a1", PhraseLevel.ANCHOR, "Anchor sentence one."),
        phrase("w1", PhraseLevel.WORK, "Work sentence one."),
        phrase("i1", PhraseLevel.IELTS, "IELTS sentence one."),
        phrase("d1", PhraseLevel.DAILY, "Daily sentence one."),
        phrase("d2", PhraseLevel.DAILY, "Daily sentence two.")
    )

    private fun phrase(id: String, level: PhraseLevel, en: String) = PracticePhrase(
        id = id,
        level = level,
        titleZh = id,
        englishText = en,
        chineseMeaning = "中文 $id",
        ipaUs = "",
        ipaUk = "",
        focusHintZh = ""
    )

    @Test
    fun `category filter returns all or matching level phrases`() {
        val all = samplePhrases()
        assertEquals(5, buildEarTrainingPlaylist(all, EarTrainingCategory.ALL, shuffle = false).size)
        assertEquals(listOf("a1"), buildEarTrainingPlaylist(all, EarTrainingCategory.ANCHOR, shuffle = false).map { it.id })
        assertEquals(listOf("w1"), buildEarTrainingPlaylist(all, EarTrainingCategory.WORK, shuffle = false).map { it.id })
        assertEquals(listOf("i1"), buildEarTrainingPlaylist(all, EarTrainingCategory.IELTS, shuffle = false).map { it.id })
        assertEquals(listOf("d1", "d2"), buildEarTrainingPlaylist(all, EarTrainingCategory.DAILY, shuffle = false).map { it.id })
    }

    @Test
    fun `shuffle preserves exact set of phrases while changing order`() {
        val all = samplePhrases()
        val sequential = buildEarTrainingPlaylist(all, EarTrainingCategory.ALL, shuffle = false)
        val shuffled = buildEarTrainingPlaylist(all, EarTrainingCategory.ALL, shuffle = true, random = Random(42))
        assertEquals(sequential.map { it.id }.toSet(), shuffled.map { it.id }.toSet())
        assertNotEquals(sequential.map { it.id }, shuffled.map { it.id })
    }

    @Test
    fun `tts cache key matches AccentStudio format for cross-mode reuse`() {
        assertEquals("US|Hello world.", earTrainingTtsCacheKey("US", "  Hello world.  "))
    }
}
