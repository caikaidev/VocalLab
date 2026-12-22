package im.kaiye.vocalab.ui.screens

import im.kaiye.vocalab.data.audio.EarTrainingPhase
import im.kaiye.vocalab.data.audio.EarTrainingPlaybackStatus
import im.kaiye.vocalab.data.audio.EarTrainingPreloadState
import im.kaiye.vocalab.data.audio.EarTrainingPreloadStatus
import im.kaiye.vocalab.data.audio.EarTrainingState
import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EarTrainingPlayerBarTest {

    private val samplePhrases = listOf(
        PracticePhrase(
            id = "p1",
            level = PhraseLevel.WORK,
            titleZh = "礼貌插话",
            englishText = "Sorry to jump in, could we align on the timeline first?",
            chineseMeaning = "抱歉插一句，我们能先对齐一下时间线吗？",
            ipaUs = "",
            ipaUk = "",
            focusHintZh = ""
        ),
        PracticePhrase(
            id = "p2",
            level = PhraseLevel.DAILY,
            titleZh = "",
            englishText = "I'll grab a coffee on my way back to the office.",
            chineseMeaning = "我回办公室的路上顺便买杯咖啡。",
            ipaUs = "",
            ipaUk = "",
            focusHintZh = ""
        ),
        PracticePhrase(
            id = "p3",
            level = PhraseLevel.IELTS,
            titleZh = "表达观点",
            englishText = "From my perspective, consistent daily practice matters more than cramming.",
            chineseMeaning = "在我看来，每天坚持练习比临时抱佛脚更重要。",
            ipaUs = "",
            ipaUk = "",
            focusHintZh = ""
        )
    )

    @Test
    fun playlistProgress_handlesEmptyAndIndexedStates() {
        assertEquals(0f, earTrainingPlaylistProgress(EarTrainingState()), 0.0001f)
        assertEquals(
            1f / 3f,
            earTrainingPlaylistProgress(EarTrainingState(playlist = samplePhrases, currentIndex = 0)),
            0.0001f
        )
        assertEquals(
            2f / 3f,
            earTrainingPlaylistProgress(EarTrainingState(playlist = samplePhrases, currentIndex = 1)),
            0.0001f
        )
        assertEquals(
            1f,
            earTrainingPlaylistProgress(EarTrainingState(playlist = samplePhrases, currentIndex = 2)),
            0.0001f
        )
    }

    @Test
    fun playerBarTitle_usesPhraseTitleWithLevelAndEmptyFallbacks() {
        assertEquals(
            "礼貌插话",
            earTrainingPlayerBarTitle(EarTrainingState(playlist = samplePhrases, currentIndex = 0))
        )
        assertEquals(
            "日常用话",
            earTrainingPlayerBarTitle(EarTrainingState(playlist = samplePhrases, currentIndex = 1))
        )
        assertEquals(
            "暂无可播放句子",
            earTrainingPlayerBarTitle(EarTrainingState())
        )
    }

    @Test
    fun playerBarStatusText_coversAllPlaybackAndPhaseStates() {
        assertEquals(
            "准备就绪",
            earTrainingPlayerBarStatusText(
                EarTrainingState(status = EarTrainingPlaybackStatus.IDLE, phase = EarTrainingPhase.IDLE)
            )
        )
        assertEquals(
            "已暂停",
            earTrainingPlayerBarStatusText(
                EarTrainingState(status = EarTrainingPlaybackStatus.PAUSED, phase = EarTrainingPhase.IDLE)
            )
        )
        assertEquals(
            "加载中",
            earTrainingPlayerBarStatusText(
                EarTrainingState(status = EarTrainingPlaybackStatus.PLAYING, phase = EarTrainingPhase.LOADING_TTS)
            )
        )
        assertEquals(
            "播放中",
            earTrainingPlayerBarStatusText(
                EarTrainingState(status = EarTrainingPlaybackStatus.PLAYING, phase = EarTrainingPhase.SLOW_PASS)
            )
        )
        assertEquals(
            "跟读停顿",
            earTrainingPlayerBarStatusText(
                EarTrainingState(status = EarTrainingPlaybackStatus.PLAYING, phase = EarTrainingPhase.FOLLOW_PAUSE)
            )
        )
        assertEquals(
            "播放中",
            earTrainingPlayerBarStatusText(
                EarTrainingState(status = EarTrainingPlaybackStatus.PLAYING, phase = EarTrainingPhase.NORMAL_PASS_1)
            )
        )
        assertEquals(
            "播放中",
            earTrainingPlayerBarStatusText(
                EarTrainingState(status = EarTrainingPlaybackStatus.PLAYING, phase = EarTrainingPhase.NORMAL_PASS_2)
            )
        )
        assertEquals(
            "已完成",
            earTrainingPlayerBarStatusText(
                EarTrainingState(status = EarTrainingPlaybackStatus.COMPLETED, phase = EarTrainingPhase.IDLE)
            )
        )
        assertEquals(
            "待续播",
            earTrainingPlayerBarStatusText(
                EarTrainingState(
                    playlist = samplePhrases,
                    currentIndex = 1,
                    status = EarTrainingPlaybackStatus.IDLE,
                    phase = EarTrainingPhase.IDLE,
                    hasResumableCheckpoint = true
                )
            )
        )
    }

    @Test
    fun miniPlayer_joinsBottomBarOnlyWhilePlayingOrPaused() {
        val shown = EarTrainingPlaybackStatus.entries.filter {
            earTrainingShowsMiniPlayer(EarTrainingState(playlist = samplePhrases, status = it))
        }
        assertEquals(listOf(EarTrainingPlaybackStatus.PLAYING, EarTrainingPlaybackStatus.PAUSED).sorted(), shown.sorted())
    }

    @Test
    fun resumePromptText_showsOnlyForIdleResumableCheckpoint() {
        val resumable = EarTrainingState(
            playlist = samplePhrases,
            currentIndex = 1,
            status = EarTrainingPlaybackStatus.IDLE,
            hasResumableCheckpoint = true
        )
        assertEquals("继续上次：第 2/3 句", earTrainingResumePromptText(resumable))

        // Normal IDLE without checkpoint -> null
        assertNull(
            earTrainingResumePromptText(
                resumable.copy(hasResumableCheckpoint = false)
            )
        )

        // Playing / Paused / Completed -> null
        assertNull(
            earTrainingResumePromptText(
                resumable.copy(status = EarTrainingPlaybackStatus.PLAYING)
            )
        )
        assertNull(
            earTrainingResumePromptText(
                resumable.copy(status = EarTrainingPlaybackStatus.PAUSED)
            )
        )
        assertNull(
            earTrainingResumePromptText(
                resumable.copy(status = EarTrainingPlaybackStatus.COMPLETED)
            )
        )

        // Empty playlist -> null
        assertNull(
            earTrainingResumePromptText(
                resumable.copy(playlist = emptyList())
            )
        )
    }

    @Test
    fun preloadActionLabelAndProgressText_reflectIdleDownloadingFailedAndDoneStates() {
        val idle = EarTrainingPreloadState(totalCount = 5, cachedCount = 0)
        assertEquals("预下载本单", earTrainingPreloadActionLabel(idle))
        assertEquals("已完成 0/5", earTrainingPreloadProgressText(idle))

        val failed = EarTrainingPreloadState(
            totalCount = 5,
            cachedCount = 3,
            failedPhraseIds = listOf("p4", "p5"),
            status = EarTrainingPreloadStatus.PARTIAL_FAILED
        )
        assertEquals("重试失败", earTrainingPreloadActionLabel(failed))
        assertEquals("已完成 3/5 · 失败 2 句", earTrainingPreloadProgressText(failed))

        val completed = EarTrainingPreloadState(
            totalCount = 5,
            cachedCount = 5,
            status = EarTrainingPreloadStatus.COMPLETED
        )
        assertEquals("已下载", earTrainingPreloadActionLabel(completed))
        assertEquals("已完成 5/5", earTrainingPreloadProgressText(completed))
    }

    @Test
    fun edgeFadeAlpha_staysZeroAtRestAndProgressivelyReachesFullStrength() {
        assertEquals(0f, earTrainingEdgeFadeAlpha(distancePx = 0, fadePx = 40f), 0.0001f)
        assertEquals(0f, earTrainingEdgeFadeAlpha(distancePx = -5, fadePx = 40f), 0.0001f)
        assertEquals(0f, earTrainingEdgeFadeAlpha(distancePx = 10, fadePx = 0f), 0.0001f)
        assertEquals(0.5f, earTrainingEdgeFadeAlpha(distancePx = 20, fadePx = 40f), 0.0001f)
        assertEquals(1f, earTrainingEdgeFadeAlpha(distancePx = 40, fadePx = 40f), 0.0001f)
        assertEquals(1f, earTrainingEdgeFadeAlpha(distancePx = 120, fadePx = 40f), 0.0001f)
    }
}
