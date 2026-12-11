package im.kaiye.vocalab.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import im.kaiye.vocalab.data.model.PracticeSession
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalSemanticScoreColors
import im.kaiye.vocalab.ui.theme.OpticalFolioCard
import im.kaiye.vocalab.ui.theme.SemanticScoreColors
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

private fun bandSegmentColor(band: ScoreBand, semantic: SemanticScoreColors): Color = when (band) {
    ScoreBand.NATIVE -> semantic.good
    ScoreBand.EXCELLENT -> semantic.good.copy(alpha = 0.62f)
    ScoreBand.GOOD -> semantic.fair
    ScoreBand.PASS -> semantic.fair.copy(alpha = 0.58f)
    ScoreBand.IMPROVE -> semantic.needsWork
}

/**
 * Secondary-tier Archive Statistics card (T11 / Issue #15), derived solely from ACCENT sessions:
 * 1. Catalog mastery ratio (达标句数 / 总练句数) + 30-day summary
 * 2. 30-day 5-tier ScoreBand stacked bar + per-band session counts
 * 3. Daily average score trend line with 80-point dashed pass line, date X-axis, score Y-axis,
 *    and tap-to-open T14 PracticeSessionDetailBottomSheet (or inline day session picker for multi-session days).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArchiveStatsSection(
    stats: ArchiveStatsSummary,
    onOpenSessionDetail: (PracticeSession) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticScoreColors.current
    var selectedDayKey by remember(stats.dailyTrendPoints) { mutableStateOf<String?>(null) }
    val selectedPoint = remember(stats.dailyTrendPoints, selectedDayKey) {
        stats.dailyTrendPoints.firstOrNull { it.dayKey == selectedDayKey }
    }

    OpticalFolioCard(
        shape = MaterialTheme.shapes.large,
        elevation = 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("archive_stats_section")
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "近 30 天成长档案",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "仅统计口音跟读",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }

            // 1. Catalog mastery & 30-day KPI strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ArchiveMetricColumn(
                    value = "${stats.masteredPhraseCount}/${stats.practicedPhraseCount}",
                    label = "达标/已练句数",
                    subLabel = "教材库 ${stats.totalCatalogPhrases} 句",
                    modifier = Modifier.testTag("archive_mastery_ratio")
                )
                ArchiveMetricColumn(
                    value = "${stats.recentSessionCount} 次",
                    label = "近 30 天跟读"
                )
                ArchiveMetricColumn(
                    value = stats.recentAverageScore?.let { "$it 分" } ?: "—",
                    label = "近 30 天均分"
                )
            }

            if (!stats.hasRecentData) {
                Text(
                    text = "近 30 天暂无口音跟读记录，完成一次跟读打分后将展示五档分布与日均趋势。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                // 2. 30-day ScoreBand 5-tier stacked bar + counts
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("archive_score_band_distribution")
                ) {
                    Text(
                        text = "近 30 天分数五档分布",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val nonZeroBands = stats.scoreBandDistribution.filter { it.count > 0 }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        nonZeroBands.forEach { item ->
                            Box(
                                modifier = Modifier
                                    .weight(item.fraction.coerceAtLeast(0.01f))
                                    .fillMaxHeight()
                                    .background(bandSegmentColor(item.band, semantic))
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        stats.scoreBandDistribution.forEach { item ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(bandSegmentColor(item.band, semantic))
                                )
                                Text(
                                    text = "${item.band.labelZh} ${item.count}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = if (item.count > 0) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                // 3. Daily average score trend chart with 80-point dashed pass line
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("archive_daily_trend_section")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "日均分趋势（虚线 80 达标）",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "点圆点看详情",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }

                    DailyAverageTrendChart(
                        points = stats.dailyTrendPoints,
                        selectedDayKey = selectedDayKey,
                        onPointTap = { point ->
                            selectedDayKey = point.dayKey
                            if (point.daySessions.size == 1) {
                                onOpenSessionDetail(point.representativeSession)
                            }
                        }
                    )

                    if (selectedPoint != null) {
                        SelectedDaySessionsStrip(
                            point = selectedPoint,
                            onOpenSessionDetail = onOpenSessionDetail,
                            onClear = { selectedDayKey = null }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchiveMetricColumn(
    value: String,
    label: String,
    subLabel: String? = null,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold
            ),
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!subLabel.isNullOrBlank()) {
            Text(
                text = subLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

private fun computeTrendPointOffsets(
    points: List<DailyScoreTrendPoint>,
    width: Float,
    height: Float,
    padH: Float,
    padV: Float
): List<Offset> {
    if (points.isEmpty()) return emptyList()
    val usableW = (width - padH * 2f).coerceAtLeast(1f)
    val usableH = (height - padV * 2f).coerceAtLeast(1f)
    return points.mapIndexed { idx, pt ->
        val x = if (points.size == 1) {
            width / 2f
        } else {
            padH + usableW * idx / (points.size - 1).toFloat()
        }
        val normalized = (pt.averageScore.coerceIn(0f, 100f) / 100f)
        val y = padV + usableH * (1f - normalized)
        Offset(x, y)
    }
}

@Composable
private fun DailyAverageTrendChart(
    points: List<DailyScoreTrendPoint>,
    selectedDayKey: String?,
    onPointTap: (DailyScoreTrendPoint) -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val semantic = LocalSemanticScoreColors.current
    val passLineColor = semantic.good
    val dotOutlineColor = MaterialTheme.colorScheme.surfaceContainerLowest

    val yAxisWidth = 28.dp
    val chartHeight = 136.dp
    val padV = 12.dp
    val currentOnPointTap by rememberUpdatedState(onPointTap)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Y-axis score ticks aligned proportionally to Canvas coordinates (100, 80, 60, 0)
            BoxWithConstraints(
                modifier = Modifier
                    .width(yAxisWidth)
                    .fillMaxHeight()
            ) {
                val usableHeight = (maxHeight - padV * 2).coerceAtLeast(1.dp)
                val labelHalfHeight = 7.dp
                listOf(
                    100 to MaterialTheme.colorScheme.outline,
                    PASS_LINE to passLineColor,
                    FLOOR_LINE to MaterialTheme.colorScheme.outline,
                    0 to MaterialTheme.colorScheme.outline
                ).forEach { (tickValue, tickColor) ->
                    val yOffset = padV + usableHeight * (1f - tickValue / 100f) - labelHalfHeight
                    Text(
                        text = "$tickValue",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = if (tickValue == PASS_LINE) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = tickColor,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset(y = yOffset)
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("archive_daily_trend_canvas")
                    .pointerInput(points) {
                        detectTapGestures { tapOffset ->
                            if (points.isEmpty()) return@detectTapGestures
                            val padHPx = 12.dp.toPx()
                            val padVPx = padV.toPx()
                            val offsets = computeTrendPointOffsets(
                                points = points,
                                width = size.width.toFloat(),
                                height = size.height.toFloat(),
                                padH = padHPx,
                                padV = padVPx
                            )
                            val hitRadiusPx = 30.dp.toPx()
                            var bestIdx = -1
                            var bestDist = Float.MAX_VALUE
                            offsets.forEachIndexed { idx, ptOffset ->
                                val dist = hypot(
                                    tapOffset.x - ptOffset.x,
                                    tapOffset.y - ptOffset.y
                                )
                                if (dist < bestDist) {
                                    bestDist = dist
                                    bestIdx = idx
                                }
                            }
                            if (bestIdx in points.indices && bestDist <= hitRadiusPx) {
                                currentOnPointTap(points[bestIdx])
                            }
                        }
                    }
            ) {
                val padH = 12.dp.toPx()
                val padVPx = padV.toPx()
                val usableH = (size.height - padVPx * 2f).coerceAtLeast(1f)

                // Horizontal grid lines at 0, 60, 100
                listOf(0f, FLOOR_LINE / 100f, 1f).forEach { frac ->
                    val y = padVPx + usableH * (1f - frac)
                    drawLine(
                        color = gridColor.copy(alpha = 0.45f),
                        start = Offset(padH, y),
                        end = Offset(size.width - padH, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // 80-point pass dashed reference line
                val passY = padVPx + usableH * (1f - PASS_LINE / 100f)
                drawLine(
                    color = passLineColor.copy(alpha = 0.8f),
                    start = Offset(padH, passY),
                    end = Offset(size.width - padH, passY),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                )

                val offsets = computeTrendPointOffsets(
                    points = points,
                    width = size.width,
                    height = size.height,
                    padH = padH,
                    padV = padVPx
                )

                if (offsets.size >= 2) {
                    val linePath = Path().apply {
                        moveTo(offsets.first().x, offsets.first().y)
                        for (i in 1 until offsets.size) {
                            val prev = offsets[i - 1]
                            val curr = offsets[i]
                            val ctrlX = (prev.x + curr.x) * 0.5f
                            cubicTo(ctrlX, prev.y, ctrlX, curr.y, curr.x, curr.y)
                        }
                    }
                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(offsets.last().x, padVPx + usableH)
                        lineTo(offsets.first().x, padVPx + usableH)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(primary.copy(alpha = 0.16f), Color.Transparent),
                            startY = padVPx,
                            endY = padVPx + usableH
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = primary,
                        style = Stroke(
                            width = 2.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                offsets.forEachIndexed { idx, pt ->
                    val isSelected = points[idx].dayKey == selectedDayKey
                    val isLast = idx == offsets.lastIndex
                    val dotColor = when {
                        isSelected -> secondary
                        isLast -> secondary
                        else -> primary
                    }
                    if (isSelected) {
                        drawCircle(
                            color = secondary.copy(alpha = 0.24f),
                            radius = 10.dp.toPx(),
                            center = pt
                        )
                    } else {
                        drawCircle(
                            color = dotColor.copy(alpha = 0.14f),
                            radius = 7.5.dp.toPx(),
                            center = pt
                        )
                    }
                    drawCircle(color = dotOutlineColor, radius = 5.5.dp.toPx(), center = pt)
                    drawCircle(color = dotColor, radius = 3.75.dp.toPx(), center = pt)
                }
            }
        }

        // X-axis date ticks aligned under Canvas
        if (points.isNotEmpty()) {
            val tickLabels = remember(points) { sampleXAxisDateLabels(points, maxTicks = 5) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = yAxisWidth + 6.dp, top = 4.dp),
                horizontalArrangement = if (tickLabels.size == 1) {
                    Arrangement.Center
                } else {
                    Arrangement.SpaceBetween
                }
            ) {
                tickLabels.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = MaterialTheme.colorScheme.outline,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

private fun sampleXAxisDateLabels(
    points: List<DailyScoreTrendPoint>,
    maxTicks: Int
): List<String> {
    if (points.size <= maxTicks) return points.map { it.dateLabel }
    val indices = LinkedHashSet<Int>(maxTicks)
    val lastIdx = points.lastIndex
    for (step in 0 until maxTicks) {
        val idx = (step * lastIdx.toFloat() / (maxTicks - 1).toFloat()).roundToInt()
            .coerceIn(0, lastIdx)
        indices.add(idx)
    }
    return indices.sorted().map { points[it].dateLabel }
}

@Composable
private fun SelectedDaySessionsStrip(
    point: DailyScoreTrendPoint,
    onOpenSessionDetail: (PracticeSession) -> Unit,
    onClear: () -> Unit
) {
    val semantic = LocalSemanticScoreColors.current

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("archive_selected_day_strip")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${point.dateLabel} · 日均 ${point.roundedScore} 分 · ${point.sessionCount} 条记录",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = onClear,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Text("收起", style = MaterialTheme.typography.labelSmall)
                }
            }

            point.daySessions.forEach { session ->
                val band = scoreBand(session.overallScore)
                val timeLabel = remember(session.createdAt) {
                    val date = session.createdAt?.toDate()
                    if (date != null) {
                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
                    } else {
                        "刚刚"
                    }
                }
                Surface(
                    onClick = { onOpenSessionDetail(session) },
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("archive_day_session_${session.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = semantic.containerColorFor(band.tier),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "${session.overallScore}",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = semantic.colorFor(band.tier),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = session.title.ifBlank { session.targetText },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.outline
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "查看记录详情",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
