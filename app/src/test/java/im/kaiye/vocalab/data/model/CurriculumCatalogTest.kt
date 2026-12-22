package im.kaiye.vocalab.data.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CurriculumCatalogTest {

    @Test
    fun `parsePhrases parses chunks and keyPhrases arrays with safe fallbacks`() {
        val json = """
            [
              {
                "id": "with_chunks",
                "level": "ANCHOR",
                "titleZh": "有意群",
                "englishText": "First part second part.",
                "chunks": ["First part", "second part."],
                "keyPhrases": ["first part · 第一部分", "  ", "second part · 第二部分"]
              },
              {
                "id": "without_chunks",
                "level": "WORK",
                "titleZh": "无意群",
                "englishText": "Single fallback sentence."
              },
              {
                "id": "empty_chunks",
                "level": "IELTS",
                "titleZh": "空意群",
                "englishText": "Empty list fallback.",
                "chunks": []
              }
            ]
        """.trimIndent()

        val parsed = CurriculumCatalog.parsePhrases(JSONArray(json))
        assertEquals(3, parsed.size)
        assertEquals(listOf("First part", "second part."), parsed[0].chunks)
        assertEquals(
            listOf("first part · 第一部分", "second part · 第二部分"),
            parsed[0].effectiveKeyPhrases
        )
        assertEquals(emptyList<String>(), parsed[1].keyPhrases)
        assertEquals(emptyList<String>(), parsed[2].keyPhrases)
        assertEquals(listOf("Single fallback sentence."), parsed[1].chunks)
        assertEquals(listOf("Empty list fallback."), parsed[2].chunks)
    }

    @Test
    fun `loaded curriculum asset phrases have chunks joining strictly to englishText`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        CurriculumCatalog.load(context)

        assertTrue(CurriculumCatalog.phrases.isNotEmpty())
        assertEquals(79, CurriculumCatalog.phrases.size)
        assertEquals(
            listOf(PhraseLevel.ANCHOR, PhraseLevel.WORK, PhraseLevel.IELTS, PhraseLevel.DAILY, PhraseLevel.IMPORTED),
            PhraseLevel.entries
        )
        assertEquals("日常用话", PhraseLevel.DAILY.labelZh)
        assertEquals("导入语料", PhraseLevel.IMPORTED.labelZh)
        val dailyPhrases = CurriculumCatalog.phrases.filter { it.level == PhraseLevel.DAILY }
        assertEquals(13, dailyPhrases.size)
        assertTrue(dailyPhrases.all { it.id.startsWith("daily_") })

        CurriculumCatalog.phrases.forEach { phrase ->
            assertTrue("Phrase ${phrase.id} should have non-empty chunks", phrase.chunks.isNotEmpty())
            assertEquals(
                "Chunks for ${phrase.id} should join to englishText",
                phrase.englishText,
                phrase.chunks.joinToString(" ")
            )
        }
    }
}
