package im.kaiye.vocalab.data.audio

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun `playlist fingerprint is deterministic and detects content changes`() {
        val all = samplePhrases()
        val fp1 = earTrainingPlaylistFingerprint(all)
        val fp2 = earTrainingPlaylistFingerprint(all)
        assertEquals(fp1, fp2)
        assertEquals("", earTrainingPlaylistFingerprint(emptyList()))

        // Added phrase changes fingerprint
        val added = all + phrase("d3", PhraseLevel.DAILY, "Daily sentence three.")
        assertNotEquals(fp1, earTrainingPlaylistFingerprint(added))

        // Removed phrase changes fingerprint
        assertNotEquals(fp1, earTrainingPlaylistFingerprint(all.dropLast(1)))

        // Reordered phrases change fingerprint
        assertNotEquals(fp1, earTrainingPlaylistFingerprint(all.reversed()))
    }

    @Test
    fun `resolveEarTrainingCheckpoint restores valid sequential and shuffled checkpoints`() {
        val all = samplePhrases()
        val fp = earTrainingPlaylistFingerprint(all)

        val seqCheckpoint = EarTrainingCheckpoint(
            category = EarTrainingCategory.ALL,
            shuffleEnabled = false,
            currentIndex = 2,
            playlistFingerprint = fp,
            currentPhraseId = "i1"
        )
        val seqResult = resolveEarTrainingCheckpoint(seqCheckpoint, all)
        assertTrue(seqResult is CheckpointRestoreResult.Valid)
        val seqValid = seqResult as CheckpointRestoreResult.Valid
        assertEquals(EarTrainingCategory.ALL, seqValid.category)
        assertEquals(false, seqValid.shuffleEnabled)
        assertEquals(2, seqValid.currentIndex)
        assertEquals("i1", seqValid.playlist[seqValid.currentIndex].id)

        val shuffleCheckpoint = EarTrainingCheckpoint(
            category = EarTrainingCategory.ALL,
            shuffleEnabled = true,
            currentIndex = 3,
            playlistFingerprint = fp,
            currentPhraseId = "w1"
        )
        val shuffleResult = resolveEarTrainingCheckpoint(shuffleCheckpoint, all, random = Random(99))
        assertTrue(shuffleResult is CheckpointRestoreResult.Valid)
        val shuffleValid = shuffleResult as CheckpointRestoreResult.Valid
        assertEquals(true, shuffleValid.shuffleEnabled)
        assertEquals(3, shuffleValid.currentIndex)
        assertEquals("w1", shuffleValid.playlist[shuffleValid.currentIndex].id)
        assertEquals(all.map { it.id }.toSet(), shuffleValid.playlist.map { it.id }.toSet())
    }

    @Test
    fun `resolveEarTrainingCheckpoint invalidates on curriculum mismatch or out-of-bounds index`() {
        val all = samplePhrases()
        val fp = earTrainingPlaylistFingerprint(all)

        // Curriculum modified (phrase removed)
        val changedCurriculum = all.dropLast(1)
        val mismatch = EarTrainingCheckpoint(
            category = EarTrainingCategory.ALL,
            shuffleEnabled = false,
            currentIndex = 1,
            playlistFingerprint = fp,
            currentPhraseId = "w1"
        )
        assertEquals(CheckpointRestoreResult.Invalid, resolveEarTrainingCheckpoint(mismatch, changedCurriculum))

        // Out-of-bounds index
        val outOfBounds = EarTrainingCheckpoint(
            category = EarTrainingCategory.ALL,
            shuffleEnabled = false,
            currentIndex = 99,
            playlistFingerprint = fp,
            currentPhraseId = "w1"
        )
        assertEquals(CheckpointRestoreResult.Invalid, resolveEarTrainingCheckpoint(outOfBounds, all))

        // Mismatched phrase ID for sequential index
        val wrongPhraseId = EarTrainingCheckpoint(
            category = EarTrainingCategory.ALL,
            shuffleEnabled = false,
            currentIndex = 0,
            playlistFingerprint = fp,
            currentPhraseId = "w1"
        )
        assertEquals(CheckpointRestoreResult.Invalid, resolveEarTrainingCheckpoint(wrongPhraseId, all))
    }
}
