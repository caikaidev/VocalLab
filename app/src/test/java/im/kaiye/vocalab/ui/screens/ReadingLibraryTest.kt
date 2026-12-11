package im.kaiye.vocalab.ui.screens

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

@org.robolectric.annotation.Config(sdk = [36])
@RunWith(RobolectricTestRunner::class)
class ReadingLibraryTest {
    @get:Rule val compose = createComposeRule()
    private val raw = """{"format":"shiju-lesson-v1","title":"Sample","text":"A public sentence.","source_url":"https://example.org/a","lesson":{"speaking":[{"question":"What happened?","hint":"Think about the ending"}]}}"""
    private fun store() = ReadingStore(ApplicationProvider.getApplicationContext<Context>(), UUID.randomUUID().toString())

    @Test fun chooseMetaCancelAndRetryFromSavedReading() {
        val store = store()
        val item = store.save(raw)
        val wav = byteArrayOf(1, 2, 3)
        store.keepAudio(item.id, wav)
        var calls = 0
        compose.setContent { ReadingLibrary(store, { bytes, reading ->
            assertArrayEquals(wav, bytes)
            assertEquals(item.question, reading.question)
            if (++calls == 1) kotlinx.coroutines.awaitCancellation()
            "主旨清楚"
        }) {} }
        compose.onNodeWithText("Sample").performClick()
        compose.onNodeWithText("复述服务 · Gemini").performScrollTo().performClick()
        compose.onNodeWithText("Meta").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Meta Key")).performTextInput("synthetic-meta")
        compose.onNodeWithText("保存选择").performClick()
        compose.onNodeWithText("复述服务 · Meta").assertExists()
        compose.onNodeWithText("用当前录音获取反馈").performScrollTo().performClick()
        compose.onNodeWithText("取消等待，保留录音").performScrollTo().performClick()
        compose.onNodeWithText("用当前录音获取反馈").performScrollTo().performClick()
        compose.onNodeWithText("主旨清楚").assertExists()
        assertEquals("muse-ember-1.1", store.profile(store.selectedProvider()).model)
    }

    @Test fun chooseOpenAiFromSavedReadingWithoutSendingAudio() {
        val store = store()
        store.save(raw)
        compose.setContent { ReadingLibrary(store, { _, _ -> error("Unexpected model request") }) {} }
        compose.onNodeWithText("Sample").performClick()
        compose.onNodeWithText("复述服务 · Gemini").performScrollTo().performClick()
        compose.onNodeWithText("OpenAI").performClick()
        compose.onNode(hasSetTextAction() and hasText("OpenAI Key")).performTextInput("test-key")
        compose.onNodeWithText("保存选择").performClick()
        compose.onNodeWithText("复述服务 · OpenAI").assertExists()
        assertEquals(ReadingProvider.OPENAI, store.selectedProvider())
        assertEquals("test-key", store.profile(ReadingProvider.OPENAI).key)
    }

    @Test fun duplicateKeepsDraftAndSecondSourceIsDistinct() {
        val store = store()
        val reading = store.save(raw)
        val wav = byteArrayOf(1, 2, 3)
        store.keepAudio(reading.id, wav)
        store.keepFeedback(reading.id, wav, "意思清楚")
        assertEquals(reading.id, store.save(raw).id)
        store.save(raw.replace("example.org/a", "example.org/b"))
        assertEquals(2, store.list().size)
        assertEquals("意思清楚", store.feedback(reading.id, wav))
        assertEquals("", store.feedback(reading.id, byteArrayOf(4)))
    }

    @Test fun readOnlyCanReturnAndStartFromSameQuestion() {
        val store = store()
        store.save(raw)
        compose.setContent { ReadingLibrary(store, { _, _ -> error("Unexpected model request") }) {} }
        compose.onNodeWithText("Sample").performClick()
        compose.onNodeWithText("讲一遍 · 30–60 秒").assertExists()
        compose.onNodeWithText("Think about the ending").assertDoesNotExist()
        compose.onNodeWithText("返回材料库").performScrollTo().performClick()
        compose.onNodeWithText("Sample").performClick()
        compose.onNodeWithText("What happened?").assertExists()
        compose.onNodeWithText("用当前录音获取反馈").assertDoesNotExist()
    }

    @Test fun pasteReadAndRetrySameQuestion() {
        val store = store()
        val reading = store.save(raw)
        val wav = byteArrayOf(1, 2, 3)
        store.keepAudio(reading.id, wav)
        var calls = 0
        compose.setContent { ReadingLibrary(store, { audio, item ->
            assertArrayEquals(wav, audio)
            assertEquals("What happened?", item.question)
            calls++
            if (calls == 1) error("服务离线")
            "意思清楚"
        }) {} }
        compose.onNodeWithText("粘贴练习包").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("{}")
        compose.onNodeWithText("保存材料").performClick()
        compose.onNodeWithText("需要 shiju-lesson-v1 练习包").assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement(raw)
        compose.onNodeWithText("保存材料").performClick()
        compose.onNodeWithText("What happened?").assertExists()
        compose.onNodeWithText("Think about the ending").assertDoesNotExist()
        compose.onNodeWithText("看看提示 / 参考句").performScrollTo().performClick()
        compose.onNodeWithText("Think about the ending").assertExists()
        compose.onNodeWithText("用当前录音获取反馈").performScrollTo().performClick()
        compose.onNodeWithText("服务离线").assertExists()
        compose.onNodeWithText("返回材料库").performScrollTo().performClick()
        compose.onNodeWithText("Sample").performClick()
        compose.onNodeWithText("用当前录音获取反馈").performScrollTo().performClick()
        compose.onNodeWithText("意思清楚").assertExists()
        compose.onNodeWithText("同题再讲一次").assertExists()
        assertEquals(2, calls)
    }
}
