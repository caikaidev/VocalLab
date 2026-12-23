package im.kaiye.vocalab.data.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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
class DailyPassageCatalogTest {

    @Test
    fun `built-in daily passages asset contains valid work and daily A2-B1 passages of 100-200 words`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        DailyPassageCatalog.load(context)

        val passages = DailyPassageCatalog.passages
        assertEquals(10, passages.size)
        assertEquals(5, passages.count { it.category == DailyPassageCategory.WORK })
        assertEquals(5, passages.count { it.category == DailyPassageCategory.DAILY })

        val allowedLevels = setOf("A2", "A2-B1", "B1")
        val ids = HashSet<String>()
        passages.forEach { passage ->
            assertTrue("Duplicate passage id: ${passage.id}", ids.add(passage.id))
            assertTrue("Invalid level ${passage.level} on ${passage.id}", passage.level in allowedLevels)
            assertTrue("${passage.id} titleZh blank", passage.titleZh.isNotBlank())
            assertTrue("${passage.id} titleEn blank", passage.titleEn.isNotBlank())
            assertTrue("${passage.id} summaryZh blank", passage.summaryZh.isNotBlank())
            assertTrue("${passage.id} retellPromptZh blank", passage.retellPromptZh.isNotBlank())
            assertTrue("${passage.id} needs >= 4 keyPhrases", passage.keyPhrases.size >= 4)
            passage.keyPhrases.forEach { kp ->
                assertTrue(kp.phrase.isNotBlank())
                assertTrue(kp.meaningZh.isNotBlank())
            }
            assertTrue("${passage.id} needs >= 5 sentences", passage.sentences.size >= 5)
            passage.sentences.forEachIndexed { idx, s ->
                assertEquals(idx, s.index)
                assertTrue(s.english.isNotBlank())
                assertTrue(s.chinese.isNotBlank())
            }
            val wc = passage.wordCount
            assertTrue(
                "Passage ${passage.id} word count $wc must be within 100..200",
                wc in 100..200
            )
        }
    }

    @Test
    fun `recommendDailyPassage is deterministic per day and cycles across consecutive days`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        DailyPassageCatalog.load(context)
        val passages = DailyPassageCatalog.passages
        val tz = TimeZone.getTimeZone("Asia/Shanghai")

        val day1Morning = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 22, 8, 0, 0)
        }.timeInMillis
        val day1Night = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 22, 23, 30, 0)
        }.timeInMillis

        val rec1a = recommendDailyPassage(passages, day1Morning, tz)
        val rec1b = recommendDailyPassage(passages, day1Night, tz)
        assertNotNull(rec1a)
        assertEquals(rec1a!!.id, rec1b!!.id)

        val pickedIds = (0 until passages.size).map { offset ->
            val millis = Calendar.getInstance(tz).apply {
                set(2026, Calendar.DECEMBER, 1, 12, 0, 0)
                add(Calendar.DAY_OF_YEAR, offset)
            }.timeInMillis
            recommendDailyPassage(passages, millis, tz)!!.id
        }.toSet()
        assertEquals(passages.size, pickedIds.size)
    }
}
