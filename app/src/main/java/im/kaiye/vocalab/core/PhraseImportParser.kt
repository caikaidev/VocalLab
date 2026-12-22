package im.kaiye.vocalab.core

import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

const val PHRASE_IMPORT_MAX_BYTES: Int = 2 * 1024 * 1024 // 2 MB

class PhraseImportTooLargeException : IllegalArgumentException(
    "文件超过 2MB 限制，请拆分后再导入"
)

fun normalizeEnglishTextKey(englishText: String): String =
    englishText.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

enum class PhraseImportSkipReason(val labelZh: String) {
    INVALID_ITEM("条目格式无效"),
    MISSING_REQUIRED_FIELD("缺少必填字段"),
    CHUNKS_MISMATCH("chunks 与英文原句不一致"),
    DUPLICATE_BUILTIN("英文重复（与内置语料重复）"),
    DUPLICATE_IMPORTED("英文重复（与已导入语料重复）"),
    DUPLICATE_IN_BATCH("英文重复（与本次导入前文重复）")
}

data class ImportedPhraseCandidate(
    val index: Int,
    val phrase: PracticePhrase,
    val renamedFromId: String? = null
)

data class SkippedImportItem(
    val index: Int,
    val titleOrPreview: String,
    val reason: PhraseImportSkipReason,
    val detailZh: String
)

sealed interface PhraseImportParseResult {
    data class Success(
        val candidates: List<ImportedPhraseCandidate>,
        val skipped: List<SkippedImportItem>
    ) : PhraseImportParseResult {
        val renamedCount: Int
            get() = candidates.count { it.renamedFromId != null }
    }

    data class Error(val messageZh: String) : PhraseImportParseResult
}

/**
 * Reads UTF-8 text from [inputStream] while enforcing [maxBytes] to prevent OOM
 * on oversized files even when ContentResolver does not report a reliable file size.
 */
fun readUtf8WithinLimit(
    inputStream: InputStream,
    maxBytes: Int = PHRASE_IMPORT_MAX_BYTES
): String {
    val buffer = ByteArray(8 * 1024)
    val output = ByteArrayOutputStream()
    var totalRead = 0
    while (true) {
        val read = inputStream.read(buffer)
        if (read <= 0) break
        totalRead += read
        if (totalRead > maxBytes) {
            throw PhraseImportTooLargeException()
        }
        output.write(buffer, 0, read)
    }
    return output.toByteArray().toString(Charsets.UTF_8)
}

/**
 * Pure parser & validator for T48 (Issue #69) corpus import JSON.
 *
 * Accepted top-level formats:
 * - JSON array: `[ { ... }, ... ]`
 * - JSON object: `{ "phrases": [ { ... }, ... ] }`
 *
 * Required fields: `englishText`, `chineseMeaning`, `titleZh` (all non-blank strings).
 * Optional fields: `id`, `level` (defaults to [PhraseLevel.IMPORTED]), `ipaUs`, `ipaUk`,
 * `focusHintZh`, `chunks` (when provided, must be a string array whose space-joined value
 * strictly equals trimmed `englishText`), `keyPhrases` (string array; blank entries are skipped).
 */
fun parsePhraseImportJson(
    rawJson: String,
    builtInPhrases: List<PracticePhrase>,
    existingImportedPhrases: List<PracticePhrase>
): PhraseImportParseResult {
    if (rawJson.toByteArray(Charsets.UTF_8).size > PHRASE_IMPORT_MAX_BYTES) {
        return PhraseImportParseResult.Error("内容超过 2MB 限制，请拆分后再导入")
    }

    val cleaned = rawJson.removePrefix("\uFEFF").trim()
    if (cleaned.isEmpty()) {
        return PhraseImportParseResult.Error("导入内容为空，请提供有效的 UTF-8 JSON")
    }

    val array: JSONArray = when {
        cleaned.startsWith("[") -> {
            runCatching { JSONArray(cleaned) }.getOrElse {
                return PhraseImportParseResult.Error("JSON 格式无效，请检查数组语法")
            }
        }
        cleaned.startsWith("{") -> {
            val root = runCatching { JSONObject(cleaned) }.getOrElse {
                return PhraseImportParseResult.Error("JSON 格式无效，请检查对象语法")
            }
            val phrasesValue = if (root.has("phrases") && !root.isNull("phrases")) {
                root.opt("phrases")
            } else {
                null
            }
            if (phrasesValue !is JSONArray) {
                return PhraseImportParseResult.Error("JSON 对象缺少有效的 phrases 数组字段")
            }
            phrasesValue
        }
        else -> {
            return PhraseImportParseResult.Error("不支持的格式：请提供 JSON 数组或 {\"phrases\":[...]} 对象")
        }
    }

    if (array.length() == 0) {
        return PhraseImportParseResult.Error("JSON 中未包含任何语料条目")
    }

    val builtInTextKeys = builtInPhrases.mapTo(HashSet(builtInPhrases.size)) {
        normalizeEnglishTextKey(it.englishText)
    }
    val existingImportedTextKeys = existingImportedPhrases.mapTo(HashSet(existingImportedPhrases.size)) {
        normalizeEnglishTextKey(it.englishText)
    }
    val batchTextKeys = HashSet<String>()

    val usedIds = HashSet<String>(builtInPhrases.size + existingImportedPhrases.size + array.length()).apply {
        builtInPhrases.forEach { add(it.id) }
        existingImportedPhrases.forEach { add(it.id) }
    }

    val candidates = ArrayList<ImportedPhraseCandidate>(array.length())
    val skipped = ArrayList<SkippedImportItem>()

    for (i in 0 until array.length()) {
        val displayIndex = i + 1
        val item = array.opt(i) as? JSONObject
        if (item == null) {
            skipped.add(
                SkippedImportItem(
                    index = displayIndex,
                    titleOrPreview = "第 $displayIndex 条",
                    reason = PhraseImportSkipReason.INVALID_ITEM,
                    detailZh = "条目不是有效的 JSON 对象"
                )
            )
            continue
        }

        val englishText = item.optCleanStringField("englishText")
        val chineseMeaning = item.optCleanStringField("chineseMeaning")
        val titleZh = item.optCleanStringField("titleZh")
        val previewLabel = titleZh.ifEmpty { englishText.ifEmpty { "第 $displayIndex 条" } }

        val missingFields = buildList {
            if (englishText.isEmpty()) add("englishText")
            if (chineseMeaning.isEmpty()) add("chineseMeaning")
            if (titleZh.isEmpty()) add("titleZh")
        }
        if (missingFields.isNotEmpty()) {
            skipped.add(
                SkippedImportItem(
                    index = displayIndex,
                    titleOrPreview = previewLabel,
                    reason = PhraseImportSkipReason.MISSING_REQUIRED_FIELD,
                    detailZh = "缺少必填字段：${missingFields.joinToString("、")}"
                )
            )
            continue
        }

        val textKey = normalizeEnglishTextKey(englishText)
        when {
            textKey in builtInTextKeys -> {
                skipped.add(
                    SkippedImportItem(
                        index = displayIndex,
                        titleOrPreview = previewLabel,
                        reason = PhraseImportSkipReason.DUPLICATE_BUILTIN,
                        detailZh = "英文重复（与内置语料重复）"
                    )
                )
                continue
            }
            textKey in existingImportedTextKeys -> {
                skipped.add(
                    SkippedImportItem(
                        index = displayIndex,
                        titleOrPreview = previewLabel,
                        reason = PhraseImportSkipReason.DUPLICATE_IMPORTED,
                        detailZh = "英文重复（与已导入语料重复）"
                    )
                )
                continue
            }
            textKey in batchTextKeys -> {
                skipped.add(
                    SkippedImportItem(
                        index = displayIndex,
                        titleOrPreview = previewLabel,
                        reason = PhraseImportSkipReason.DUPLICATE_IN_BATCH,
                        detailZh = "英文重复（与本次导入前文重复）"
                    )
                )
                continue
            }
        }

        val parsedChunks = parseAndValidateChunks(item, englishText)
        if (parsedChunks == null) {
            skipped.add(
                SkippedImportItem(
                    index = displayIndex,
                    titleOrPreview = previewLabel,
                    reason = PhraseImportSkipReason.CHUNKS_MISMATCH,
                    detailZh = "chunks 空格拼接与 englishText 不一致"
                )
            )
            continue
        }

        val rawLevel = item.optCleanStringField("level")
        val level = if (rawLevel.isEmpty()) {
            PhraseLevel.IMPORTED
        } else {
            PhraseLevel.entries.firstOrNull { it.name.equals(rawLevel, ignoreCase = true) }
                ?: PhraseLevel.IMPORTED
        }

        val keyPhrasesArray = item.optJSONArray("keyPhrases")
        val parsedKeyPhrases = buildList {
            if (keyPhrasesArray != null) {
                for (j in 0 until keyPhrasesArray.length()) {
                    val keyPhrase = keyPhrasesArray.optString(j).trim()
                    if (keyPhrase.isNotEmpty()) add(keyPhrase)
                }
            }
        }

        val rawId = item.optCleanStringField("id")
        val (resolvedId, renamedFromId) = resolveUniquePhraseId(rawId, englishText, usedIds)

        usedIds.add(resolvedId)
        batchTextKeys.add(textKey)

        candidates.add(
            ImportedPhraseCandidate(
                index = displayIndex,
                phrase = PracticePhrase(
                    id = resolvedId,
                    level = level,
                    titleZh = titleZh,
                    englishText = englishText,
                    chineseMeaning = chineseMeaning,
                    ipaUs = item.optCleanStringField("ipaUs"),
                    ipaUk = item.optCleanStringField("ipaUk"),
                    focusHintZh = item.optCleanStringField("focusHintZh"),
                    chunks = parsedChunks,
                    keyPhrases = parsedKeyPhrases
                ),
                renamedFromId = renamedFromId
            )
        )
    }

    return PhraseImportParseResult.Success(
        candidates = candidates,
        skipped = skipped
    )
}

private fun parseAndValidateChunks(item: JSONObject, englishText: String): List<String>? {
    if (!item.has("chunks") || item.isNull("chunks")) {
        return listOf(englishText)
    }
    val rawChunks = item.opt("chunks") as? JSONArray ?: return null
    if (rawChunks.length() == 0) return null
    val chunks = ArrayList<String>(rawChunks.length())
    for (j in 0 until rawChunks.length()) {
        val raw = rawChunks.opt(j) as? String ?: return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        chunks.add(trimmed)
    }
    return if (chunks.joinToString(" ") == englishText) chunks else null
}

private fun resolveUniquePhraseId(
    rawId: String,
    englishText: String,
    usedIds: Set<String>
): Pair<String, String?> {
    if (rawId.isEmpty()) {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalizeEnglishTextKey(englishText).toByteArray(Charsets.UTF_8))
        val hash = digest.take(5).joinToString("") { "%02x".format(it) }
        val baseId = "imported_$hash"
        if (baseId !in usedIds) {
            return baseId to null
        }
        var suffix = 2
        while ("${baseId}_$suffix" in usedIds) {
            suffix += 1
        }
        return "${baseId}_$suffix" to null
    }

    if (rawId !in usedIds) {
        return rawId to null
    }
    var suffix = 2
    while ("${rawId}_$suffix" in usedIds) {
        suffix += 1
    }
    return "${rawId}_$suffix" to rawId
}

internal fun JSONObject.optCleanStringField(key: String): String {
    if (!has(key) || isNull(key)) return ""
    val value = opt(key)
    return if (value is String) value.trim() else ""
}
