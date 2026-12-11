package im.kaiye.vocalab.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.data.model.CurrencyMode
import im.kaiye.vocalab.data.model.UsageLog
import im.kaiye.vocalab.data.model.UsageOperation
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.ui.SyncState
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.components.ApiChannelStatusCard
import im.kaiye.vocalab.ui.components.ApiKeyBindingBottomSheet
import im.kaiye.vocalab.ui.components.SevenDayUsageChart
import im.kaiye.vocalab.ui.components.formatCompactTokens
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalSemanticScoreColors
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotaLedgerScreen(
    viewModel: VocaLabViewModel,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val summary by viewModel.usageSummary.collectAsStateWithLifecycle()
    val logsState by viewModel.usageLogsState.collectAsStateWithLifecycle()
    val apiConnection by viewModel.apiConnectionState.collectAsStateWithLifecycle()
    val serviceProfiles by viewModel.serviceProfiles.collectAsStateWithLifecycle()
    val keyTestState by viewModel.apiKeyTestState.collectAsStateWithLifecycle()

    var showPricingSheet by remember { mutableStateOf(false) }
    var showKeyBindingSheet by remember { mutableStateOf(false) }

    if (showPricingSheet) {
        PricingConfigBottomSheet(
            settings = settings,
            onDismiss = { showPricingSheet = false },
            onSave = { updated ->
                viewModel.updateSettings(updated)
                showPricingSheet = false
            }
        )
    }

    if (showKeyBindingSheet) {
        ApiKeyBindingBottomSheet(
            connectionState = apiConnection,
            testState = keyTestState,
            onDismiss = {
                showKeyBindingSheet = false
                viewModel.resetApiKeyTestState()
            },
            onSelectRouteMode = { viewModel.selectAiRouteMode(it) },
            onSaveInAppKey = { viewModel.saveInAppApiKey(it) },
            onClearInAppKey = { viewModel.clearInAppApiKey() },
            onVerifyKey = { viewModel.verifyApiKey(it) },
            serviceProfiles = serviceProfiles,
            onSaveRelayConfig = { baseUrl, token -> viewModel.saveTextRelayConfig(baseUrl, token) }
        )
    }

    val budgetRatio = if (settings.monthlyBudgetUsd > 0.0) {
        (summary.monthCostUsd / settings.monthlyBudgetUsd).toFloat().coerceIn(0f, 1f)
    } else 0f
    val semantic = LocalSemanticScoreColors.current
    val budgetBarColor = when {
        budgetRatio >= 0.95f -> semantic.needsWork
        budgetRatio >= 0.75f -> semantic.fair
        else -> MaterialTheme.colorScheme.primary
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 0. Quick AI Studio Key Binding Card
        item {
            ApiChannelStatusCard(
                connectionState = apiConnection,
                onOpenBindingSheet = { showKeyBindingSheet = true },
                serviceProfiles = serviceProfiles
            )
        }

        // 1. Currency Switcher & Pricing Tune Action
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.testTag("currency_toggle_row")
                ) {
                    CurrencyMode.entries.forEachIndexed { idx, cur ->
                        SegmentedButton(
                            selected = settings.currencyEnum == cur,
                            onClick = {
                                if (settings.currencyEnum != cur) {
                                    viewModel.updateSettings(settings.copy(currency = cur.code))
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = CurrencyMode.entries.size
                            ),
                            modifier = Modifier.testTag("currency_${cur.code.lowercase()}")
                        ) {
                            Text("${cur.symbol} ${cur.code}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                FilledTonalButton(
                    onClick = { showPricingSheet = true },
                    modifier = Modifier.testTag("open_pricing_config_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "费率与预算设置",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("单价与预算")
                }
            }
        }

        // 2. Hero Quota & Cost Overview Card
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column {
                            Text(
                                text = "本月累计费用",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = settings.formatCost(summary.monthCostUsd),
                                style = MaterialTheme.typography.displayMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${formatCompactTokens(summary.monthTokens)} tokens · ${summary.totalCalls} 次调用",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = "今日",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                                Text(
                                    text = settings.formatCost(summary.todayCostUsd),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "${formatCompactTokens(summary.todayTokens)} tok",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Monthly Budget Progress
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "月度预算 (${(budgetRatio * 100).toInt()}%)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "上限 ${settings.formatCost(settings.monthlyBudgetUsd)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(budgetRatio)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(budgetBarColor)
                            )
                        }
                        Text(
                            text = "单次平均 ${settings.formatCost(summary.avgCostPerCallUsd)} · 按真实 usageMetadata 核算",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        }

        // 3. 7-Day Trend Chart & Feature Breakdown
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "近 7 日额度消耗走势",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (summary.lastSevenDays.isNotEmpty()) {
                        SevenDayUsageChart(
                            points = summary.lastSevenDays,
                            settings = settings
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BreakdownChip(
                            title = "口音打分",
                            costText = settings.formatCost(summary.scoringCostUsd),
                            modifier = Modifier.weight(1f)
                        )
                        BreakdownChip(
                            title = "情景对话",
                            costText = settings.formatCost(summary.dialogueCostUsd),
                            modifier = Modifier.weight(1f)
                        )
                        BreakdownChip(
                            title = "Gemini TTS",
                            costText = settings.formatCost(summary.ttsCostUsd),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 4. Real-Time Ledger Header
        item {
            Text(
                text = "实时 API 调用账单流水",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        when (val state = logsState) {
            is SyncState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
            is SyncState.Error -> {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            is SyncState.Ready -> {
                if (state.data.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountBalanceWallet,
                                    contentDescription = "暂无消耗记录",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "还没有 API 消耗记录",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "完成一次口音跟读、情景对话或听一次 Gemini TTS 示范后，实时 Token 与费用流水将自动同步到这里。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(state.data, key = { it.id }) { log ->
                        UsageLogRowCard(
                            log = log,
                            settings = settings,
                            onDelete = { viewModel.deleteUsageLog(log.id) }
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun BreakdownChip(
    title: String,
    costText: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.small,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = costText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun UsageLogRowCard(
    log: UsageLog,
    settings: UserSettings,
    onDelete: () -> Unit
) {
    val icon = when (log.operationEnum) {
        UsageOperation.ACCENT_SCORING -> Icons.Rounded.GraphicEq
        UsageOperation.DIALOGUE_TURN -> Icons.Rounded.Forum
        UsageOperation.GEMINI_TTS -> Icons.AutoMirrored.Rounded.VolumeUp
    }
    val timeText = remember(log.createdAt) {
        val date = log.createdAt?.toDate()
        if (date != null) {
            SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(date)
        } else {
            "刚刚"
        }
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = log.operationEnum.labelZh,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = log.label.ifBlank { log.operationEnum.labelZh },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = settings.formatCost(log.costUsd),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                Text(
                    text = "${log.modelName} · $timeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "In ${log.promptTokens} · Out ${log.candidatesTokens}" +
                        (if (log.thoughtsTokens > 0) " · Think ${log.thoughtsTokens}" else "") +
                        " · ${"%.1f".format(log.audioSeconds)}s",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.outline
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "删除账单记录",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PricingConfigBottomSheet(
    settings: UserSettings,
    onDismiss: () -> Unit,
    onSave: (UserSettings) -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var budgetText by remember(settings) { mutableStateOf(settings.monthlyBudgetUsd.toString()) }
    var rateText by remember(settings) { mutableStateOf(settings.usdToCnyRate.toString()) }
    var inPriceText by remember(settings) { mutableStateOf(settings.inputPricePer1M.toString()) }
    var outPriceText by remember(settings) { mutableStateOf(settings.outputPricePer1M.toString()) }
    var ttsInText by remember(settings) { mutableStateOf(settings.ttsInputPricePer1M.toString()) }
    var ttsOutText by remember(settings) { mutableStateOf(settings.ttsOutputPricePer1M.toString()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "计费单价与月度预算设置",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "按每百万 Token（USD / 1M tokens）实时核算，修改后将同步至你的云端账号。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumericField(
                    label = "月度预算 (USD)",
                    value = budgetText,
                    onValueChange = { budgetText = it },
                    modifier = Modifier.weight(1f)
                )
                NumericField(
                    label = "USD→CNY 汇率",
                    value = rateText,
                    onValueChange = { rateText = it },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumericField(
                    label = "主模型输入 $/1M",
                    value = inPriceText,
                    onValueChange = { inPriceText = it },
                    modifier = Modifier.weight(1f)
                )
                NumericField(
                    label = "主模型输出 $/1M",
                    value = outPriceText,
                    onValueChange = { outPriceText = it },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumericField(
                    label = "TTS 输入 $/1M",
                    value = ttsInText,
                    onValueChange = { ttsInText = it },
                    modifier = Modifier.weight(1f)
                )
                NumericField(
                    label = "TTS 音频输出 $/1M",
                    value = ttsOutText,
                    onValueChange = { ttsOutText = it },
                    modifier = Modifier.weight(1f)
                )
            }

            Button(
                onClick = {
                    val updated = settings.copy(
                        monthlyBudgetUsd = (budgetText.toDoubleOrNull() ?: settings.monthlyBudgetUsd).coerceIn(0.01, 10000.0),
                        usdToCnyRate = (rateText.toDoubleOrNull() ?: settings.usdToCnyRate).coerceIn(0.1, 100.0),
                        inputPricePer1M = (inPriceText.toDoubleOrNull() ?: settings.inputPricePer1M).coerceIn(0.0, 100.0),
                        outputPricePer1M = (outPriceText.toDoubleOrNull() ?: settings.outputPricePer1M).coerceIn(0.0, 200.0),
                        ttsInputPricePer1M = (ttsInText.toDoubleOrNull() ?: settings.ttsInputPricePer1M).coerceIn(0.0, 100.0),
                        ttsOutputPricePer1M = (ttsOutText.toDoubleOrNull() ?: settings.ttsOutputPricePer1M).coerceIn(0.0, 200.0)
                    )
                    onSave(updated)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_pricing_config_button")
            ) {
                Text("保存并同步云端")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun NumericField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            if (raw.all { it.isDigit() || it == '.' }) {
                onValueChange(raw.take(10))
            }
        },
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
    )
}
