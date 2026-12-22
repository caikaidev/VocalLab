package im.kaiye.vocalab.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import im.kaiye.vocalab.data.audio.CheckpointRestoreResult
import im.kaiye.vocalab.data.audio.EarTrainingCategory
import im.kaiye.vocalab.data.audio.EarTrainingCheckpoint
import im.kaiye.vocalab.data.audio.buildEarTrainingPlaylist
import im.kaiye.vocalab.data.audio.earTrainingPlaylistFingerprint
import im.kaiye.vocalab.data.audio.resolveEarTrainingCheckpoint
import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import im.kaiye.vocalab.ui.components.PhraseLearningState
import im.kaiye.vocalab.ui.components.computePhraseProgressMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImportedPhraseStoreTest {

    private fun sampleImported(
        id: String,
        englishText: String,
        level: PhraseLevel = PhraseLevel.IMPORTED,
        chunks: List<String> = listOf(englishText),
        keyPhrases: List<String> = emptyList()
    ) = PracticePhrase(
        id = id,
        level = level,
        titleZh = "标题_$id",
        englishText = englishText,
        chineseMeaning = "中文_$id",
        ipaUs = "/us_$id/",
        ipaUk = "/uk_$id/",
        focusHintZh = "提示_$id",
        chunks = chunks,
        keyPhrases = keyPhrases
    )

    @Test
    fun `serialization round-trip preserves all phrase fields and chunks`() {
        val original = listOf(
            sampleImported(
                id = "imp_1",
                englishText = "Keep the API surface minimal.",
                level = PhraseLevel.IMPORTED,
                chunks = listOf("Keep the API surface", "minimal."),
                keyPhrases = listOf("API surface · 接口面", "keep ... minimal · 保持……最小")
            ),
            sampleImported(
                id = "imp_2",
                englishText = "Let's review the edge cases.",
                level = PhraseLevel.WORK
            )
        )

        val json = serializeImportedPhrases(original)
        val restored = deserializeImportedPhrases(json)

        assertEquals(2, restored.size)
        assertEquals(original[0], restored[0])
        assertEquals(original[1], restored[1])
        // Key phrases round-trip through the SharedPreferences JSON format.
        assertEquals(
            listOf("API surface · 接口面", "keep ... minimal · 保持……最小"),
            restored[0].effectiveKeyPhrases
        )
        assertEquals(emptyList<String>(), restored[1].keyPhrases)
    }

    @Test
    fun `store add, deduplicate, reload, single delete, and clearAll persist reliably`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_imported_phrases_store", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val store = ImportedPhraseStore(prefs)
        assertTrue(store.phrases.value.isEmpty())

        val p1 = sampleImported("imp_a", "First imported sentence.")
        val p2 = sampleImported("imp_b", "Second imported sentence.")
        val dupText = sampleImported("imp_c", "  first imported sentence. ")

        assertEquals(2, store.addPhrases(listOf(p1, p2, dupText)))
        assertEquals(2, store.phrases.value.size)
        assertTrue(store.containsId("imp_a"))
        assertFalse(store.containsId("imp_c"))

        // Reload from prefs
        val reloaded = ImportedPhraseStore(prefs)
        assertEquals(2, reloaded.phrases.value.size)
        assertEquals("imp_a", reloaded.phrases.value[0].id)
        assertEquals("imp_b", reloaded.phrases.value[1].id)

        // Single delete
        assertFalse(reloaded.removePhrase("nonexistent"))
        assertTrue(reloaded.removePhrase("imp_a"))
        assertEquals(1, reloaded.phrases.value.size)
        assertEquals("imp_b", reloaded.phrases.value.first().id)

        // Clear all
        val cleared = reloaded.clearAll()
        assertEquals(1, cleared)
        assertTrue(reloaded.phrases.value.isEmpty())
        assertEquals(0, reloaded.clearAll())

        val reloadedAfterClear = ImportedPhraseStore(prefs)
        assertTrue(reloadedAfterClear.phrases.value.isEmpty())
    }

    @Test
    fun `merged phrases integrate with progress map, ear training IMPORTED category, and checkpoint fingerprint`() {
        val builtIn = listOf(
            PracticePhrase(
                id = "work_1",
                level = PhraseLevel.WORK,
                titleZh = "内置工作句",
                englishText = "Let's sync tomorrow.",
                chineseMeaning = "明天同步一下。",
                ipaUs = "",
                ipaUk = "",
                focusHintZh = ""
            )
        )
        val imported1 = sampleImported("imp_1", "This is an imported phrase.")
        val imported2 = sampleImported("imp_2", "Another imported phrase.")

        val merged1 = mergePhrases(builtIn, listOf(imported1))
        assertEquals(2, merged1.size)

        // Derived progress map includes imported phrase automatically by targetText
        val sessions = listOf(
            PracticeSession(
                id = "s1",
                mode = "ACCENT",
                targetText = imported1.englishText,
                overallScore = 88
            )
        )
        val progress = computePhraseProgressMap(merged1, sessions)
        assertEquals(PhraseLearningState.PRACTICED, progress[imported1.englishText]?.state)
        assertEquals(88, progress[imported1.englishText]?.bestScore)

        // Ear Training IMPORTED category filters only IMPORTED phrases
        val importedPlaylist = buildEarTrainingPlaylist(merged1, EarTrainingCategory.IMPORTED, shuffle = false)
        assertEquals(listOf(imported1), importedPlaylist)

        // T40 checkpoint fingerprint invalidates when IMPORTED playlist changes
        val checkpoint = EarTrainingCheckpoint(
            category = EarTrainingCategory.IMPORTED,
            shuffleEnabled = false,
            currentIndex = 0,
            playlistFingerprint = earTrainingPlaylistFingerprint(importedPlaylist),
            currentPhraseId = imported1.id
        )
        assertTrue(resolveEarTrainingCheckpoint(checkpoint, merged1) is CheckpointRestoreResult.Valid)

        val merged2 = mergePhrases(builtIn, listOf(imported1, imported2))
        assertTrue(resolveEarTrainingCheckpoint(checkpoint, merged2) is CheckpointRestoreResult.Invalid)
    }
}
