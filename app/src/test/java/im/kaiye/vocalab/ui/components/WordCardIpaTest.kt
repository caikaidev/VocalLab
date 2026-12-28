package im.kaiye.vocalab.ui.components

import androidx.test.core.app.ApplicationProvider
import im.kaiye.vocalab.data.model.CurriculumCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WordCardIpaTest {
    @Test
    fun missingStressUsesExactUsWordForms() {
        assertEquals("/ˌdɑkjəmənˈteɪʃən/", wordCardUsIpa(" Documentation ", ""))
        assertEquals("/rɪˈkwaɪrmənts/", wordCardUsIpa("requirements", "/rɪkwaɪrmənts/"))
        assertEquals("/riˈskɛdʒul/", wordCardUsIpa("RESCHEDULE", ""))
        assertEquals("/kəˈrɛktli/", wordCardUsIpa("correctly", ""))
        assertEquals("/ˈɪmpləˌmɛntɪd/", wordCardUsIpa("implemented", ""))
        assertEquals("/ˌɪmpləmənˈteɪʃən/", wordCardUsIpa("implementation", ""))
    }

    @Test
    fun highlightsOnlyExplicitStressThroughTheVowel() {
        fun marked(ipa: String) = markedUsSounds.findAll(ipa).map { it.value }.toList()
        assertEquals(listOf("ˌdɑ", "ˈteɪ"), marked("/ˌdɑkjəmənˈteɪʃən/"))
        assertEquals(listOf("ˈkwaɪ"), marked("/rɪˈkwaɪrmənts/"))
        assertEquals(listOf("ˈskɛ"), marked("/riˈskɛdʒul/"))
        assertTrue(marked("/wɪð/").isEmpty())
    }

    @Test
    fun preservesContextualStressAndNeverGuessesFromSubstrings() {
        assertEquals("/dəˈvɛləpɚ/", wordCardUsIpa("developer", "/dəˈvɛləpɚ/"))
        assertEquals("/kənˈflɪkt/", wordCardUsIpa("conflict", "/kənˈflɪkt/"))
        assertEquals("/wɪð/", wordCardUsIpa("with", "/wɪð/"))
        for (word in listOf("it", "conflict", "reimplemented", "empty-result", "unknown")) {
            assertEquals("", wordCardUsIpa(word, ""))
        }
    }

    @Test
    fun localReadingsMatchUsIpaInTheSourceCurriculum() {
        CurriculumCatalog.load(ApplicationProvider.getApplicationContext())
        val phrases = CurriculumCatalog.phrases
        val words = Regex("[a-z0-9]+(?:[-'][a-z0-9]+)*")
        val sources = phrases.flatMap { phrase ->
            words.findAll(phrase.englishText.lowercase()).map { it.value to phrase.ipaUs }
        }.groupBy({ it.first }, { it.second })
        val covered = sources.filterKeys { wordCardUsIpa(it, "").isNotBlank() }
        assertTrue(covered.size >= 68)
        covered.forEach { (word, sentences) ->
            val ipa = wordCardUsIpa(word, "").trim('/')
            assertTrue("$word $ipa", 'ˈ' in ipa && sentences.any { sentence ->
                sentence.split(' ', '/', ',', '.', '?', '!').contains(ipa)
            })
        }
    }
}
