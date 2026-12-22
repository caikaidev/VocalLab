package im.kaiye.vocalab.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import im.kaiye.vocalab.ui.theme.opticalElevationShadow
import im.kaiye.vocalab.ui.theme.opticalSpecularBorder
import im.kaiye.vocalab.ui.theme.tactilePressScale

/**
 * Prominent top one-tap primary button for EarTrainingScreen:
 * - Resumes directly from the last checkpoint when idle with checkpoint
 * - Starts default/current playlist when no checkpoint exists
 * - Synchronizes with live playback state to act as Pause / Resume while active
 */
@Composable
fun EarTrainingPrimaryResumeButton(
    controlState: EarTrainingPrimaryControlState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.large
    val containerColor = when {
        !controlState.enabled -> MaterialTheme.colorScheme.surfaceContainerLow
        controlState.isPlaying -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.primary
    }
    val contentColor = when {
        !controlState.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        controlState.isPlaying -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onPrimary
    }
    val iconBadgeBg = when {
        !controlState.enabled -> MaterialTheme.colorScheme.surfaceContainerHigh
        controlState.isPlaying -> MaterialTheme.colorScheme.primary
        else -> contentColor.copy(alpha = 0.18f)
    }
    val iconTint = when {
        !controlState.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        controlState.isPlaying -> MaterialTheme.colorScheme.onPrimary
        else -> contentColor
    }
    val border = if (controlState.isPlaying) {
        opticalSpecularBorder(
            width = 0.9.dp,
            accentHighlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        )
    } else {
        opticalSpecularBorder(width = 0.85.dp)
    }

    Surface(
        onClick = onClick,
        enabled = controlState.enabled,
        interactionSource = interactionSource,
        color = containerColor,
        contentColor = contentColor,
        shape = shape,
        border = border,
        modifier = modifier
            .fillMaxWidth()
            .opticalElevationShadow(
                shape = shape,
                elevation = if (controlState.enabled) 4.dp else 0.dp,
                surfaceColor = containerColor,
                accentTint = if (controlState.enabled && !controlState.isPlaying) {
                    MaterialTheme.colorScheme.primary
                } else {
                    null
                }
            )
            .tactilePressScale(interactionSource, pressedScale = 0.98f)
            .testTag("ear_training_primary_resume_button")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(iconBadgeBg)
                ) {
                    Icon(
                        imageVector = if (controlState.isPlaying) {
                            Icons.Rounded.Pause
                        } else {
                            Icons.Rounded.PlayArrow
                        },
                        contentDescription = if (controlState.isPlaying) "暂停磨耳朵" else "开始磨耳朵",
                        tint = iconTint,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = controlState.headline,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ear_training_primary_resume_title")
                        )
                        controlState.badgeText?.let { badge ->
                            Surface(
                                color = if (controlState.isPlaying) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                } else {
                                    contentColor.copy(alpha = 0.16f)
                                },
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (controlState.isPlaying) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        contentColor
                                    },
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    controlState.detail?.let { detail ->
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium
                            ),
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("ear_training_primary_resume_detail")
                        )
                    }
                    Text(
                        text = controlState.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = if (controlState.enabled) 0.78f else 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("ear_training_primary_resume_subtitle")
                    )
                }
            }

            if (controlState.showProgress) {
                // Inset inside the card padding so the rounded track never meets the clipped corners.
                LinearProgressIndicator(
                    progress = { controlState.progressFraction },
                    color = if (controlState.isPlaying) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        contentColor.copy(alpha = 0.92f)
                    },
                    trackColor = if (controlState.isPlaying) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    } else {
                        contentColor.copy(alpha = 0.24f)
                    },
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .testTag("ear_training_primary_resume_progress")
                )
            }
        }
    }
}

/**
 * Single-line quick entry bar on AccentStudioScreen paired with TodayReviewEntryBar.
 * Navigates directly to EarTrainingScreen and auto-starts playback when idle/paused.
 * Renders nothing when [entryState.visible] is false.
 */
@Composable
fun EarTrainingQuickResumeEntryBar(
    entryState: EarTrainingQuickResumeEntryState,
    onResumeEarTraining: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!entryState.visible) return

    Surface(
        onClick = onResumeEarTraining,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.large,
        border = opticalSpecularBorder(width = 0.9.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("ear_training_quick_resume_entry_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Headphones,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = entryState.label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("ear_training_quick_resume_entry_label")
            )
            Icon(
                imageVector = if (entryState.isPlaying) {
                    Icons.AutoMirrored.Rounded.ArrowForward
                } else {
                    Icons.Rounded.PlayArrow
                },
                contentDescription = if (entryState.isPlaying) "查看磨耳朵播放" else "继续磨耳朵播放",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
