package com.example.ui.screens

import com.example.data.audio.EarTrainingPhase
import com.example.data.audio.EarTrainingPlaybackStatus
import com.example.data.audio.EarTrainingState
import com.example.data.model.PhraseLevel
import com.example.data.model.PracticePhrase
import org.junit.Assert.assertEquals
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
    fun playerBarTitle_formatsCategoryAndTitleAndFallbacks() {
        assertEquals(
            "工作表达 · 礼貌插话",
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
    }
}
