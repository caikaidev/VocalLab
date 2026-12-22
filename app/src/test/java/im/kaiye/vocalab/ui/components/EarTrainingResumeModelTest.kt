package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.audio.EarTrainingCategory
import im.kaiye.vocalab.data.audio.EarTrainingCheckpoint
import im.kaiye.vocalab.data.audio.EarTrainingPhase
import im.kaiye.vocalab.data.audio.EarTrainingPlaybackStatus
import im.kaiye.vocalab.data.audio.EarTrainingState
import im.kaiye.vocalab.data.audio.buildEarTrainingPlaylist
import im.kaiye.vocalab.data.audio.earTrainingPlaylistFingerprint
import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EarTrainingResumeModelTest {

    private fun samplePhrase(id: String, level: PhraseLevel) = PracticePhrase(
        id = id,
        level = level,
        titleZh = "标题 $id",
        englishText = "Sentence $id.",
        chineseMeaning = "中文 $id",
        ipaUs = "",
        ipaUk = "",
        focusHintZh = ""
    )

    private val allPhrases = listOf(
        samplePhrase("d1", PhraseLevel.DAILY),
        samplePhrase("d2", PhraseLevel.DAILY),
        samplePhrase("d3", PhraseLevel.DAILY),
        samplePhrase("w1", PhraseLevel.WORK),
        samplePhrase("w2", PhraseLevel.WORK)
    )

    private val dailyPhrases = buildEarTrainingPlaylist(allPhrases, EarTrainingCategory.DAILY, shuffle = false)
    private val workPhrases = buildEarTrainingPlaylist(allPhrases, EarTrainingCategory.WORK, shuffle = false)

    @Test
    fun `category display name formats ALL as 全部句集 and keeps specific category labels`() {
        assertEquals("全部句集", earTrainingCategoryDisplayName(EarTrainingCategory.ALL))
        assertEquals("每日锚点", earTrainingCategoryDisplayName(EarTrainingCategory.ANCHOR))
        assertEquals("工作表达", earTrainingCategoryDisplayName(EarTrainingCategory.WORK))
        assertEquals("雅思口语", earTrainingCategoryDisplayName(EarTrainingCategory.IELTS))
        assertEquals("日常用话", earTrainingCategoryDisplayName(EarTrainingCategory.DAILY))
        assertEquals("导入语料", earTrainingCategoryDisplayName(EarTrainingCategory.IMPORTED))
    }

    @Test
    fun `checkpoint progress computes display fraction and safely clamps edge values`() {
        assertEquals(0f, earTrainingCheckpointProgress(0, 0), 0.0001f)
        assertEquals(0f, earTrainingCheckpointProgress(-1, 5), 0.0001f)
        assertEquals(1f / 25f, earTrainingCheckpointProgress(0, 25), 0.0001f)
        assertEquals(8f / 25f, earTrainingCheckpointProgress(7, 25), 0.0001f)
        assertEquals(1f, earTrainingCheckpointProgress(24, 25), 0.0001f)
        assertEquals(1f, earTrainingCheckpointProgress(30, 25), 0.0001f)
    }

    @Test
    fun `resolveValidEarTrainingCheckpoint accepts valid sequential and shuffled checkpoints`() {
        val dailyFp = earTrainingPlaylistFingerprint(dailyPhrases)

        val seqCheckpoint = EarTrainingCheckpoint(
            category = EarTrainingCategory.DAILY,
            shuffleEnabled = false,
            currentIndex = 1,
            playlistFingerprint = dailyFp,
            currentPhraseId = "d2"
        )
        val seqSummary = resolveValidEarTrainingCheckpoint(seqCheckpoint, allPhrases)
        assertNotNull(seqSummary)
        assertEquals(EarTrainingCategory.DAILY, seqSummary!!.category)
        assertEquals("日常用话", seqSummary.categoryLabel)
        assertEquals(2, seqSummary.displayIndex)
        assertEquals(3, seqSummary.totalCount)
        assertEquals(2f / 3f, seqSummary.progressFraction, 0.0001f)
        assertFalse(seqSummary.shuffleEnabled)

        val seqNoPhraseId = seqCheckpoint.copy(currentPhraseId = null)
        assertNotNull(resolveValidEarTrainingCheckpoint(seqNoPhraseId, allPhrases))

        val shuffledCheckpoint = EarTrainingCheckpoint(
            category = EarTrainingCategory.DAILY,
            shuffleEnabled = true,
            currentIndex = 2,
            playlistFingerprint = dailyFp,
            currentPhraseId = "d1"
        )
        val shuffledSummary = resolveValidEarTrainingCheckpoint(shuffledCheckpoint, allPhrases)
        assertNotNull(shuffledSummary)
        assertTrue(shuffledSummary!!.shuffleEnabled)
        assertEquals(3, shuffledSummary.displayIndex)
        assertEquals(3, shuffledSummary.totalCount)
        assertEquals(1f, shuffledSummary.progressFraction, 0.0001f)
    }

    @Test
    fun `resolveValidEarTrainingCheckpoint rejects null blank stale out-of-bounds and mismatched checkpoints`() {
        val dailyFp = earTrainingPlaylistFingerprint(dailyPhrases)

        assertNull(resolveValidEarTrainingCheckpoint(null, allPhrases))
        assertNull(resolveValidEarTrainingCheckpoint(
            EarTrainingCheckpoint(EarTrainingCategory.DAILY, false, 0, "", "d1"),
            allPhrases
        ))
        assertNull(resolveValidEarTrainingCheckpoint(
            EarTrainingCheckpoint(EarTrainingCategory.DAILY, false, 0, dailyFp, "d1"),
            emptyList()
        ))
        // Empty category (no IELTS phrases in allPhrases)
        assertNull(resolveValidEarTrainingCheckpoint(
            EarTrainingCheckpoint(EarTrainingCategory.IELTS, false, 0, dailyFp, "d1"),
            allPhrases
        ))
        // Stale fingerprint after curriculum change
        assertNull(resolveValidEarTrainingCheckpoint(
            EarTrainingCheckpoint(EarTrainingCategory.DAILY, false, 1, dailyFp, "d2"),
            allPhrases.filterNot { it.id == "d3" }
        ))
        // Out of bounds index
        assertNull(resolveValidEarTrainingCheckpoint(
            EarTrainingCheckpoint(EarTrainingCategory.DAILY, false, -1, dailyFp, "d1"),
            allPhrases
        ))
        assertNull(resolveValidEarTrainingCheckpoint(
            EarTrainingCheckpoint(EarTrainingCategory.DAILY, false, 3, dailyFp, "d1"),
            allPhrases
        ))
        // Sequential phrase ID mismatch at index
        assertNull(resolveValidEarTrainingCheckpoint(
            EarTrainingCheckpoint(EarTrainingCategory.DAILY, false, 0, dailyFp, "d2"),
            allPhrases
        ))
        // Shuffled phrase ID missing from category
        assertNull(resolveValidEarTrainingCheckpoint(
            EarTrainingCheckpoint(EarTrainingCategory.DAILY, true, 0, dailyFp, "w1"),
            allPhrases
        ))
    }

    @Test
    fun `primaryControlState shows resume copy and progress for idle resumable checkpoint`() {
        val idleResumable = EarTrainingState(
            category = EarTrainingCategory.DAILY,
            shuffleEnabled = false,
            playlist = dailyPhrases,
            currentIndex = 1,
            status = EarTrainingPlaybackStatus.IDLE,
            hasResumableCheckpoint = true
        )

        val control = resolveEarTrainingPrimaryControlState(idleResumable, null, allPhrases)
        assertEquals(EarTrainingPrimaryAction.RESUME_CHECKPOINT, control.action)
        assertEquals("继续上次 · 日常用话 · 第 2/3 句", control.title)
        assertEquals("一键从上次断点开始播放", control.subtitle)
        assertEquals("续播", control.badgeText)
        assertEquals(2f / 3f, control.progressFraction, 0.0001f)
        assertTrue(control.showProgress)
        assertFalse(control.isPlaying)
        assertTrue(control.enabled)
        assertTrue(control.hasCheckpoint)
        assertFalse(control.needsCheckpointRestore)

        val shuffledControl = resolveEarTrainingPrimaryControlState(
            idleResumable.copy(shuffleEnabled = true),
            null,
            allPhrases
        )
        assertEquals("随机听单 · 一键从上次断点开始播放", shuffledControl.subtitle)
    }

    @Test
    fun `primaryControlState restores persisted checkpoint after stop and falls back when stale`() {
        val workFp = earTrainingPlaylistFingerprint(workPhrases)
        val persistedCheckpoint = EarTrainingCheckpoint(
            category = EarTrainingCategory.WORK,
            shuffleEnabled = false,
            currentIndex = 1,
            playlistFingerprint = workFp,
            currentPhraseId = "w2"
        )
        val postStopState = EarTrainingState(
            category = EarTrainingCategory.ALL,
            playlist = allPhrases,
            currentIndex = 0,
            status = EarTrainingPlaybackStatus.IDLE,
            hasResumableCheckpoint = false
        )

        val restored = resolveEarTrainingPrimaryControlState(postStopState, persistedCheckpoint, allPhrases)
        assertEquals(EarTrainingPrimaryAction.RESUME_CHECKPOINT, restored.action)
        assertEquals("继续上次 · 工作表达 · 第 2/2 句", restored.title)
        assertEquals("继续上次", restored.headline)
        assertEquals("工作表达 · 第 2/2 句", restored.detail)
        assertEquals(1f, restored.progressFraction, 0.0001f)
        assertTrue(restored.needsCheckpointRestore)
        assertTrue(restored.hasCheckpoint)

        val staleCheckpoint = persistedCheckpoint.copy(playlistFingerprint = "stale:fp")
        val fallback = resolveEarTrainingPrimaryControlState(postStopState, staleCheckpoint, allPhrases)
        assertEquals(EarTrainingPrimaryAction.START_PLAYING, fallback.action)
        assertEquals("开始磨耳朵 · 全部句集 · 共 5 句", fallback.title)
        assertFalse(fallback.showProgress)
        assertFalse(fallback.hasCheckpoint)
        assertFalse(fallback.needsCheckpointRestore)
    }

    @Test
    fun `primaryControlState switches to pause and resume semantics in sync with playback state`() {
        val playingSlow = EarTrainingState(
            category = EarTrainingCategory.DAILY,
            playlist = dailyPhrases,
            currentIndex = 1,
            status = EarTrainingPlaybackStatus.PLAYING,
            phase = EarTrainingPhase.SLOW_PASS
        )
        val pauseControl = resolveEarTrainingPrimaryControlState(playingSlow, null, allPhrases)
        assertEquals(EarTrainingPrimaryAction.PAUSE, pauseControl.action)
        assertEquals("暂停播放 · 日常用话 · 第 2/3 句", pauseControl.title)
        assertEquals("暂停播放", pauseControl.headline)
        assertEquals("日常用话 · 第 2/3 句", pauseControl.detail)
        assertEquals("慢速 0.8x · 第 1 遍 · 点击暂停", pauseControl.subtitle)
        assertEquals("播放中", pauseControl.badgeText)
        assertTrue(pauseControl.isPlaying)
        assertTrue(pauseControl.enabled)
        assertTrue(pauseControl.showProgress)

        val loadingControl = resolveEarTrainingPrimaryControlState(
            playingSlow.copy(phase = EarTrainingPhase.LOADING_TTS),
            null,
            allPhrases
        )
        assertEquals("加载中", loadingControl.badgeText)
        assertEquals("正在加载语音… · 点击暂停", loadingControl.subtitle)

        val followPauseControl = resolveEarTrainingPrimaryControlState(
            playingSlow.copy(phase = EarTrainingPhase.FOLLOW_PAUSE),
            null,
            allPhrases
        )
        assertEquals("跟读停顿", followPauseControl.badgeText)
        assertEquals("跟读停顿（3 秒） · 点击暂停", followPauseControl.subtitle)

        val pausedControl = resolveEarTrainingPrimaryControlState(
            playingSlow.copy(status = EarTrainingPlaybackStatus.PAUSED, phase = EarTrainingPhase.IDLE),
            null,
            allPhrases
        )
        assertEquals(EarTrainingPrimaryAction.RESUME_PAUSED, pausedControl.action)
        assertEquals("继续播放 · 日常用话 · 第 2/3 句", pausedControl.title)
        assertEquals("已暂停 · 点击继续当前句", pausedControl.subtitle)
        assertEquals("已暂停", pausedControl.badgeText)
        assertFalse(pausedControl.isPlaying)
        assertTrue(pausedControl.enabled)
    }

    @Test
    fun `primaryControlState handles completed round and empty playlist gracefully`() {
        val completed = EarTrainingState(
            category = EarTrainingCategory.WORK,
            playlist = workPhrases,
            currentIndex = 1,
            status = EarTrainingPlaybackStatus.COMPLETED
        )
        val completedControl = resolveEarTrainingPrimaryControlState(completed, null, allPhrases)
        assertEquals(EarTrainingPrimaryAction.START_PLAYING, completedControl.action)
        assertEquals("开始磨耳朵 · 工作表达 · 共 2 句", completedControl.title)
        assertEquals("本轮已完成 · 点击重新开始", completedControl.subtitle)
        assertEquals("再来一轮", completedControl.badgeText)
        assertTrue(completedControl.enabled)
        assertFalse(completedControl.hasCheckpoint)

        val empty = EarTrainingState(
            category = EarTrainingCategory.IMPORTED,
            playlist = emptyList(),
            currentIndex = 0,
            status = EarTrainingPlaybackStatus.IDLE
        )
        val emptyControl = resolveEarTrainingPrimaryControlState(empty, null, allPhrases)
        assertEquals(EarTrainingPrimaryAction.START_PLAYING, emptyControl.action)
        assertEquals("开始磨耳朵", emptyControl.title)
        assertEquals("开始磨耳朵", emptyControl.headline)
        assertNull(emptyControl.detail)
        assertEquals("当前分类暂无可播放句子", emptyControl.subtitle)
        assertNull(emptyControl.badgeText)
        assertFalse(emptyControl.enabled)
    }

    @Test
    fun `quickResumeEntryState hides without checkpoint and formats active or resumable states`() {
        val freshIdle = EarTrainingState(
            category = EarTrainingCategory.ALL,
            playlist = allPhrases,
            currentIndex = 0,
            status = EarTrainingPlaybackStatus.IDLE,
            hasResumableCheckpoint = false
        )
        val hidden = resolveEarTrainingQuickResumeEntryState(freshIdle, null, allPhrases)
        assertFalse(hidden.visible)
        assertEquals("", hidden.label)
        assertFalse(hidden.autoStartOnOpen)

        val completed = freshIdle.copy(status = EarTrainingPlaybackStatus.COMPLETED)
        assertFalse(resolveEarTrainingQuickResumeEntryState(completed, null, allPhrases).visible)

        val resumable = EarTrainingState(
            category = EarTrainingCategory.DAILY,
            playlist = dailyPhrases,
            currentIndex = 1,
            status = EarTrainingPlaybackStatus.IDLE,
            hasResumableCheckpoint = true
        )
        val resumableEntry = resolveEarTrainingQuickResumeEntryState(resumable, null, allPhrases)
        assertTrue(resumableEntry.visible)
        assertEquals("磨耳朵 · 继续上次 · 日常用话 · 第 2/3 句", resumableEntry.label)
        assertFalse(resumableEntry.isPlaying)
        assertTrue(resumableEntry.autoStartOnOpen)

        val workFp = earTrainingPlaylistFingerprint(workPhrases)
        val postStopCheckpoint = EarTrainingCheckpoint(
            category = EarTrainingCategory.WORK,
            shuffleEnabled = false,
            currentIndex = 1,
            playlistFingerprint = workFp,
            currentPhraseId = "w2"
        )
        val postStopEntry = resolveEarTrainingQuickResumeEntryState(freshIdle, postStopCheckpoint, allPhrases)
        assertTrue(postStopEntry.visible)
        assertEquals("磨耳朵 · 继续上次 · 工作表达 · 第 2/2 句", postStopEntry.label)
        assertTrue(postStopEntry.autoStartOnOpen)

        val pausedEntry = resolveEarTrainingQuickResumeEntryState(
            resumable.copy(status = EarTrainingPlaybackStatus.PAUSED, hasResumableCheckpoint = false),
            null,
            allPhrases
        )
        assertTrue(pausedEntry.visible)
        assertEquals("磨耳朵 · 继续上次 · 日常用话 · 第 2/3 句", pausedEntry.label)
        assertFalse(pausedEntry.isPlaying)
        assertTrue(pausedEntry.autoStartOnOpen)

        val playingEntry = resolveEarTrainingQuickResumeEntryState(
            resumable.copy(status = EarTrainingPlaybackStatus.PLAYING, hasResumableCheckpoint = false),
            null,
            allPhrases
        )
        assertTrue(playingEntry.visible)
        assertEquals("磨耳朵 · 播放中 · 日常用话 · 第 2/3 句", playingEntry.label)
        assertTrue(playingEntry.isPlaying)
        assertFalse(playingEntry.autoStartOnOpen)
    }

    @Test
    fun `explicit playback commands never accidentally pause when async play or resume arrives while playing`() {
        var state = EarTrainingState(
            category = EarTrainingCategory.DAILY,
            playlist = dailyPhrases,
            currentIndex = 1,
            status = EarTrainingPlaybackStatus.PLAYING
        )
        var startCalls = 0
        var pauseCalls = 0
        var restoreCalls = 0

        // Async permission callback dispatching RESUME or PLAY while already playing must NOT pause
        executeEarTrainingPlaybackCommand(
            command = EarTrainingPlaybackCommand.RESUME,
            currentState = { state },
            ensurePlaylistLoaded = {},
            restoreCheckpointIfIdle = { restoreCalls += 1 },
            startPlayback = { startCalls += 1 },
            pausePlayback = { pauseCalls += 1 }
        )
        executeEarTrainingPlaybackCommand(
            command = EarTrainingPlaybackCommand.PLAY,
            currentState = { state },
            ensurePlaylistLoaded = {},
            restoreCheckpointIfIdle = { restoreCalls += 1 },
            startPlayback = { startCalls += 1 },
            pausePlayback = { pauseCalls += 1 }
        )
        assertEquals(0, startCalls)
        assertEquals(0, pauseCalls)
        assertEquals(0, restoreCalls)

        // Explicit PAUSE pauses playback and never starts
        executeEarTrainingPlaybackCommand(
            command = EarTrainingPlaybackCommand.PAUSE,
            currentState = { state },
            ensurePlaylistLoaded = {},
            restoreCheckpointIfIdle = { restoreCalls += 1 },
            startPlayback = { startCalls += 1 },
            pausePlayback = {
                pauseCalls += 1
                state = state.copy(status = EarTrainingPlaybackStatus.PAUSED)
            }
        )
        assertEquals(1, pauseCalls)
        assertEquals(0, startCalls)
        assertEquals(EarTrainingPlaybackStatus.PAUSED, state.status)

        // Explicit RESUME when idle at index 0 restores checkpoint before starting playback
        state = EarTrainingState(
            category = EarTrainingCategory.ALL,
            playlist = allPhrases,
            currentIndex = 0,
            status = EarTrainingPlaybackStatus.IDLE,
            hasResumableCheckpoint = false
        )
        executeEarTrainingPlaybackCommand(
            command = EarTrainingPlaybackCommand.RESUME,
            currentState = { state },
            ensurePlaylistLoaded = {},
            restoreCheckpointIfIdle = {
                restoreCalls += 1
                state = state.copy(currentIndex = 2, hasResumableCheckpoint = true)
            },
            startPlayback = {
                startCalls += 1
                state = state.copy(status = EarTrainingPlaybackStatus.PLAYING)
            },
            pausePlayback = { pauseCalls += 1 }
        )
        assertEquals(1, restoreCalls)
        assertEquals(1, startCalls)
        assertEquals(1, pauseCalls)
        assertEquals(EarTrainingPlaybackStatus.PLAYING, state.status)
        assertEquals(2, state.currentIndex)

        // Primary action mapping stays explicit for all actions
        assertEquals(EarTrainingPlaybackCommand.PAUSE, resolveEarTrainingCommandForPrimaryAction(EarTrainingPrimaryAction.PAUSE))
        assertEquals(EarTrainingPlaybackCommand.RESUME, resolveEarTrainingCommandForPrimaryAction(EarTrainingPrimaryAction.RESUME_CHECKPOINT))
        assertEquals(EarTrainingPlaybackCommand.RESUME, resolveEarTrainingCommandForPrimaryAction(EarTrainingPrimaryAction.RESUME_PAUSED))
        assertEquals(EarTrainingPlaybackCommand.PLAY, resolveEarTrainingCommandForPrimaryAction(EarTrainingPrimaryAction.START_PLAYING))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `observeEarTrainingQuickResumeEntry ignores phase and banner updates and emits only on status category or progress changes`() =
        runTest(UnconfinedTestDispatcher()) {
            val initial = EarTrainingState(
                category = EarTrainingCategory.DAILY,
                playlist = dailyPhrases,
                currentIndex = 0,
                status = EarTrainingPlaybackStatus.PLAYING,
                phase = EarTrainingPhase.LOADING_TTS
            )
            val stateFlow = MutableStateFlow(initial)
            val checkpointFlow = MutableStateFlow<EarTrainingCheckpoint?>(null)
            val phrasesFlow = MutableStateFlow(allPhrases)
            val emissions = mutableListOf<EarTrainingQuickResumeEntryState>()

            val job = launch {
                observeEarTrainingQuickResumeEntry(stateFlow, checkpointFlow, phrasesFlow)
                    .collect { emissions.add(it) }
            }

            assertEquals(1, emissions.size)
            assertEquals("磨耳朵 · 播放中 · 日常用话 · 第 1/3 句", emissions.last().label)

            // High-frequency phase, skip message, banner, and shuffle updates must NOT re-emit
            stateFlow.value = stateFlow.value.copy(phase = EarTrainingPhase.SLOW_PASS)
            stateFlow.value = stateFlow.value.copy(phase = EarTrainingPhase.FOLLOW_PAUSE)
            stateFlow.value = stateFlow.value.copy(phase = EarTrainingPhase.NORMAL_PASS_1)
            stateFlow.value = stateFlow.value.copy(phase = EarTrainingPhase.NORMAL_PASS_2)
            stateFlow.value = stateFlow.value.copy(skippedCount = 1, lastSkipMessage = "已跳过 1 句")
            stateFlow.value = stateFlow.value.copy(shuffleEnabled = true, statusMessage = "提示")
            assertEquals(1, emissions.size)

            // Progress change (next sentence) DOES emit
            stateFlow.value = stateFlow.value.copy(currentIndex = 1)
            assertEquals(2, emissions.size)
            assertEquals("磨耳朵 · 播放中 · 日常用话 · 第 2/3 句", emissions.last().label)

            // Playback status change (PLAYING -> PAUSED) DOES emit
            stateFlow.value = stateFlow.value.copy(status = EarTrainingPlaybackStatus.PAUSED)
            assertEquals(3, emissions.size)
            assertEquals("磨耳朵 · 继续上次 · 日常用话 · 第 2/3 句", emissions.last().label)

            // Category (句集) change DOES emit
            stateFlow.value = stateFlow.value.copy(
                category = EarTrainingCategory.WORK,
                playlist = workPhrases,
                currentIndex = 0
            )
            assertEquals(4, emissions.size)
            assertEquals("磨耳朵 · 继续上次 · 工作表达 · 第 1/2 句", emissions.last().label)

            job.cancel()
        }
}
