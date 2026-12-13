package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PhraseProgressTest {

    private val phrase1 = samplePhrase("p1", PhraseLevel.ANCHOR, "First catalog sentence.")
    private val phrase2 = samplePhrase("p2", PhraseLevel.ANCHOR, "Second catalog sentence.")
    private val phrase3 = samplePhrase("p3", PhraseLevel.WORK, "Third catalog sentence.")
    private val phrase4 = samplePhrase("p4", PhraseLevel.IELTS, "Fourth catalog sentence.")
    private val catalog = listOf(phrase1, phrase2, phrase3)

    @Test
    fun `empty sessions marks all unlearned and lands on first phrase`() {
        val progress = computePhraseProgressMap(catalog, emptyList())

        assertEquals(3, progress.size)
        catalog.forEach { phrase ->
            val p = progress.getValue(phrase.englishText)
            assertEquals(PhraseLearningState.UNLEARNED, p.state)
            assertNull(p.firstScore)
            assertNull(p.bestScore)
            assertEquals(0, p.attemptCount)
            assertNull(p.lastPracticedAt)
            assertNull(p.progressedAt)
            assertNull(p.masteredAt)
        }
        assertEquals(phrase1, pickContinueLearningPhrase(catalog, progress))
    }

    @Test
    fun `dialogue sessions and custom sentences are excluded from library progress`() {
        val sessions = listOf(
            session(
                mode = "DIALOGUE",
                targetText = phrase1.englishText,
                overall = 95,
                seconds = 100L
            ),
            session(
                mode = "ACCENT",
                targetText = "A completely custom sentence not in catalog.",
                overall = 72,
                seconds = 200L
            )
        )

        val progress = computePhraseProgressMap(catalog, sessions)

        assertFalse(progress.containsKey("A completely custom sentence not in catalog."))
        assertEquals(PhraseLearningState.UNLEARNED, progress.getValue(phrase1.englishText).state)
        assertEquals(phrase1, pickContinueLearningPhrase(catalog, progress))
    }

    @Test
    fun `practiced phrases track best score count and recency and block floor failures`() {
        val sessions = listOf(
            // High overall but accuracy < 60 -> blocked, stays PRACTICED
            session(
                targetText = phrase1.englishText,
                overall = 88,
                accuracy = 55,
                seconds = 100L
            ),
            session(
                targetText = phrase1.englishText,
                overall = 76,
                seconds = 300L
            ),
            session(
                targetText = phrase2.englishText,
                overall = 82,
                seconds = 200L
            )
        )

        val progress = computePhraseProgressMap(catalog, sessions)
        val p1 = progress.getValue(phrase1.englishText)
        val p2 = progress.getValue(phrase2.englishText)

        assertEquals(PhraseLearningState.PRACTICED, p1.state)
        assertEquals(88, p1.bestScore)
        assertEquals(2, p1.attemptCount)
        assertEquals(300_000L, p1.lastPracticedAt)

        assertEquals(PhraseLearningState.PRACTICED, p2.state)
        assertEquals(82, p2.bestScore)
        assertEquals(1, p2.attemptCount)
        assertEquals(200_000L, p2.lastPracticedAt)

        // Rule 1: most recently practiced unmastered phrase (phrase1 at t=300s)
        assertEquals(phrase1, pickContinueLearningPhrase(catalog, progress))
    }

    @Test
    fun `no practiced phrases lands on first unlearned in catalog order`() {
        val sessions = listOf(
            // phrase1 mastered via fast pass (>=85)
            session(targetText = phrase1.englishText, overall = 87, seconds = 100L),
            // phrase3 mastered via two consecutive >=80
            session(targetText = phrase3.englishText, overall = 80, seconds = 150L),
            session(targetText = phrase3.englishText, overall = 82, seconds = 200L)
        )

        val progress = computePhraseProgressMap(catalog, sessions)

        assertEquals(PhraseLearningState.MASTERED, progress.getValue(phrase1.englishText).state)
        assertEquals(PhraseLearningState.UNLEARNED, progress.getValue(phrase2.englishText).state)
        assertEquals(PhraseLearningState.MASTERED, progress.getValue(phrase3.englishText).state)

        // Rule 2: first unlearned phrase is phrase2
        assertEquals(phrase2, pickContinueLearningPhrase(catalog, progress))
    }

    @Test
    fun `all mastered lands on earliest mastered phrase`() {
        val sessions = listOf(
            // phrase2 mastered earliest at t=100s, even though re-practiced later at t=500s
            session(targetText = phrase2.englishText, overall = 90, seconds = 100L),
            session(targetText = phrase2.englishText, overall = 92, seconds = 500L),
            // phrase1 mastered via streak at t=300s
            session(targetText = phrase1.englishText, overall = 80, seconds = 200L),
            session(targetText = phrase1.englishText, overall = 81, seconds = 300L),
            // phrase3 mastered at t=400s
            session(targetText = phrase3.englishText, overall = 86, seconds = 400L)
        )

        val progress = computePhraseProgressMap(catalog, sessions)

        assertEquals(300_000L, progress.getValue(phrase1.englishText).masteredAt)
        assertEquals(100_000L, progress.getValue(phrase2.englishText).masteredAt)
        assertEquals(400_000L, progress.getValue(phrase3.englishText).masteredAt)

        // Rule 3: earliest mastered is phrase2
        assertEquals(phrase2, pickContinueLearningPhrase(catalog, progress))
    }

    @Test
    fun `grouping orders unlearned then practiced then mastered and hides empty groups`() {
        val sessions = listOf(
            session(targetText = phrase1.englishText, overall = 90, seconds = 100L),
            session(targetText = phrase2.englishText, overall = 74, seconds = 200L)
        )
        val progress = computePhraseProgressMap(catalog, sessions)

        val allThree = groupPhrasesByLearningState(catalog, progress)
        assertEquals(
            listOf(
                PhraseLearningState.UNLEARNED,
                PhraseLearningState.PRACTICED,
                PhraseLearningState.MASTERED
            ),
            allThree.map { it.state }
        )
        assertEquals(listOf(phrase3), allThree[0].phrases)
        assertEquals(listOf(phrase2), allThree[1].phrases)
        assertEquals(listOf(phrase1), allThree[2].phrases)

        // Subset with only UNLEARNED and MASTERED -> PRACTICED header omitted
        val withoutPracticed = groupPhrasesByLearningState(listOf(phrase1, phrase3), progress)
        assertEquals(
            listOf(PhraseLearningState.UNLEARNED, PhraseLearningState.MASTERED),
            withoutPracticed.map { it.state }
        )
    }

    @Test
    fun `progressed requires best minus first at least 10 and mastered takes precedence`() {
        val sessions = listOf(
            // phrase1: 60 -> 69 (+9) stays PRACTICED
            session(targetText = phrase1.englishText, overall = 60, seconds = 100L),
            session(targetText = phrase1.englishText, overall = 69, seconds = 200L),
            // phrase2: 60 -> 70 (+10) -> 65 becomes PROGRESSED (firstScore=60, bestScore=70)
            session(targetText = phrase2.englishText, overall = 60, seconds = 150L),
            session(targetText = phrase2.englishText, overall = 70, seconds = 250L),
            session(targetText = phrase2.englishText, overall = 65, seconds = 350L),
            // phrase3: 60 -> 88 (+28 and fast pass >=85) becomes MASTERED, not PROGRESSED
            session(targetText = phrase3.englishText, overall = 60, seconds = 120L),
            session(targetText = phrase3.englishText, overall = 88, seconds = 220L)
        )

        val progress = computePhraseProgressMap(catalog, sessions)
        val p1 = progress.getValue(phrase1.englishText)
        val p2 = progress.getValue(phrase2.englishText)
        val p3 = progress.getValue(phrase3.englishText)

        assertEquals(PhraseLearningState.PRACTICED, p1.state)
        assertEquals(60, p1.firstScore)
        assertEquals(69, p1.bestScore)
        assertNull(p1.progressedAt)

        assertEquals(PhraseLearningState.PROGRESSED, p2.state)
        assertEquals(60, p2.firstScore)
        assertEquals(70, p2.bestScore)
        assertEquals(250_000L, p2.progressedAt)

        assertEquals(PhraseLearningState.MASTERED, p3.state)
        assertEquals(60, p3.firstScore)
        assertEquals(88, p3.bestScore)
        assertNull(p3.progressedAt)
        assertEquals(220_000L, p3.masteredAt)
    }

    @Test
    fun `grouping orders unlearned practiced progressed then mastered`() {
        val fourPhrases = listOf(phrase1, phrase2, phrase3, phrase4)
        val sessions = listOf(
            // phrase1: MASTERED
            session(targetText = phrase1.englishText, overall = 88, seconds = 100L),
            // phrase2: PROGRESSED (62 -> 74)
            session(targetText = phrase2.englishText, overall = 62, seconds = 100L),
            session(targetText = phrase2.englishText, overall = 74, seconds = 200L),
            // phrase3: PRACTICED (68)
            session(targetText = phrase3.englishText, overall = 68, seconds = 150L)
            // phrase4: UNLEARNED
        )
        val progress = computePhraseProgressMap(fourPhrases, sessions)
        val groups = groupPhrasesByLearningState(fourPhrases, progress)

        assertEquals(
            listOf(
                PhraseLearningState.UNLEARNED,
                PhraseLearningState.PRACTICED,
                PhraseLearningState.PROGRESSED,
                PhraseLearningState.MASTERED
            ),
            groups.map { it.state }
        )
        assertEquals(listOf(phrase4), groups[0].phrases)
        assertEquals(listOf(phrase3), groups[1].phrases)
        assertEquals(listOf(phrase2), groups[2].phrases)
        assertEquals(listOf(phrase1), groups[3].phrases)
    }

    @Test
    fun `continue learning prefers unlearned over progressed and lands on earliest progressed before mastered`() {
        // Case 1: Only PROGRESSED and UNLEARNED -> lands on first UNLEARNED
        val withUnlearned = computePhraseProgressMap(
            catalog,
            listOf(
                session(targetText = phrase1.englishText, overall = 60, seconds = 100L),
                session(targetText = phrase1.englishText, overall = 75, seconds = 200L),
                session(targetText = phrase3.englishText, overall = 90, seconds = 150L)
            )
        )
        assertEquals(PhraseLearningState.PROGRESSED, withUnlearned.getValue(phrase1.englishText).state)
        assertEquals(PhraseLearningState.UNLEARNED, withUnlearned.getValue(phrase2.englishText).state)
        assertEquals(PhraseLearningState.MASTERED, withUnlearned.getValue(phrase3.englishText).state)
        assertEquals(phrase2, pickContinueLearningPhrase(catalog, withUnlearned))

        // Case 2: No PRACTICED and no UNLEARNED -> lands on earliest PROGRESSED (phrase2 at t=200s vs phrase1 at t=300s)
        val progressedAndMastered = computePhraseProgressMap(
            catalog,
            listOf(
                // phrase1 progressed at t=300s
                session(targetText = phrase1.englishText, overall = 58, seconds = 100L),
                session(targetText = phrase1.englishText, overall = 70, seconds = 300L),
                // phrase2 progressed earlier at t=200s, even though re-practiced at t=500s
                session(targetText = phrase2.englishText, overall = 60, seconds = 120L),
                session(targetText = phrase2.englishText, overall = 72, seconds = 200L),
                session(targetText = phrase2.englishText, overall = 74, seconds = 500L),
                // phrase3 mastered even earlier at t=50s (lower priority than PROGRESSED)
                session(targetText = phrase3.englishText, overall = 90, seconds = 50L)
            )
        )
        assertEquals(phrase2, pickContinueLearningPhrase(catalog, progressedAndMastered))

        // Case 3: PRACTICED (older) beats PROGRESSED (more recently practiced)
        val practicedAndProgressed = computePhraseProgressMap(
            catalog,
            listOf(
                // phrase1: PRACTICED at t=100s
                session(targetText = phrase1.englishText, overall = 68, seconds = 100L),
                // phrase2: PROGRESSED at t=300s (more recent, but already progressed)
                session(targetText = phrase2.englishText, overall = 60, seconds = 200L),
                session(targetText = phrase2.englishText, overall = 75, seconds = 300L),
                // phrase3: MASTERED at t=50s
                session(targetText = phrase3.englishText, overall = 90, seconds = 50L)
            )
        )
        assertEquals(PhraseLearningState.PRACTICED, practicedAndProgressed.getValue(phrase1.englishText).state)
        assertEquals(PhraseLearningState.PROGRESSED, practicedAndProgressed.getValue(phrase2.englishText).state)
        assertEquals(phrase1, pickContinueLearningPhrase(catalog, practicedAndProgressed))
    }

    @Test
    fun `daily phrases are included equally in progress computation and grouping`() {
        val dailyUnlearned = samplePhrase("daily_001", PhraseLevel.DAILY, "Daily unlearned sentence.")
        val dailyPracticed = samplePhrase("daily_002", PhraseLevel.DAILY, "Daily practiced sentence.")
        val dailyMastered = samplePhrase("daily_003", PhraseLevel.DAILY, "Daily mastered sentence.")
        val extendedCatalog = catalog + listOf(dailyUnlearned, dailyPracticed, dailyMastered)

        val sessions = listOf(
            session(targetText = dailyPracticed.englishText, overall = 74, seconds = 100L),
            session(targetText = dailyMastered.englishText, overall = 88, seconds = 200L)
        )

        val progress = computePhraseProgressMap(extendedCatalog, sessions)

        assertEquals(PhraseLearningState.UNLEARNED, progress.getValue(dailyUnlearned.englishText).state)
        assertEquals(PhraseLearningState.PRACTICED, progress.getValue(dailyPracticed.englishText).state)
        assertEquals(PhraseLearningState.MASTERED, progress.getValue(dailyMastered.englishText).state)

        val dailyGroups = groupPhrasesByLearningState(
            listOf(dailyUnlearned, dailyPracticed, dailyMastered),
            progress
        )
        assertEquals(
            listOf(
                PhraseLearningState.UNLEARNED,
                PhraseLearningState.PRACTICED,
                PhraseLearningState.MASTERED
            ),
            dailyGroups.map { it.state }
        )
        assertEquals(dailyPracticed, pickContinueLearningPhrase(extendedCatalog, progress))
    }

    @Test fun localShadowingCountsWithoutGrade() {
        val key = phrase1.englishText
        val local = session(targetText = key, overall = 0, seconds = 20)
            .copy(summaryFeedback = "【本地跟读 · 未评分】", transcript = "")
        assertFalse(local.isGeminiAccentSession())
        val first = computePhraseProgressMap(catalog, listOf(local)).getValue(key)
        assertEquals(1, first.attemptCount)
        assertNull(first.bestScore)
        assertEquals(PhraseLearningState.UNLEARNED, first.state)
        val graded = session(targetText = key, overall = 85, seconds = 10)
        val combined = computePhraseProgressMap(catalog, listOf(graded, local)).getValue(key)
        assertEquals(2, combined.attemptCount)
        assertEquals(85, combined.bestScore)
        assertEquals(computePhraseProgressMap(catalog, listOf(graded)).getValue(key).state, combined.state)
    }

    private fun samplePhrase(id: String, level: PhraseLevel, englishText: String) = PracticePhrase(
        id = id,
        level = level,
        titleZh = id,
        englishText = englishText,
        chineseMeaning = "",
        ipaUs = "",
        ipaUk = "",
        focusHintZh = ""
    )

    private fun session(
        mode: String = "ACCENT",
        targetText: String,
        overall: Int,
        accuracy: Int = overall,
        fluency: Int = overall,
        intonation: Int = overall,
        rhythm: Int = overall,
        seconds: Long
    ) = PracticeSession(
        mode = mode,
        targetText = targetText,
        overallScore = overall,
        accuracyScore = accuracy,
        fluencyScore = fluency,
        intonationScore = intonation,
        rhythmScore = rhythm,
        createdAt = Timestamp(seconds, 0)
    )
}
