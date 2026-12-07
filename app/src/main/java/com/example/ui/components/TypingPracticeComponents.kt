package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticScoreColors

@Composable
fun StudioPracticeModeSwitcher(
    selected: StudioPracticeMode,
    onSelect: (StudioPracticeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .height(34.dp)
            .testTag("studio_practice_mode_switcher")
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioPracticeMode.entries.forEach { mode ->
                val active = selected == mode
                Surface(
                    color = if (active) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { onSelect(mode) }
                        .testTag("studio_mode_${mode.name.lowercase()}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    ) {
                        Text(
                            text = mode.labelZh,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (active) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TypingPracticeCardContent(
    state: TypingPracticeUiState,
    onToggleTile: (Int) -> Unit,
    onClearSelection: () -> Unit,
    onCheckAssembly: () -> Unit,
    onProceedToFillBlank: () -> Unit,
    onSelectBlankOption: (String) -> Unit,
    onResetTyping: () -> Unit,
    onNextPhrase: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticScoreColors.current
    val exercise = state.exercise
    var showChunkHint by remember(exercise.targetText) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("typing_practice_content"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Step progress & silent indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val stepLabel = when (state.step) {
                TypingStep.ASSEMBLY -> "1/2 选词拼句"
                TypingStep.FILL_BLANK -> "2/2 关键词填空"
                TypingStep.COMPLETED -> "本句打字完成"
            }
            Text(
                text = stepLabel,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    text = "静默离线",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        when (state.step) {
            TypingStep.ASSEMBLY -> {
                // Prompt: Chinese meaning + optional chunk hint (English hidden)
                Text(
                    text = exercise.chineseMeaning.ifBlank { "请根据语序，点击下方词块拼出完整英文句子。" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("typing_chinese_prompt")
                )

                if (exercise.chunkWordCounts.size > 1) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            color = if (showChunkHint) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { showChunkHint = !showChunkHint }
                                .testTag("typing_chunk_hint_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (showChunkHint) "收起意群提示" else "意群提示",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (showChunkHint) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Icon(
                                    imageVector = if (showChunkHint) {
                                        Icons.Rounded.ExpandLess
                                    } else {
                                        Icons.Rounded.ExpandMore
                                    },
                                    contentDescription = "意群提示",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = showChunkHint,
                            enter = expandVertically(
                                animationSpec = tween(
                                    durationMillis = 280,
                                    easing = FastOutSlowInEasing
                                ),
                                expandFrom = Alignment.Top
                            ) + fadeIn(
                                animationSpec = tween(
                                    durationMillis = 220,
                                    easing = FastOutSlowInEasing
                                )
                            ),
                            exit = shrinkVertically(
                                animationSpec = tween(
                                    durationMillis = 280,
                                    easing = FastOutSlowInEasing
                                ),
                                shrinkTowards = Alignment.Top
                            ) + fadeOut(
                                animationSpec = tween(
                                    durationMillis = 180,
                                    easing = FastOutSlowInEasing
                                )
                            ),
                            label = "typing_chunk_hint_visibility"
                        ) {
                            Text(
                                text = "共 ${exercise.chunkWordCounts.size} 个意群，每组词数：${exercise.chunkWordCounts.joinToString(" · ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 12.dp)
                            )
                        }
                    }
                }

                // Selected answer box
                val selectedTiles = state.selectedTiles
                val assemblyGrade = state.assemblyGrade
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(
                        width = 1.dp,
                        color = when {
                            assemblyGrade == null -> MaterialTheme.colorScheme.outlineVariant
                            assemblyGrade.isCorrect -> semantic.good.copy(alpha = 0.6f)
                            else -> semantic.needsWork.copy(alpha = 0.6f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 76.dp)
                        .testTag("typing_assembly_answer_box")
                ) {
                    if (selectedTiles.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = "点击下方词块按序拼句（共 ${exercise.expectedWords.size} 词，点已选词块可撤回）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    } else {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            selectedTiles.forEachIndexed { idx, tile ->
                                val isMismatchSpot = assemblyGrade != null &&
                                    !assemblyGrade.isCorrect &&
                                    assemblyGrade.firstMismatchIndex == idx
                                val chipBg = when {
                                    assemblyGrade?.isCorrect == true -> semantic.goodContainer
                                    isMismatchSpot -> semantic.needsWorkContainer
                                    else -> MaterialTheme.colorScheme.primaryContainer
                                }
                                val chipFg = when {
                                    assemblyGrade?.isCorrect == true -> semantic.good
                                    isMismatchSpot -> semantic.needsWork
                                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                                }
                                Surface(
                                    color = chipBg,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = assemblyGrade?.isCorrect != true) {
                                            onToggleTile(tile.id)
                                        }
                                        .testTag("typing_selected_tile_${tile.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = tile.text,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = chipFg
                                        )
                                        if (assemblyGrade?.isCorrect != true) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "撤回 ${tile.text}",
                                                tint = chipFg.copy(alpha = 0.7f),
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Shuffled word-block pool
                val selectedIdSet = state.selectedTileIds.toSet()
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("typing_word_pool"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    exercise.wordTiles.forEach { tile ->
                        val isUsed = tile.id in selectedIdSet
                        Surface(
                            color = if (isUsed) {
                                MaterialTheme.colorScheme.surfaceContainerLowest
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLowest
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isUsed) {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .alpha(if (isUsed) 0.35f else 1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(
                                    enabled = !isUsed &&
                                        assemblyGrade?.isCorrect != true &&
                                        state.selectedTileIds.size < exercise.expectedWords.size
                                ) {
                                    onToggleTile(tile.id)
                                }
                                .testTag("typing_pool_tile_${tile.id}")
                        ) {
                            Text(
                                text = tile.text,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                // Assembly grade feedback
                if (assemblyGrade != null) {
                    Surface(
                        color = if (assemblyGrade.isCorrect) semantic.goodContainer else semantic.needsWorkContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("typing_assembly_feedback")
                    ) {
                        val feedbackText = if (assemblyGrade.isCorrect) {
                            "拼句正确！(+60 分)"
                        } else {
                            val pos = (assemblyGrade.firstMismatchIndex ?: 0) + 1
                            "第 $pos 个词位置不对，可点击已选词块撤回修改，或直接进入填空题。"
                        }
                        Text(
                            text = feedbackText,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = if (assemblyGrade.isCorrect) semantic.good else semantic.needsWork,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Actions
                if (assemblyGrade == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.selectedTileIds.isNotEmpty()) {
                            TextButton(
                                onClick = onClearSelection,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                            ) {
                                Text("清空")
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "${state.selectedTileIds.size}/${exercise.expectedWords.size}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onCheckAssembly,
                            enabled = state.canCheckAssembly,
                            modifier = Modifier.testTag("typing_check_assembly_button")
                        ) {
                            Text("检查")
                        }
                    }
                } else if (assemblyGrade.isCorrect) {
                    Button(
                        onClick = onProceedToFillBlank,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("typing_proceed_blank_button")
                    ) {
                        Text("继续第 2 题：关键词填空")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onClearSelection,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("清空重试")
                        }
                        FilledTonalButton(
                            onClick = onProceedToFillBlank,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("typing_skip_to_blank_button")
                        ) {
                            Text("进入填空题")
                        }
                    }
                }
            }

            TypingStep.FILL_BLANK -> {
                val blank = exercise.blankSelection
                if (blank != null) {
                    if (blank.isFromWeakWord) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "语音薄弱词强化",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    val primaryColor = MaterialTheme.colorScheme.primary
                    val maskedAnnotated = remember(blank.maskedSentence, primaryColor) {
                        buildAnnotatedString {
                            val parts = blank.maskedSentence.split("_____")
                            parts.forEachIndexed { idx, part ->
                                append(part)
                                if (idx < parts.lastIndex) {
                                    withStyle(
                                        SpanStyle(
                                            color = primaryColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                    ) {
                                        append("_____")
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = maskedAnnotated,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("typing_masked_sentence")
                    )

                    if (exercise.chineseMeaning.isNotBlank()) {
                        Text(
                            text = exercise.chineseMeaning,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Text(
                        text = "选择填入横线处的正确单词（四选一）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        exercise.blankOptions.forEachIndexed { idx, option ->
                            val labelPrefix = ('A' + idx).toString()
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable { onSelectBlankOption(option) }
                                    .testTag("typing_blank_option_$idx")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = labelPrefix,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = option,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            TypingStep.COMPLETED -> {
                val result = state.sessionResult
                val blankGrade = state.fillBlankGrade
                if (result != null) {
                    val isPerfect = result.overallScore == 100
                    val scoreBg = if (isPerfect) semantic.goodContainer else semantic.fairContainer
                    val scoreFg = if (isPerfect) semantic.good else semantic.fair

                    Surface(
                        color = scoreBg,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("typing_result_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "完成",
                                    tint = scoreFg,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = result.summaryFeedback,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scoreFg
                                    )
                                    Text(
                                        text = "已保存至打字练习记录（不影响口音统计）",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scoreFg.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            Text(
                                text = "${result.overallScore} 分",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = scoreFg
                            )
                        }
                    }

                    // Detailed breakdown of Q1 & Q2
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "1. 选词拼句：${if (result.assemblyCorrect) "正确 (+60 分)" else "错误 (0 分)"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (result.assemblyCorrect) semantic.good else semantic.needsWork
                            )
                            Text(
                                text = "2. 关键词填空：${if (result.blankCorrect) "正确 (+40 分)" else "错误 (0 分)"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (result.blankCorrect) semantic.good else semantic.needsWork
                            )
                            if (blankGrade != null && !blankGrade.isCorrect) {
                                Text(
                                    text = "填空你选了「${blankGrade.selectedOption}」，正确答案是「${blankGrade.correctWord}」。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            Text(
                                text = exercise.targetText,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (exercise.chineseMeaning.isNotBlank()) {
                                Text(
                                    text = exercise.chineseMeaning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onResetTyping,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("typing_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "再练一遍",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("再练一遍")
                        }
                        Button(
                            onClick = onNextPhrase,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("typing_next_phrase_button")
                        ) {
                            Text("下一句")
                        }
                    }
                }
            }
        }
    }
}
