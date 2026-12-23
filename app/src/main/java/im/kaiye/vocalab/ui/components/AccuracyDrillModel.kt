package im.kaiye.vocalab.ui.components

import im.kaiye.vocalab.data.model.PracticePhrase
import im.kaiye.vocalab.data.model.PracticeSession
import im.kaiye.vocalab.data.model.PronunciationReport
import im.kaiye.vocalab.data.model.ScoringMode
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.WordPronunciationScore
import im.kaiye.vocalab.data.model.WordRating
import kotlin.math.roundToInt

enum class AccuracyDrillStage(val stepIndex: Int, val labelZh: String) {
    LISTEN(0, "对听"),
    DRILL(1, "逐词跟读"),
    RETEST(2, "复测")
}

enum class AccuracyDrillSubStep(val labelZh: String) {
    WORD_REPEAT_1("目标词跟读 1/2"),
    WORD_REPEAT_2("目标词跟读 2/2"),
    MINIMAL_PAIR_TARGET("最小对立对 · 目标词"),
    MINIMAL_PAIR_CONTRAST("最小对立对 · 对立词"),
    FULL_SENTENCE("整句跟读")
}

data class MinimalPairDefinition(
    val contrastLabelZh: String,
    val wordA: String,
    val ipaA: String,
    val wordB: String,
    val ipaB: String,
    val tipZh: String
)

data class MinimalPairMatch(
    val targetWord: String,
    val targetIpa: String,
    val contrastWord: String,
    val contrastIpa: String,
    val contrastLabelZh: String,
    val tipZh: String
)

/**
 * Curated minimal pair table covering high-frequency English phonetic contrasts
 * for Chinese learners (r/l, th/f, th/s, th/d, v/w, v/f, iː/ɪ, æ/e, s/ʃ, n/l).
 */
val ACCURACY_MINIMAL_PAIRS: List<MinimalPairDefinition> = listOf(
    // /r/ vs /l/
    MinimalPairDefinition("/r/ vs /l/", "right", "/raɪt/", "light", "/laɪt/", "发 /r/ 时舌尖微卷不碰上齿龈，/l/ 舌尖抵住上齿龈。"),
    MinimalPairDefinition("/r/ vs /l/", "read", "/riːd/", "lead", "/liːd/", "发 /r/ 时嘴唇略收圆、舌尖悬空，/l/ 舌尖轻贴齿龈。"),
    MinimalPairDefinition("/r/ vs /l/", "rock", "/rɑːk/", "lock", "/lɑːk/", "发 /r/ 舌尖向后微卷不接触上腭，/l/ 舌尖清晰触碰齿龈。"),
    MinimalPairDefinition("/r/ vs /l/", "road", "/roʊd/", "load", "/loʊd/", "对比 /r/ 卷舌与 /l/ 舌尖顶齿龈的起始动作。"),
    MinimalPairDefinition("/r/ vs /l/", "rice", "/raɪs/", "lice", "/laɪs/", "发 /r/ 避免舌尖碰到上颚，/l/ 保持舌尖抵齿龈。"),
    MinimalPairDefinition("/r/ vs /l/", "arrive", "/əˈraɪv/", "alive", "/əˈlaɪv/", "注意重读音节开头的 /r/ 与 /l/ 舌位切换。"),
    MinimalPairDefinition("/r/ vs /l/", "correct", "/kəˈrekt/", "collect", "/kəˈlekt/", "词中 /r/ 舌尖悬空卷起，/l/ 舌尖轻点上齿龈。"),
    MinimalPairDefinition("/r/ vs /l/", "pray", "/preɪ/", "play", "/pleɪ/", "辅音群 /pr/ 与 /pl/ 中，双唇爆破后立刻区分舌位。"),
    MinimalPairDefinition("/r/ vs /l/", "crowd", "/kraʊd/", "cloud", "/klaʊd/", "发 /kr/ 时舌尖不触上腭，/kl/ 舌尖迅速轻贴齿龈。"),
    MinimalPairDefinition("/r/ vs /l/", "grass", "/ɡræs/", "glass", "/ɡlæs/", "区分 /ɡr/ 的卷舌过渡与 /ɡl/ 的边音过渡。"),
    MinimalPairDefinition("/r/ vs /l/", "fry", "/fraɪ/", "fly", "/flaɪ/", "上齿轻咬下唇发 /f/ 后，立刻区分 /r/ 与 /l/。"),

    // /θ/ vs /f/ & /θ/ vs /s/
    MinimalPairDefinition("/θ/ vs /f/", "three", "/θriː/", "free", "/friː/", "发 /θ/ 时舌尖轻伸至上下齿间送气，不要用上齿咬下唇。"),
    MinimalPairDefinition("/θ/ vs /f/", "thought", "/θɔːt/", "fought", "/fɔːt/", "/θ/ 靠舌尖与上齿间摩擦，/f/ 靠上齿轻触下唇。"),
    MinimalPairDefinition("/θ/ vs /s/", "think", "/θɪŋk/", "sink", "/sɪŋk/", "发 /θ/ 舌尖轻露齿间送气，/s/ 舌尖缩在齿后。"),
    MinimalPairDefinition("/θ/ vs /s/", "thank", "/θæŋk/", "sank", "/sæŋk/", "注意 /θ/ 咬舌清摩擦与 /s/ 齿后摩擦的区别。"),
    MinimalPairDefinition("/θ/ vs /s/", "thing", "/θɪŋ/", "sing", "/sɪŋ/", "发 /θ/ 先让舌尖轻触上齿背再送气，避免发成 /s/。"),
    MinimalPairDefinition("/θ/ vs /s/", "thick", "/θɪk/", "sick", "/sɪk/", "发 /θ/ 舌尖置于齿间，气流柔和通过。"),
    MinimalPairDefinition("/θ/ vs /s/", "mouth", "/maʊθ/", "mouse", "/maʊs/", "词尾 /θ/ 仍要把舌尖轻送至齿间收尾。"),
    MinimalPairDefinition("/θ/ vs /s/", "path", "/pæθ/", "pass", "/pæs/", "词尾 /θ/ 咬舌送气，不要退回齿后发成 /s/。"),

    // /ð/ vs /d/ & /ð/ vs /z/
    MinimalPairDefinition("/ð/ vs /d/", "they", "/ðeɪ/", "day", "/deɪ/", "/ð/ 舌尖轻夹齿间并振动声带，不是爆破音 /d/。"),
    MinimalPairDefinition("/ð/ vs /d/", "there", "/ðer/", "dare", "/der/", "发 /ð/ 保持舌尖齿间摩擦不断气，/d/ 为齿龈爆破。"),
    MinimalPairDefinition("/ð/ vs /d/", "then", "/ðen/", "den", "/den/", "/ð/ 轻咬舌尖浊摩擦，/d/ 舌尖顶齿龈弹开。"),
    MinimalPairDefinition("/ð/ vs /z/", "breathe", "/briːð/", "breeze", "/briːz/", "词尾 /ð/ 舌尖在齿间声带振动，/z/ 舌尖在齿后。"),

    // /v/ vs /w/ & /v/ vs /f/
    MinimalPairDefinition("/v/ vs /w/", "very", "/ˈveri/", "wary", "/ˈweri/", "发 /v/ 上齿轻触下唇振动声带，/w/ 双唇收圆向前。"),
    MinimalPairDefinition("/v/ vs /w/", "vest", "/vest/", "west", "/west/", "区分 /v/ 唇齿摩擦与 /w/ 双唇圆唇滑音。"),
    MinimalPairDefinition("/v/ vs /w/", "vine", "/vaɪn/", "wine", "/waɪn/", "/v/ 务必上齿轻搭下唇，不要发成圆唇 /w/。"),
    MinimalPairDefinition("/v/ vs /w/", "vet", "/vet/", "wet", "/wet/", "对比唇齿浊摩擦 /v/ 与双唇滑音 /w/。"),
    MinimalPairDefinition("/v/ vs /f/", "van", "/væn/", "fan", "/fæn/", "唇齿位置相同，/v/ 声带振动，/f/ 仅送清气。"),
    MinimalPairDefinition("/v/ vs /f/", "view", "/vjuː/", "few", "/fjuː/", "发 /v/ 时感受喉部振动，/f/ 声带不振动。"),
    MinimalPairDefinition("/v/ vs /f/", "leave", "/liːv/", "leaf", "/liːf/", "词尾 /v/ 声带振动且前面元音略长，/f/ 清音收尾。"),

    // /iː/ vs /ɪ/
    MinimalPairDefinition("/iː/ vs /ɪ/", "sheep", "/ʃiːp/", "ship", "/ʃɪp/", "/iː/ 嘴角向两侧拉紧且略长，/ɪ/ 口腔放松短促。"),
    MinimalPairDefinition("/iː/ vs /ɪ/", "seat", "/siːt/", "sit", "/sɪt/", "区分紧元音 /iː/ 与松元音 /ɪ/，不只是长短差异。"),
    MinimalPairDefinition("/iː/ vs /ɪ/", "beat", "/biːt/", "bit", "/bɪt/", "/iː/ 舌位高且紧绷，/ɪ/ 舌位略降且放松。"),
    MinimalPairDefinition("/iː/ vs /ɪ/", "heat", "/hiːt/", "hit", "/hɪt/", "发 /ɪ/ 时不要刻意拉长或嘴角过度展开。"),
    MinimalPairDefinition("/iː/ vs /ɪ/", "feel", "/fiːl/", "fill", "/fɪl/", "注意词中 /iː/ 的紧绷感与 /ɪ/ 的短松感。"),
    MinimalPairDefinition("/iː/ vs /ɪ/", "sleep", "/sliːp/", "slip", "/slɪp/", "/iː/ 清晰紧长，/ɪ/ 短促放松。"),
    MinimalPairDefinition("/iː/ vs /ɪ/", "reach", "/riːtʃ/", "rich", "/rɪtʃ/", "先卷舌发 /r/，再明确区分紧元音 /iː/ 与松元音 /ɪ/。"),

    // /æ/ vs /e/
    MinimalPairDefinition("/æ/ vs /e/", "bad", "/bæd/", "bed", "/bed/", "/æ/ 下巴明显下沉张大，/e/ 开口度适中。"),
    MinimalPairDefinition("/æ/ vs /e/", "man", "/mæn/", "men", "/men/", "发 /æ/ 时嘴角微向两侧拉开、下巴放低。"),
    MinimalPairDefinition("/æ/ vs /e/", "sad", "/sæd/", "said", "/sed/", "区分低前元音 /æ/ 的大开口与 /e/ 的半开。"),
    MinimalPairDefinition("/æ/ vs /e/", "pan", "/pæn/", "pen", "/pen/", "/æ/ 开口大于 /e/，舌前部压低。"),
    MinimalPairDefinition("/æ/ vs /e/", "bag", "/bæɡ/", "beg", "/beɡ/", "保持 /æ/ 饱满下沉的开口，避免缩成 /e/。"),
    MinimalPairDefinition("/æ/ vs /e/", "had", "/hæd/", "head", "/hed/", "重读时 /æ/ 开口清晰饱满，/e/ 短促干脆。"),

    // /s/ vs /ʃ/
    MinimalPairDefinition("/s/ vs /ʃ/", "see", "/siː/", "she", "/ʃiː/", "/s/ 嘴唇自然展开，/ʃ/ 嘴唇微向前撮圆。"),
    MinimalPairDefinition("/s/ vs /ʃ/", "sell", "/sel/", "shell", "/ʃel/", "/s/ 气流细尖，/ʃ/ 舌叶略后缩、双唇微突。"),
    MinimalPairDefinition("/s/ vs /ʃ/", "same", "/seɪm/", "shame", "/ʃeɪm/", "区分平唇 /s/ 与圆唇 /ʃ/ 的起始摩擦。"),
    MinimalPairDefinition("/s/ vs /ʃ/", "sign", "/saɪn/", "shine", "/ʃaɪn/", "/s/ 舌尖近齿龈，/ʃ/ 舌叶靠近硬腭前部。"),
    MinimalPairDefinition("/s/ vs /ʃ/", "sort", "/sɔːrt/", "short", "/ʃɔːrt/", "注意 /s/ 与 /ʃ/ 的唇形和气流宽度差异。"),

    // /n/ vs /l/
    MinimalPairDefinition("/n/ vs /l/", "no", "/noʊ/", "low", "/loʊ/", "/n/ 气流从鼻腔出，/l/ 气流从舌头两侧出。"),
    MinimalPairDefinition("/n/ vs /l/", "nine", "/naɪn/", "line", "/laɪn/", "发 /n/ 感受鼻腔共鸣，/l/ 舌尖抵齿龈无鼻音。"),
    MinimalPairDefinition("/n/ vs /l/", "name", "/neɪm/", "lame", "/leɪm/", "舌尖位置相近，关键在鼻音 /n/ 与边音 /l/ 的通路切换。"),
    MinimalPairDefinition("/n/ vs /l/", "net", "/net/", "let", "/let/", "对比鼻音 /n/ 与口腔边音 /l/ 的起始感。")
)

fun findMinimalPair(rawWord: String): MinimalPairMatch? {
    val normalized = normalizeWeakWord(rawWord)
    if (normalized.isEmpty()) return null
    for (pair in ACCURACY_MINIMAL_PAIRS) {
        if (pair.wordA == normalized) {
            return MinimalPairMatch(
                targetWord = pair.wordA,
                targetIpa = pair.ipaA,
                contrastWord = pair.wordB,
                contrastIpa = pair.ipaB,
                contrastLabelZh = pair.contrastLabelZh,
                tipZh = pair.tipZh
            )
        }
        if (pair.wordB == normalized) {
            return MinimalPairMatch(
                targetWord = pair.wordB,
                targetIpa = pair.ipaB,
                contrastWord = pair.wordA,
                contrastIpa = pair.ipaA,
                contrastLabelZh = pair.contrastLabelZh,
                tipZh = pair.tipZh
            )
        }
    }
    return null
}

data class AccuracyDrillItem(
    val word: String,
    val occurrenceCount: Int,
    val sentenceText: String,
    val sentenceTitle: String,
    val ipaUs: String = "",
    val ipaUk: String = "",
    val wordIpa: String = "",
    val minimalPair: MinimalPairMatch? = null,
    val localAudioSessionId: String? = null,
    val useEntryMemoryAudio: Boolean = false,
    val baselineAccuracyScore: Int = 0
) {
    val hasLocalRecording: Boolean
        get() = useEntryMemoryAudio || !localAudioSessionId.isNullOrBlank()
}

data class AccuracyDrillSession(
    val items: List<AccuracyDrillItem>,
    val entryAccuracyScore: Int,
    val entrySentenceText: String = "",
    val entrySentenceTitle: String = "",
    val currentItemIndex: Int = 0,
    val stage: AccuracyDrillStage = AccuracyDrillStage.LISTEN,
    val drillSubStep: AccuracyDrillSubStep = AccuracyDrillSubStep.WORD_REPEAT_1,
    val retestReport: PronunciationReport? = null
) {
    val isEmpty: Boolean
        get() = items.isEmpty()

    val currentItem: AccuracyDrillItem?
        get() = items.getOrNull(currentItemIndex)

    /**
     * Retest targets the first selected weak word's sentence (normally the entry sentence) so each
     * accuracy drill completes with one full-sentence standard scoring pass.
     */
    val retestItem: AccuracyDrillItem?
        get() = items.firstOrNull()

    val isRetestDifferentFromEntry: Boolean
        get() {
            val retest = retestItem ?: return false
            val entry = entrySentenceText.trim()
            return entry.isNotEmpty() && retest.sentenceText.trim() != entry
        }
}

fun advanceAccuracyFromListen(session: AccuracyDrillSession): AccuracyDrillSession {
    if (session.isEmpty || session.stage != AccuracyDrillStage.LISTEN) return session
    return session.copy(
        stage = AccuracyDrillStage.DRILL,
        drillSubStep = AccuracyDrillSubStep.WORD_REPEAT_1
    )
}

fun advanceAccuracyDrillStep(session: AccuracyDrillSession): AccuracyDrillSession {
    if (session.isEmpty || session.stage != AccuracyDrillStage.DRILL) return session
    val currentItem = session.currentItem ?: return session
    val hasMinimalPair = currentItem.minimalPair != null

    return when (session.drillSubStep) {
        AccuracyDrillSubStep.WORD_REPEAT_1 ->
            session.copy(drillSubStep = AccuracyDrillSubStep.WORD_REPEAT_2)

        AccuracyDrillSubStep.WORD_REPEAT_2 ->
            if (hasMinimalPair) {
                session.copy(drillSubStep = AccuracyDrillSubStep.MINIMAL_PAIR_TARGET)
            } else {
                session.copy(drillSubStep = AccuracyDrillSubStep.FULL_SENTENCE)
            }

        AccuracyDrillSubStep.MINIMAL_PAIR_TARGET ->
            session.copy(drillSubStep = AccuracyDrillSubStep.MINIMAL_PAIR_CONTRAST)

        AccuracyDrillSubStep.MINIMAL_PAIR_CONTRAST ->
            session.copy(drillSubStep = AccuracyDrillSubStep.FULL_SENTENCE)

        AccuracyDrillSubStep.FULL_SENTENCE ->
            advanceToNextWordOrRetest(session)
    }
}

fun skipAccuracyDrillWord(session: AccuracyDrillSession): AccuracyDrillSession {
    if (session.isEmpty || session.stage == AccuracyDrillStage.RETEST) return session
    return advanceToNextWordOrRetest(session)
}

private fun advanceToNextWordOrRetest(session: AccuracyDrillSession): AccuracyDrillSession {
    return if (session.currentItemIndex < session.items.lastIndex) {
        session.copy(
            currentItemIndex = session.currentItemIndex + 1,
            stage = AccuracyDrillStage.LISTEN,
            drillSubStep = AccuracyDrillSubStep.WORD_REPEAT_1
        )
    } else {
        session.copy(
            stage = AccuracyDrillStage.RETEST
        )
    }
}

/**
 * Selects up to [maxWords] weak words for Accuracy Drill:
 * 1. Non-GOOD words from [currentReport] take first priority, paired with the current sentence
 *    ([currentSentenceText] / [currentSentenceTitle], falling back to [currentReport.targetText]).
 * 2. Active (non-graduated) global weak words from [computeWordMastery] only fill remaining slots
 *    up to [maxWords], deduplicated by normalized word.
 * 3. Entry memory audio ([hasEntryMemoryAudio]) is only attached to items whose `sentenceText`
 *    matches the entry current sentence; other items only use local session audio for their own
 *    sentence (or none if unavailable).
 * 4. If neither source yields any weak words, returns an empty list.
 */
fun selectAccuracyDrillItems(
    sessions: List<PracticeSession>,
    currentReport: PronunciationReport?,
    phrases: List<PracticePhrase>,
    hasEntryMemoryAudio: Boolean,
    sessionHasLocalAudio: (String) -> Boolean,
    maxWords: Int = 3,
    currentSentenceText: String? = null,
    currentSentenceTitle: String? = null
): List<AccuracyDrillItem> {
    val safeMax = maxWords.coerceAtLeast(1)
    val mastery = computeWordMastery(sessions)
    val activeWeakByWord = mastery.activeWeakWords.associateBy { it.word }
    val phraseByText = phrases.associateBy { it.englishText.trim() }
    val sortedAccentSessions = sessions
        .filter { it.isGeminiAccentSession() && it.targetText.isNotBlank() }
        .sortedWith(
            Comparator { a, b ->
                val ta = a.createdAt
                val tb = b.createdAt
                when {
                    ta == null && tb == null -> 0
                    ta == null -> -1
                    tb == null -> 1
                    else -> tb.compareTo(ta)
                }
            }
        )

    val entrySentenceText = currentSentenceText?.trim()?.takeIf { it.isNotEmpty() }
        ?: currentReport?.targetText?.trim().orEmpty()
    val entryCatalogPhrase = if (entrySentenceText.isNotEmpty()) phraseByText[entrySentenceText] else null
    val entrySentenceTitle = currentSentenceTitle?.trim()?.takeIf { it.isNotEmpty() }
        ?: entryCatalogPhrase?.titleZh
        ?: "当前练习句"
    val reportWordIpaByNorm = currentReport?.wordFeedbacks
        ?.associate { normalizeWeakWord(it.word) to it.expectedIpa }
        .orEmpty()

    fun findLocalSessionId(sentenceText: String): String? =
        sortedAccentSessions
            .firstOrNull { it.targetText.trim() == sentenceText && sessionHasLocalAudio(it.id) }
            ?.id

    fun findBaselineAccuracy(sentenceText: String): Int =
        sortedAccentSessions
            .firstOrNull { it.targetText.trim() == sentenceText }
            ?.accuracyScore
            ?.coerceIn(0, 100)
            ?: if (sentenceText == entrySentenceText) {
                currentReport?.accuracyScore?.coerceIn(0, 100) ?: 0
            } else {
                0
            }

    val seenWords = LinkedHashSet<String>()
    val result = mutableListOf<AccuracyDrillItem>()

    // 1. Priority: current report's non-GOOD words paired with the entry current sentence
    if (currentReport != null && entrySentenceText.isNotEmpty()) {
        val reportWeakWords = currentReport.wordFeedbacks
            .filter { it.rating != WordRating.GOOD }
            .sortedBy { wf ->
                when (wf.rating) {
                    WordRating.NEEDS_WORK -> 0
                    WordRating.FAIR -> 1
                    WordRating.GOOD -> 2
                }
            }
        for (wf in reportWeakWords) {
            if (result.size >= safeMax) break
            val norm = normalizeWeakWord(wf.word)
            if (norm.isEmpty() || !seenWords.add(norm)) continue
            val pair = findMinimalPair(norm)
            val useMemAudio = hasEntryMemoryAudio
            val localSessionId = if (useMemAudio) null else findLocalSessionId(entrySentenceText)
            result.add(
                AccuracyDrillItem(
                    word = norm,
                    occurrenceCount = activeWeakByWord[norm]?.occurrenceCount ?: 0,
                    sentenceText = entrySentenceText,
                    sentenceTitle = entrySentenceTitle,
                    ipaUs = entryCatalogPhrase?.ipaUs.orEmpty(),
                    ipaUk = entryCatalogPhrase?.ipaUk.orEmpty(),
                    wordIpa = wf.expectedIpa.ifBlank { pair?.targetIpa.orEmpty() },
                    minimalPair = pair,
                    localAudioSessionId = localSessionId,
                    useEntryMemoryAudio = useMemAudio,
                    baselineAccuracyScore = currentReport.accuracyScore.coerceIn(0, 100)
                )
            )
        }
    }

    // 2. Fill remaining slots with global ungraduated weak words (deduplicated by word)
    if (result.size < safeMax && mastery.activeWeakWords.isNotEmpty()) {
        for (entry in mastery.activeWeakWords) {
            if (result.size >= safeMax) break
            if (!seenWords.add(entry.word)) continue

            val wordTokens = normalizeWordsForMatching(entry.word)
            val matchedSession = sortedAccentSessions.firstOrNull { s ->
                s.targetText.trim() in entry.weakSentences
            } ?: sortedAccentSessions.firstOrNull { s ->
                val targetTokens = normalizeWordsForMatching(s.targetText)
                wordTokens.isNotEmpty() && containsWordTokens(targetTokens, wordTokens)
            }

            val sentenceText = matchedSession?.targetText?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: entry.weakSentences.firstOrNull { it.isNotBlank() }?.trim()
                ?: entrySentenceText
            if (sentenceText.isBlank()) continue

            val catalogPhrase = phraseByText[sentenceText]
            val title = catalogPhrase?.titleZh
                ?: matchedSession?.title?.takeIf { it.isNotBlank() }
                ?: if (sentenceText == entrySentenceText) entrySentenceTitle else "已练原句"
            val useMemAudio = hasEntryMemoryAudio &&
                entrySentenceText.isNotEmpty() &&
                sentenceText == entrySentenceText
            val localSessionId = if (useMemAudio) {
                null
            } else {
                matchedSession?.id?.takeIf(sessionHasLocalAudio)
                    ?: findLocalSessionId(sentenceText)
            }
            val pair = findMinimalPair(entry.word)
            val wordIpa = reportWordIpaByNorm[entry.word]
                ?.takeIf { it.isNotBlank() }
                ?: pair?.targetIpa.orEmpty()

            result.add(
                AccuracyDrillItem(
                    word = entry.word,
                    occurrenceCount = entry.occurrenceCount,
                    sentenceText = sentenceText,
                    sentenceTitle = title,
                    ipaUs = catalogPhrase?.ipaUs.orEmpty(),
                    ipaUk = catalogPhrase?.ipaUk.orEmpty(),
                    wordIpa = wordIpa,
                    minimalPair = pair,
                    localAudioSessionId = localSessionId,
                    useEntryMemoryAudio = useMemAudio,
                    baselineAccuracyScore = findBaselineAccuracy(sentenceText)
                )
            )
        }
    }

    return result
}

private fun containsWordTokens(haystack: List<String>, needle: List<String>): Boolean {
    if (needle.isEmpty() || needle.size > haystack.size) return false
    val lastStart = haystack.size - needle.size
    for (start in 0..lastStart) {
        var matched = true
        for (offset in needle.indices) {
            if (haystack[start + offset] != needle[offset]) {
                matched = false
                break
            }
        }
        if (matched) return true
    }
    return false
}

data class AccuracyRetestSummary(
    val entryBand: ScoreBand,
    val retestBand: ScoreBand,
    val bandTransitionText: String,
    val statusMessageZh: String
)

fun buildAccuracyRetestSummary(
    entryAccuracyScore: Int,
    retestAccuracyScore: Int,
    retestSentenceTitle: String? = null
): AccuracyRetestSummary {
    val entryBand = scoreBand(entryAccuracyScore)
    val retestBand = scoreBand(retestAccuracyScore)
    val transitionText = "音素准确：${entryBand.labelZh} → ${retestBand.labelZh}"
    val titlePrefix = retestSentenceTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { title ->
        "本次复测句为「$title」。"
    }.orEmpty()
    val message = when {
        retestBand.minScore > entryBand.minScore ->
            "已完成本轮准确度专练与整句复测，音素准确达到「${retestBand.labelZh}」档位，记录已同步。"
        retestBand.minScore == entryBand.minScore ->
            "已完成本轮准确度专练与整句复测，本次记录已同步到练习历史。"
        else ->
            "已完成本轮准确度专练与整句复测。纠正发音习惯初期偶有波动很常见，本次记录已同步。"
    }
    return AccuracyRetestSummary(
        entryBand = entryBand,
        retestBand = retestBand,
        bandTransitionText = transitionText,
        statusMessageZh = titlePrefix + message
    )
}

fun computeRecentAccuracyAverage(
    sessions: List<PracticeSession>,
    limit: Int = 10
): Int? {
    val safeLimit = limit.coerceAtLeast(1)
    val accentSessions = sessions
        .filter { it.isGeminiAccentSession() }
        .sortedWith(
            Comparator { a, b ->
                val ta = a.createdAt
                val tb = b.createdAt
                when {
                    ta == null && tb == null -> 0
                    ta == null -> -1
                    tb == null -> 1
                    else -> tb.compareTo(ta)
                }
            }
        )
        .take(safeLimit)
    if (accentSessions.isEmpty()) return null
    return accentSessions
        .map { it.accuracyScore.coerceIn(0, 100) }
        .average()
        .roundToInt()
}

data class AccuracyWordScoreTarget(
    val word: String,
    val expectedIpa: String
)

/**
 * Resolves the single-word scoring target for word-level drill substeps in [AccuracyDrillStage.DRILL].
 * Returns `null` for [AccuracyDrillSubStep.FULL_SENTENCE] (which serves as unscored warm-up before RETEST).
 */
fun resolveAccuracyDrillSingleWordTarget(
    item: AccuracyDrillItem,
    subStep: AccuracyDrillSubStep
): AccuracyWordScoreTarget? = when (subStep) {
    AccuracyDrillSubStep.WORD_REPEAT_1,
    AccuracyDrillSubStep.WORD_REPEAT_2 ->
        item.word.trim().takeIf { it.isNotEmpty() }?.let {
            AccuracyWordScoreTarget(word = it, expectedIpa = item.wordIpa)
        }

    AccuracyDrillSubStep.MINIMAL_PAIR_TARGET -> {
        val pair = item.minimalPair
        val word = (pair?.targetWord ?: item.word).trim()
        val ipa = pair?.targetIpa?.ifBlank { item.wordIpa } ?: item.wordIpa
        word.takeIf { it.isNotEmpty() }?.let { AccuracyWordScoreTarget(word = it, expectedIpa = ipa) }
    }

    AccuracyDrillSubStep.MINIMAL_PAIR_CONTRAST -> {
        val pair = item.minimalPair
        pair?.contrastWord?.trim()?.takeIf { it.isNotEmpty() }?.let {
            AccuracyWordScoreTarget(word = it, expectedIpa = pair.contrastIpa)
        }
    }

    AccuracyDrillSubStep.FULL_SENTENCE -> null
}

fun wordRatingForScore(score: Int): WordRating = when {
    score >= 80 -> WordRating.GOOD
    score >= 60 -> WordRating.FAIR
    else -> WordRating.NEEDS_WORK
}

fun scoreSingleWordFromCfTranscript(
    targetWord: String,
    expectedIpa: String,
    transcript: String,
    modelName: String,
    audioSeconds: Double
): WordPronunciationScore {
    val targetNorm = normalizeWeakWord(targetWord)
    val spokenTokens = normalizeWordsForMatching(transcript)
    val exactMatch = targetNorm.isNotEmpty() && spokenTokens.any { it == targetNorm }
    val score = if (exactMatch) 92 else 48
    val rating = wordRatingForScore(score)
    val tip = if (exactMatch) {
        "单词识别准确，发音清晰。"
    } else {
        "转写未识别到「$targetWord」，建议放慢语速把元音和词尾辅音读饱满。"
    }
    return WordPronunciationScore(
        targetWord = targetWord,
        expectedIpa = expectedIpa,
        score = score,
        rating = rating,
        heardText = transcript.trim(),
        tipZh = tip,
        usage = TokenUsageResult(
            operation = UsageOperation.ACCENT_SCORING,
            modelName = modelName,
            promptTokens = 0L,
            candidatesTokens = 0L,
            thoughtsTokens = 0L,
            totalTokens = 0L,
            audioSeconds = audioSeconds,
            costUsd = 0.0,
            label = "单词评分 · $targetWord"
        ),
        scoringMode = ScoringMode.CF_TRANSCRIBE
    )
}
