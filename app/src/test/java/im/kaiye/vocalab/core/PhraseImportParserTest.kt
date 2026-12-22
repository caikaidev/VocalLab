package im.kaiye.vocalab.core

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhraseImportParserTest {

    private val builtIn = listOf(
        PracticePhrase(
            id = "anchor_llm_apis",
            level = PhraseLevel.ANCHOR,
            titleZh = "内置锚点句",
            englishText = "Start by using APIs directly.",
            chineseMeaning = "先直接使用接口。",
            ipaUs = "",
            ipaUk = "",
            focusHintZh = ""
        )
    )

    private val existingImported = listOf(
        PracticePhrase(
            id = "imp_existing_1",
            level = PhraseLevel.IMPORTED,
            titleZh = "已导入句",
            englishText = "Let's align on the timeline.",
            chineseMeaning = "我们对齐一下时间线。",
            ipaUs = "",
            ipaUk = "",
            focusHintZh = ""
        )
    )

    @Test
    fun `parses top-level array and wrapped phrases object with optional defaults`() {
        val arrayJson = """
            [
              {
                "titleZh": "精简条目",
                "englishText": "Keep the feedback concrete.",
                "chineseMeaning": "让反馈保持具体。"
              }
            ]
        """.trimIndent()

        val arrayResult = parsePhraseImportJson(arrayJson, builtIn, existingImported)
        assertTrue(arrayResult is PhraseImportParseResult.Success)
        val arraySuccess = arrayResult as PhraseImportParseResult.Success
        assertEquals(1, arraySuccess.candidates.size)
        assertEquals(0, arraySuccess.skipped.size)

        val first = arraySuccess.candidates.first()
        assertNull(first.renamedFromId)
        assertTrue(first.phrase.id.startsWith("imported_"))
        assertEquals(PhraseLevel.IMPORTED, first.phrase.level)
        assertEquals("精简条目", first.phrase.titleZh)
        assertEquals("Keep the feedback concrete.", first.phrase.englishText)
        assertEquals("让反馈保持具体。", first.phrase.chineseMeaning)
        assertEquals("", first.phrase.ipaUs)
        assertEquals("", first.phrase.ipaUk)
        assertEquals("", first.phrase.focusHintZh)
        assertEquals(listOf("Keep the feedback concrete."), first.phrase.chunks)

        val wrappedJson = "\uFEFF" + """
            {
              "phrases": [
                {
                  "id": "custom_work_1",
                  "level": "WORK",
                  "titleZh": "完整条目",
                  "englishText": "Ship small changes every day.",
                  "chineseMeaning": "每天交付小改动。",
                  "ipaUs": "/ʃɪp smɔːl/",
                  "ipaUk": "/ʃɪp smɔːl/",
                  "focusHintZh": "注意 ship 短元音",
                  "chunks": ["Ship small changes", "every day."]
                }
              ]
            }
        """.trimIndent()

        val wrappedResult = parsePhraseImportJson(wrappedJson, builtIn, existingImported)
        assertTrue(wrappedResult is PhraseImportParseResult.Success)
        val wrappedSuccess = wrappedResult as PhraseImportParseResult.Success
        assertEquals(1, wrappedSuccess.candidates.size)
        val full = wrappedSuccess.candidates.first().phrase
        assertEquals("custom_work_1", full.id)
        assertEquals(PhraseLevel.WORK, full.level)
        assertEquals(listOf("Ship small changes", "every day."), full.chunks)
        assertEquals("/ʃɪp smɔːl/", full.ipaUs)
        assertEquals("注意 ship 短元音", full.focusHintZh)
    }

    @Test
    fun `validates chunks strictly against englishText and skips mismatched items only`() {
        val json = """
            [
              {
                "titleZh": "合法意群",
                "englishText": "We need a clear rollback plan.",
                "chineseMeaning": "我们需要清晰的回滚方案。",
                "chunks": ["We need", "a clear rollback plan."]
              },
              {
                "titleZh": "意群拼写不一致",
                "englishText": "We need a clear launch plan.",
                "chineseMeaning": "我们需要清晰的发布方案。",
                "chunks": ["We need", "a launch plan."]
              },
              {
                "titleZh": "空意群数组",
                "englishText": "Check the metrics before release.",
                "chineseMeaning": "发布前检查指标。",
                "chunks": []
              },
              {
                "titleZh": "非数组意群",
                "englishText": "Keep latency predictable.",
                "chineseMeaning": "保持延迟可预期。",
                "chunks": "Keep latency predictable."
              }
            ]
        """.trimIndent()

        val result = parsePhraseImportJson(json, builtIn, existingImported) as PhraseImportParseResult.Success
        assertEquals(1, result.candidates.size)
        assertEquals("合法意群", result.candidates.first().phrase.titleZh)
        assertEquals(3, result.skipped.size)
        assertTrue(result.skipped.all { it.reason == PhraseImportSkipReason.CHUNKS_MISMATCH })
    }

    @Test
    fun `deduplicates englishText against built-in, existing imported, and earlier batch items`() {
        val json = """
            [
              {
                "titleZh": "与内置重复",
                "englishText": "  start  by using APIs directly. ",
                "chineseMeaning": "内置重复"
              },
              {
                "titleZh": "与已导入重复",
                "englishText": "LET'S ALIGN ON THE TIMELINE.",
                "chineseMeaning": "已导入重复"
              },
              {
                "titleZh": "新句子一",
                "englishText": "Let's walk through the design doc.",
                "chineseMeaning": "我们过一下设计文档。"
              },
              {
                "titleZh": "同批重复",
                "englishText": "let's walk through the design doc.",
                "chineseMeaning": "同批重复"
              }
            ]
        """.trimIndent()

        val result = parsePhraseImportJson(json, builtIn, existingImported) as PhraseImportParseResult.Success
        assertEquals(1, result.candidates.size)
        assertEquals("新句子一", result.candidates.first().phrase.titleZh)
        assertEquals(3, result.skipped.size)
        assertEquals(PhraseImportSkipReason.DUPLICATE_BUILTIN, result.skipped[0].reason)
        assertEquals(PhraseImportSkipReason.DUPLICATE_IMPORTED, result.skipped[1].reason)
        assertEquals(PhraseImportSkipReason.DUPLICATE_IN_BATCH, result.skipped[2].reason)
    }

    @Test
    fun `auto-renames conflicting ids against built-in, existing imported, and batch items`() {
        val json = """
            [
              {
                "id": "anchor_llm_apis",
                "titleZh": "与内置ID冲突",
                "englishText": "First unique sentence.",
                "chineseMeaning": "第一句。"
              },
              {
                "id": "imp_existing_1",
                "titleZh": "与已导入ID冲突",
                "englishText": "Second unique sentence.",
                "chineseMeaning": "第二句。"
              },
              {
                "id": "anchor_llm_apis",
                "titleZh": "同批再次冲突",
                "englishText": "Third unique sentence.",
                "chineseMeaning": "第三句。"
              }
            ]
        """.trimIndent()

        val result = parsePhraseImportJson(json, builtIn, existingImported) as PhraseImportParseResult.Success
        assertEquals(3, result.candidates.size)
        assertEquals(3, result.renamedCount)

        assertEquals("anchor_llm_apis_2", result.candidates[0].phrase.id)
        assertEquals("anchor_llm_apis", result.candidates[0].renamedFromId)

        assertEquals("imp_existing_1_2", result.candidates[1].phrase.id)
        assertEquals("imp_existing_1", result.candidates[1].renamedFromId)

        assertEquals("anchor_llm_apis_3", result.candidates[2].phrase.id)
        assertEquals("anchor_llm_apis", result.candidates[2].renamedFromId)
    }

    @Test
    fun `skips missing required fields and malformed items without failing valid entries`() {
        val json = """
            [
              "not an object",
              {
                "titleZh": "缺英文",
                "chineseMeaning": "只有中文"
              },
              {
                "englishText": "Missing title and meaning."
              },
              {
                "titleZh": "正常句",
                "englishText": "Everything looks good to me.",
                "chineseMeaning": "我觉得一切都很好。"
              }
            ]
        """.trimIndent()

        val result = parsePhraseImportJson(json, builtIn, existingImported) as PhraseImportParseResult.Success
        assertEquals(1, result.candidates.size)
        assertEquals(3, result.skipped.size)
        assertEquals(PhraseImportSkipReason.INVALID_ITEM, result.skipped[0].reason)
        assertEquals(PhraseImportSkipReason.MISSING_REQUIRED_FIELD, result.skipped[1].reason)
        assertEquals(PhraseImportSkipReason.MISSING_REQUIRED_FIELD, result.skipped[2].reason)
        assertTrue(result.skipped[1].detailZh.contains("englishText"))
        assertTrue(result.skipped[2].detailZh.contains("chineseMeaning"))
        assertTrue(result.skipped[2].detailZh.contains("titleZh"))
    }

    @Test
    fun `rejects invalid JSON, empty arrays, and payloads exceeding 2MB limit`() {
        assertTrue(parsePhraseImportJson("not json at all", builtIn, existingImported) is PhraseImportParseResult.Error)
        assertTrue(parsePhraseImportJson("{}", builtIn, existingImported) is PhraseImportParseResult.Error)
        assertTrue(parsePhraseImportJson("[]", builtIn, existingImported) is PhraseImportParseResult.Error)
        assertTrue(parsePhraseImportJson("{\"phrases\":[]}", builtIn, existingImported) is PhraseImportParseResult.Error)

        val oversized = "a".repeat(PHRASE_IMPORT_MAX_BYTES + 1)
        val oversizedResult = parsePhraseImportJson(oversized, builtIn, existingImported)
        assertTrue(oversizedResult is PhraseImportParseResult.Error)
        assertTrue((oversizedResult as PhraseImportParseResult.Error).messageZh.contains("2MB"))

        val streamBytes = ByteArray(PHRASE_IMPORT_MAX_BYTES + 10) { 'x'.code.toByte() }
        var threwTooLarge = false
        try {
            readUtf8WithinLimit(ByteArrayInputStream(streamBytes), PHRASE_IMPORT_MAX_BYTES)
        } catch (_: PhraseImportTooLargeException) {
            threwTooLarge = true
        }
        assertTrue(threwTooLarge)
    }
    @Test
    fun `parses optional keyPhrases skipping blank entries and defaulting to empty list`() {
        val json = """
            [
              {
                "id": "with_key_phrases",
                "level": "WORK",
                "titleZh": "带关键词组",
                "englishText": "I'm running behind schedule.",
                "chineseMeaning": "我的进度落后了。",
                "keyPhrases": ["run behind schedule · 进度落后", "  ", "catch up · 赶上"]
              },
              {
                "id": "without_key_phrases",
                "level": "WORK",
                "titleZh": "不带关键词组",
                "englishText": "Let's keep it simple first.",
                "chineseMeaning": "我们先把事情做简单。"
              }
            ]
        """.trimIndent()

        val result = parsePhraseImportJson(json, builtIn, existingImported) as PhraseImportParseResult.Success
        assertEquals(2, result.candidates.size)
        assertEquals(0, result.skipped.size)
        assertEquals(
            listOf("run behind schedule · 进度落后", "catch up · 赶上"),
            result.candidates[0].phrase.effectiveKeyPhrases
        )
        assertEquals(emptyList<String>(), result.candidates[1].phrase.keyPhrases)
    }
}
