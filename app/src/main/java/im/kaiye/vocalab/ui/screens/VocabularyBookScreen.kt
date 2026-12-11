package im.kaiye.vocalab.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.core.VocabularyEntry
import im.kaiye.vocalab.core.VocabularyMasteryState
import im.kaiye.vocalab.core.masteryStateOf
import im.kaiye.vocalab.core.normalizeVocabularyWordKey
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.components.hasLearnableVocabulary
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.vocabularyAudioKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VocabularyBookScreen(
    viewModel: VocaLabViewModel,
    modifier: Modifier = Modifier
) {
    val entries by viewModel.vocabularyEntries.collectAsStateWithLifecycle()
    val studyCount by viewModel.vocabularyStudyCount.collectAsStateWithLifecycle()
    val playingKey by viewModel.playingAudioKey.collectAsStateWithLifecycle()
    val ttsLoadingKey by viewModel.ttsLoadingKey.collectAsStateWithLifecycle()
    val timeFormatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    val learnableCount = remember(entries) {
        entries.count { it.word.isNotBlank() && masteryStateOf(it.mastery) != VocabularyMasteryState.MASTERED }
    }
    val masteredCount = remember(entries) {
        entries.count { masteryStateOf(it.mastery) == VocabularyMasteryState.MASTERED }
    }
    val canStartStudy = remember(entries) { hasLearnableVocabulary(entries) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("vocabulary_book_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "vocabulary_book_summary") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.MenuBook,
                                    contentDescription = "生词本",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "共 ${entries.size} 个生词",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("vocabulary_book_total_count")
                            )
                            val statsSuffix = if (studyCount > 0) " · 累计学习 $studyCount 次" else ""
                            Text(
                                text = "待学 $learnableCount · 已掌握 $masteredCount$statsSuffix",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = { viewModel.startVocabularyStudy() },
                        enabled = canStartStudy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vocabulary_start_study_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "开始学习",
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }

                    if (!canStartStudy) {
                        Text(
                            text = if (entries.isEmpty()) {
                                "暂无可学生词，先去练句收藏生词再来学习吧。"
                            } else {
                                "生词已全部掌握，可先去练句收藏新词，或将已掌握词重置回学习中。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("vocabulary_start_study_disabled_hint")
                        )
                    }
                }
            }
        }

        if (entries.isEmpty()) {
            item(key = "vocabulary_book_empty") {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vocabulary_book_empty_state")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "生词本还是空的",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "在口音工坊点击句子中的任意单词查词时，可一键加入生词本。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(
                items = entries,
                key = { normalizeVocabularyWordKey(it.word) }
            ) { entry ->
                val audioKey = vocabularyAudioKey(entry.word)
                val formattedTime = remember(entry.createdAt) {
                    if (entry.createdAt > 0L) {
                        timeFormatter.format(Date(entry.createdAt))
                    } else {
                        ""
                    }
                }
                VocabularyEntryCard(
                    entry = entry,
                    formattedCreatedAt = formattedTime,
                    isPlaying = playingKey == audioKey,
                    isLoadingAudio = ttsLoadingKey == audioKey,
                    onPlay = { viewModel.playVocabularyWord(entry) },
                    onResetToLearning = { viewModel.resetVocabularyWordToLearning(entry.word) },
                    onDelete = { viewModel.removeVocabularyWord(entry.word) }
                )
            }
        }
    }
}

@Composable
private fun VocabularyEntryCard(
    entry: VocabularyEntry,
    formattedCreatedAt: String,
    isPlaying: Boolean,
    isLoadingAudio: Boolean,
    onPlay: () -> Unit,
    onResetToLearning: () -> Unit,
    onDelete: () -> Unit
) {
    val wordKey = normalizeVocabularyWordKey(entry.word)
    val masteryState = masteryStateOf(entry.mastery)

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vocabulary_entry_$wordKey")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !isLoadingAudio, onClick = onPlay)
                        .padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = entry.word,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        MasteryStateBadge(
                            state = masteryState,
                            modifier = Modifier.testTag("vocabulary_mastery_$wordKey")
                        )
                    }
                    if (entry.ipa.isNotBlank()) {
                        Text(
                            text = entry.ipa,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    color = if (isPlaying) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isPlaying) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = !isLoadingAudio, onClick = onPlay)
                        .testTag("vocabulary_play_$wordKey")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isLoadingAudio) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlaying) {
                                    Icons.Rounded.Stop
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                },
                                contentDescription = if (isPlaying) "停止 ${entry.word} 发音" else "听 ${entry.word} 发音",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("vocabulary_delete_$wordKey")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除 ${entry.word}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            if (entry.meaning.isNotBlank()) {
                Text(
                    text = entry.meaning,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (entry.sourceSentence.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .size(width = 2.dp, height = 14.dp)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                        )
                        Text(
                            text = entry.sourceSentence,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (formattedCreatedAt.isNotBlank() || masteryState == VocabularyMasteryState.MASTERED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (formattedCreatedAt.isNotBlank()) {
                        Text(
                            text = "收藏于 $formattedCreatedAt",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        )
                    } else {
                        Box(modifier = Modifier.size(1.dp))
                    }
                    if (masteryState == VocabularyMasteryState.MASTERED) {
                        TextButton(
                            onClick = onResetToLearning,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("vocabulary_reset_$wordKey")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "重置 ${entry.word} 回学习中",
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "重置回学习中",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
