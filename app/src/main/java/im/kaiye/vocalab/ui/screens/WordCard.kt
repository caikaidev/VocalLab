package im.kaiye.vocalab.ui.screens

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import im.kaiye.vocalab.ui.components.WORD_TOKEN_REGEX
import im.kaiye.vocalab.ui.components.markedUsSounds
import im.kaiye.vocalab.ui.components.wordCardUsIpa

internal const val WORD_LOOKUP_GUIDE = "在口音私教的跟读页，长按英文单词查词，再点「加入生词本」。"

@Composable
internal fun WordLookupHint(sentence: String) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("word_lookup", Context.MODE_PRIVATE) }
    val show = remember(sentence) { !prefs.getBoolean("guide_seen", false) }
    if (show && sentence.isNotBlank()) {
        Text(
            text = "长按英文单词查词，再点「加入生词本」。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("word_lookup_guide")
        )
        LaunchedEffect(Unit) { prefs.edit().putBoolean("guide_seen", true).apply() }
    }
}

@Composable
internal fun WordCardPronunciation(
    word: String,
    ipa: String,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlay: () -> Unit,
    playTag: String
) {
    val usIpa = wordCardUsIpa(word, ipa)
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val legend = buildString {
                append("美音")
                if ('ˈ' in usIpa) append("   ˈ 主重音")
                if ('ˌ' in usIpa) append("   ˌ 次重音")
            }
            Text(legend, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            if (usIpa.isNotEmpty()) {
                val styledIpa = buildAnnotatedString {
                    append(usIpa)
                    markedUsSounds.findAll(usIpa).forEach { match ->
                        val primary = match.value.first() == 'ˈ'
                        addStyle(
                            SpanStyle(
                                color = if (primary) colors.onPrimary else colors.onPrimaryContainer,
                                background = if (primary) colors.primary else colors.primaryContainer,
                                fontWeight = if (primary) FontWeight.Bold else FontWeight.Medium
                            ),
                            match.range.first,
                            match.range.last + 1
                        )
                    }
                }
                Text(
                    text = styledIpa,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    modifier = Modifier.testTag("word_lookup_ipa")
                )
            }
        }
        TtsPlayCircleButton(
            isPlaying = isPlaying,
            isLoading = isLoading,
            contentDescription = if (isPlaying) "停止美音" else "听 $word 美音",
            onClick = onPlay,
            modifier = Modifier.testTag(playTag)
        )
    }
}

@Composable
internal fun WordCardSentence(
    word: String,
    sentence: String,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlay: () -> Unit,
    playTag: String
) {
    if (sentence.isBlank()) return
    val highlight = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    val annotated = remember(sentence, word, highlight) {
        buildAnnotatedString {
            append(sentence)
            WORD_TOKEN_REGEX.findAll(sentence).forEach { match ->
                if (match.value.equals(word, ignoreCase = true)) {
                    addStyle(highlight, match.range.first, match.range.last + 1)
                }
            }
        }
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "来源原句 · 美音",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(annotated, style = MaterialTheme.typography.bodyMedium)
            }
            TtsPlayCircleButton(
                isPlaying = isPlaying,
                isLoading = isLoading,
                contentDescription = if (isPlaying) "停止原句" else "听原句",
                onClick = onPlay,
                modifier = Modifier.testTag(playTag)
            )
        }
    }
}

@Composable
internal fun TtsPlayCircleButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isPlaying) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = CircleShape,
        border = BorderStroke(
            width = 1.dp,
            color = if (isPlaying) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = !isLoading, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
