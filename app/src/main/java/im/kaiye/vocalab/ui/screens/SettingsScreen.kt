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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderDelete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.BuildConfig
import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.core.ApiConnectionState
import im.kaiye.vocalab.core.GptLiveConfig
import im.kaiye.vocalab.core.LiveEngine
import im.kaiye.vocalab.core.AppThemeMode
import im.kaiye.vocalab.core.DEFAULT_MONTHLY_COST_CAP_USD
import im.kaiye.vocalab.core.RelayBaseUrlValidation
import im.kaiye.vocalab.core.ServiceProfileType
import im.kaiye.vocalab.core.ServiceProfilesConfig
import im.kaiye.vocalab.core.exceedsAccountHardCapHint
import im.kaiye.vocalab.core.formatUsdCap
import im.kaiye.vocalab.core.formatUsdSpent
import im.kaiye.vocalab.core.parseMonthlyCostCapInput
import im.kaiye.vocalab.core.validateRelayBaseUrl
import im.kaiye.vocalab.data.audio.DEFAULT_TTS_CACHE_MAX_BYTES
import im.kaiye.vocalab.data.audio.formatCacheSize
import im.kaiye.vocalab.data.model.AccentType
import im.kaiye.vocalab.data.model.TtsEngineMode
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.ui.ApiKeyTestState
import im.kaiye.vocalab.ui.SyncState
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.components.ApiChannelStatusCard
import im.kaiye.vocalab.ui.components.ApiKeyBindingBottomSheet
import im.kaiye.vocalab.ui.components.ServiceProfilesCard
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.OpticalFolioCard
import im.kaiye.vocalab.ui.theme.OpticalSlidingSegmentedControl

private const val SETTINGS_ACCOUNT_GROUP_INDEX = 0
private const val SETTINGS_COST_GROUP_INDEX = 3

@Composable
fun SettingsScreen(
    userDisplayName: String,
    userEmail: String,
    viewModel: VocaLabViewModel,
    onOpenQuotaLedger: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onSelectThemeMode: (AppThemeMode) -> Unit = {},
    isAnonymousAccount: Boolean = false,
    linkingGoogleAccount: Boolean = false,
    linkGoogleAccountError: String? = null,
    onLinkGoogleAccount: () -> Unit = {},
    onDismissLinkGoogleAccountError: () -> Unit = {}
) {
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val apiConnection by viewModel.apiConnectionState.collectAsStateWithLifecycle()
    val gptLiveConfig by viewModel.gptLiveConfigState.collectAsStateWithLifecycle()
    val serviceProfiles by viewModel.serviceProfiles.collectAsStateWithLifecycle()
    val keyTestState by viewModel.apiKeyTestState.collectAsStateWithLifecycle()
    val textProfileTestState by viewModel.textProfileTestState.collectAsStateWithLifecycle()
    val ttsProfileTestState by viewModel.ttsProfileTestState.collectAsStateWithLifecycle()
    val syncSaveError by viewModel.syncSaveError.collectAsStateWithLifecycle()
    val syncRetrying by viewModel.syncRetrying.collectAsStateWithLifecycle()
    val audioCacheSizeBytes by viewModel.ttsAudioCacheSizeBytes.collectAsStateWithLifecycle()
    val importedPhrases by viewModel.importedPhrases.collectAsStateWithLifecycle()
    val usageSummary by viewModel.usageSummary.collectAsStateWithLifecycle()
    val monthlyCostCapUsd by viewModel.monthlyCostCapUsd.collectAsStateWithLifecycle()
    val openCostCapEditorRequest by viewModel.openCostCapEditorRequest.collectAsStateWithLifecycle()
    val openApiKeyBindingRequest by viewModel.openApiKeyBindingRequest.collectAsStateWithLifecycle()
    val syncErrorMessage = syncSaveError ?: (sessionsState as? SyncState.Error)?.message

    SettingsScreenContent(
        userDisplayName = userDisplayName,
        userEmail = userEmail,
        settings = settings,
        apiConnection = apiConnection,
        keyTestState = keyTestState,
        syncErrorMessage = syncErrorMessage,
        syncRetrying = syncRetrying,
        audioCacheSizeBytes = audioCacheSizeBytes,
        monthCostUsd = usageSummary.monthCostUsd,
        monthlyCostCapUsd = monthlyCostCapUsd,
        openCostCapEditorRequest = openCostCapEditorRequest,
        onConsumeCostCapEditorRequest = { viewModel.consumeCostCapEditorRequest() },
        openApiKeyBindingRequest = openApiKeyBindingRequest,
        onConsumeApiKeyBindingRequest = { viewModel.consumeApiKeyBindingRequest() },
        onRetryCloudSync = { viewModel.retryCloudSync() },
        onResetApiKeyTestState = { viewModel.resetApiKeyTestState() },
        onSelectRouteMode = { viewModel.selectAiRouteMode(it) },
        gptLiveConfig = gptLiveConfig,
        onSelectLiveEngine = { viewModel.selectLiveEngine(it) },
        onSaveGptLiveConnection = { baseUrl, apiKey ->
            viewModel.saveGptLiveConnection(baseUrl, apiKey)
        },
        onClearGptLiveApiKey = { viewModel.clearGptLiveApiKey() },
        onSaveInAppKey = { viewModel.saveInAppApiKey(it) },
        onClearInAppKey = { viewModel.clearInAppApiKey() },
        onVerifyKey = { viewModel.verifyApiKey(it) },
        serviceProfiles = serviceProfiles,
        onSaveRelayConfig = { baseUrl, token -> viewModel.saveTextRelayConfig(baseUrl, token) },
        onSaveTextProfile = { baseUrl, apiKey, model, relayToken ->
            viewModel.saveTextProfile(baseUrl, apiKey, model, relayToken)
        },
        onSetLinkTtsToText = { viewModel.setLinkTtsToText(it) },
        onSaveTtsLinkedModel = { viewModel.saveTtsLinkedModel(it) },
        onSaveTtsProfile = { baseUrl, apiKey, model, relayToken ->
            viewModel.saveTtsProfile(baseUrl, apiKey, model, relayToken)
        },
        textProfileTestState = textProfileTestState,
        ttsProfileTestState = ttsProfileTestState,
        onTestTextProfile = { viewModel.testServiceProfileConnection(ServiceProfileType.TEXT) },
        onTestTtsProfile = { viewModel.testServiceProfileConnection(ServiceProfileType.TTS) },
        onSwitchAccent = { viewModel.switchAccent(it) },
        onSwitchTtsEngine = { viewModel.switchTtsEngine(it) },
        onUpdateMonthlyCostCapUsd = { viewModel.updateMonthlyCostCapUsd(it) },
        onOpenQuotaLedger = onOpenQuotaLedger,
        onClearTtsAudioCache = { viewModel.clearTtsAudioCache() },
        importedPhraseCount = importedPhrases.size,
        onClearImportedPhrases = { viewModel.clearAllImportedPhrases() },
        onSignOut = onSignOut,
        themeMode = themeMode,
        onSelectThemeMode = onSelectThemeMode,
        isAnonymousAccount = isAnonymousAccount,
        linkingGoogleAccount = linkingGoogleAccount,
        linkGoogleAccountError = linkGoogleAccountError,
        onLinkGoogleAccount = onLinkGoogleAccount,
        onDismissLinkGoogleAccountError = onDismissLinkGoogleAccountError,
        modifier = modifier
    )
}

@Composable
internal fun SettingsScreenContent(
    userDisplayName: String,
    userEmail: String,
    settings: UserSettings,
    apiConnection: ApiConnectionState,
    keyTestState: ApiKeyTestState,
    syncErrorMessage: String?,
    syncRetrying: Boolean,
    audioCacheSizeBytes: Long,
    monthCostUsd: Double,
    monthlyCostCapUsd: Double,
    openCostCapEditorRequest: Int,
    onConsumeCostCapEditorRequest: () -> Unit,
    openApiKeyBindingRequest: Int = 0,
    onConsumeApiKeyBindingRequest: () -> Unit = {},
    onRetryCloudSync: () -> Unit,
    onResetApiKeyTestState: () -> Unit,
    onSelectRouteMode: (AiRouteMode) -> Unit,
    gptLiveConfig: GptLiveConfig = GptLiveConfig(),
    onSelectLiveEngine: (LiveEngine) -> Unit = {},
    onSaveGptLiveConnection: (String, String) -> Unit = { _, _ -> },
    onClearGptLiveApiKey: () -> Unit = {},
    onSaveInAppKey: (String) -> Unit,
    onClearInAppKey: () -> Unit,
    onVerifyKey: (String?) -> Unit,
    onSwitchAccent: (AccentType) -> Unit,
    onSwitchTtsEngine: (TtsEngineMode) -> Unit,
    onUpdateMonthlyCostCapUsd: (Double) -> Unit,
    onOpenQuotaLedger: () -> Unit,
    onClearTtsAudioCache: () -> Unit,
    onSignOut: () -> Unit,
    serviceProfiles: ServiceProfilesConfig = ServiceProfilesConfig(),
    onSaveRelayConfig: (String, String) -> RelayBaseUrlValidation = { baseUrl, _ ->
        validateRelayBaseUrl(baseUrl)
    },
    onSaveTextProfile: (String, String, String, String?) -> RelayBaseUrlValidation = { baseUrl, _, _, _ ->
        validateRelayBaseUrl(baseUrl)
    },
    onSetLinkTtsToText: (Boolean) -> Unit = {},
    onSaveTtsLinkedModel: (String) -> Unit = {},
    onSaveTtsProfile: (String, String, String, String?) -> RelayBaseUrlValidation = { baseUrl, _, _, _ ->
        validateRelayBaseUrl(baseUrl)
    },
    textProfileTestState: ApiKeyTestState = ApiKeyTestState.Idle,
    ttsProfileTestState: ApiKeyTestState = ApiKeyTestState.Idle,
    onTestTextProfile: () -> Unit = {},
    onTestTtsProfile: () -> Unit = {},
    importedPhraseCount: Int = 0,
    onClearImportedPhrases: () -> Unit = {},
    appVersionLabel: String = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onSelectThemeMode: (AppThemeMode) -> Unit = {},
    isAnonymousAccount: Boolean = false,
    linkingGoogleAccount: Boolean = false,
    linkGoogleAccountError: String? = null,
    onLinkGoogleAccount: () -> Unit = {},
    onDismissLinkGoogleAccountError: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var showKeyBindingSheet by remember { mutableStateOf(false) }
    var showAnonymousSignOutDialog by remember { mutableStateOf(false) }

    if (showAnonymousSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showAnonymousSignOutDialog = false },
            title = { Text("退出后数据将无法找回") },
            text = {
                Text(
                    text = "当前是匿名账号（Key 直连 / 中转登录）。退出登录后再次登录会生成新的匿名账号，" +
                        "本账号下的全部练习记录、复习进度和额度账单都将永久无法访问，也无法找回；" +
                        "尚未同步到云端的记录也会一并丢失。\n\n" +
                        "建议先绑定 Google 账号：绑定后数据完整保留，换机或重装后用 Google 登录即可找回。"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAnonymousSignOutDialog = false
                        onLinkGoogleAccount()
                    },
                    enabled = !linkingGoogleAccount,
                    modifier = Modifier.testTag("anonymous_sign_out_link_google_button")
                ) {
                    Text("先绑定 Google 账号")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { showAnonymousSignOutDialog = false },
                        modifier = Modifier.testTag("anonymous_sign_out_cancel_button")
                    ) {
                        Text("取消")
                    }
                    TextButton(
                        onClick = {
                            showAnonymousSignOutDialog = false
                            onSignOut()
                        },
                        modifier = Modifier.testTag("anonymous_sign_out_confirm_button")
                    ) {
                        Text("仍要退出", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            modifier = Modifier.testTag("anonymous_sign_out_warning_dialog")
        )
    }
    var showCostCapDialog by remember { mutableStateOf(false) }
    var showClearImportedDialog by remember { mutableStateOf(false) }

    LaunchedEffect(openCostCapEditorRequest) {
        if (openCostCapEditorRequest > 0) {
            listState.scrollToItem(SETTINGS_COST_GROUP_INDEX)
            showCostCapDialog = true
            onConsumeCostCapEditorRequest()
        }
    }

    LaunchedEffect(openApiKeyBindingRequest) {
        if (openApiKeyBindingRequest > 0) {
            listState.scrollToItem(SETTINGS_ACCOUNT_GROUP_INDEX)
            showKeyBindingSheet = true
            onConsumeApiKeyBindingRequest()
        }
    }

    if (showCostCapDialog) {
        MonthlyCostCapDialog(
            monthSpentUsd = monthCostUsd,
            currentCapUsd = monthlyCostCapUsd,
            onDismiss = { showCostCapDialog = false },
            onSave = { newCapUsd ->
                onUpdateMonthlyCostCapUsd(newCapUsd)
                showCostCapDialog = false
            }
        )
    }

    if (showClearImportedDialog) {
        AlertDialog(
            onDismissRequest = { showClearImportedDialog = false },
            title = { Text("清空全部导入语料") },
            text = {
                Text(
                    text = "确定清空全部 $importedPhraseCount 条导入语料吗？此操作不可撤销，内置语料与已有练习记录不受影响。"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearImportedDialog = false
                        onClearImportedPhrases()
                    },
                    modifier = Modifier.testTag("confirm_clear_imported_phrases_button")
                ) {
                    Text("确认清空")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearImportedDialog = false }) {
                    Text("取消")
                }
            },
            modifier = Modifier.testTag("clear_imported_phrases_confirm_dialog")
        )
    }

    if (showKeyBindingSheet) {
        ApiKeyBindingBottomSheet(
            connectionState = apiConnection,
            testState = keyTestState,
            onDismiss = {
                showKeyBindingSheet = false
                onResetApiKeyTestState()
            },
            onSelectRouteMode = onSelectRouteMode,
            onSaveInAppKey = onSaveInAppKey,
            onClearInAppKey = onClearInAppKey,
            onVerifyKey = onVerifyKey,
            serviceProfiles = serviceProfiles,
            onSaveRelayConfig = onSaveRelayConfig
        )
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // ① 账号与连接
        item(key = "settings_group_account") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_group_account"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SettingsGroupHeader(title = "账号与连接")

                OpticalFolioCard(
                    elevation = 2.5.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = "用户头像",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = userDisplayName.ifBlank { "VocaLab 学习者" },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (userEmail.isNotBlank()) {
                                    Text(
                                        text = userEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_sync_status_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (syncErrorMessage != null) {
                                        Icons.Rounded.CloudOff
                                    } else {
                                        Icons.Rounded.CloudDone
                                    },
                                    contentDescription = if (syncErrorMessage != null) "云端同步异常" else "云端同步正常",
                                    tint = if (syncErrorMessage != null) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = syncErrorMessage ?: "云端同步正常",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (syncErrorMessage != null) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (syncErrorMessage != null) {
                                TextButton(
                                    onClick = onRetryCloudSync,
                                    enabled = !syncRetrying,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text(if (syncRetrying) "重试中…" else "重试")
                                }
                            }
                        }

                        if (isAnonymousAccount) {
                            AnonymousAccountUpgradeSection(
                                linking = linkingGoogleAccount,
                                errorMessage = linkGoogleAccountError,
                                onLinkGoogleAccount = onLinkGoogleAccount,
                                onDismissError = onDismissLinkGoogleAccountError
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (isAnonymousAccount) {
                                    showAnonymousSignOutDialog = true
                                } else {
                                    onSignOut()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "退出登录",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("退出登录")
                        }
                    }
                }

                ApiChannelStatusCard(
                    connectionState = apiConnection,
                    onOpenBindingSheet = { showKeyBindingSheet = true },
                    serviceProfiles = serviceProfiles
                )

                ServiceProfilesCard(
                    serviceProfiles = serviceProfiles,
                    onSaveTextProfile = onSaveTextProfile,
                    onSetLinkTtsToText = onSetLinkTtsToText,
                    onSaveTtsLinkedModel = onSaveTtsLinkedModel,
                    onSaveTtsProfile = onSaveTtsProfile,
                    textConnectionTestState = textProfileTestState,
                    ttsConnectionTestState = ttsProfileTestState,
                    onTestTextProfile = onTestTextProfile,
                    onTestTtsProfile = onTestTtsProfile
                )
            }
        }

        // 外观主题
        item(key = "settings_group_appearance") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_group_appearance"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SettingsGroupHeader(title = "外观")

                OpticalFolioCard(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "显示模式",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when (themeMode) {
                                    AppThemeMode.SYSTEM -> "当前自动跟随系统深浅色切换"
                                    AppThemeMode.LIGHT -> "当前固定为浅色日光宣纸画廊"
                                    AppThemeMode.DARK -> "当前固定为深色黑曜石声学室"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OpticalSlidingSegmentedControl(
                            items = AppThemeMode.entries,
                            selectedItem = themeMode,
                            onSelect = onSelectThemeMode,
                            labelProvider = { it.labelZh },
                            itemTagProvider = { "theme_mode_option_${it.code}" },
                            itemWidth = null,
                            height = 42.dp,
                            containerTag = "theme_mode_toggle_row",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // ② 语音
        item(key = "settings_group_voice") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_group_voice"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SettingsGroupHeader(title = "语音")

                OpticalFolioCard(
                    elevation = 2.5.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "语音引擎与口音偏好",
                            style = MaterialTheme.typography.titleMedium
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "默认基准口音",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                AccentType.entries.forEachIndexed { idx, accent ->
                                    SegmentedButton(
                                        selected = settings.accentEnum == accent,
                                        onClick = { onSwitchAccent(accent) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = idx,
                                            count = AccentType.entries.size
                                        )
                                    ) {
                                        Text(accent.labelZh, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "示范朗读引擎",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tts_engine_toggle_row")
                            ) {
                                TtsEngineMode.entries.forEachIndexed { idx, engine ->
                                    SegmentedButton(
                                        selected = settings.ttsEngineEnum == engine,
                                        onClick = { onSwitchTtsEngine(engine) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = idx,
                                            count = TtsEngineMode.entries.size
                                        ),
                                        modifier = Modifier.testTag("tts_engine_option_${engine.code}")
                                    ) {
                                        Text(
                                            text = when (engine) {
                                                TtsEngineMode.GEMINI_TTS -> "Gemini TTS"
                                                TtsEngineMode.CF_RELAY -> "CF 中转"
                                                TtsEngineMode.DEVICE_TTS -> "系统本地"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Gemini 3.1 Flash TTS 音色最自然；CF 中转经自有 Worker 合成，不消耗 Gemini 额度；系统本地零网络零额度。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "跟读评分引擎",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("scoring_engine_toggle_row")
                            ) {
                                AiRouteMode.entries.forEachIndexed { idx, mode ->
                                    SegmentedButton(
                                        selected = apiConnection.routeMode == mode,
                                        onClick = { onSelectRouteMode(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = idx,
                                            count = AiRouteMode.entries.size
                                        ),
                                        modifier = Modifier.testTag("scoring_engine_option_${mode.code}")
                                    ) {
                                        Text(
                                            text = when (mode) {
                                                AiRouteMode.FIREBASE_AI_LOGIC -> "Firebase AI"
                                                AiRouteMode.AI_STUDIO_KEY -> "AI Studio"
                                                AiRouteMode.CF_TRANSCRIBE -> "CF 识别"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Firebase AI / AI Studio 提供四维发音评分；CF 识别为临时模式，经自有 Worker 转写并计算可懂度，不消耗 Gemini 额度。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "实时对话引擎",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("live_engine_toggle_row")
                            ) {
                                LiveEngine.entries.forEachIndexed { idx, engine ->
                                    SegmentedButton(
                                        selected = gptLiveConfig.engine == engine,
                                        onClick = { onSelectLiveEngine(engine) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = idx,
                                            count = LiveEngine.entries.size
                                        ),
                                        modifier = Modifier.testTag("live_engine_option_${engine.code}")
                                    ) {
                                        Text(
                                            text = engine.labelZh,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Gemini Live 走 Firebase 路线并计入月度费用；GPT Live 走自有 CPA 中继，费用以上游为准，应用内不计费，不自动调用 Gemini 复盘。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (gptLiveConfig.engine == LiveEngine.GPT) {
                                var gptBaseUrlInput by remember(gptLiveConfig.baseUrl) {
                                    mutableStateOf(gptLiveConfig.baseUrl)
                                }
                                var gptApiKeyInput by remember { mutableStateOf("") }
                                OutlinedTextField(
                                    value = gptBaseUrlInput,
                                    onValueChange = { gptBaseUrlInput = it },
                                    label = { Text("CPA 地址") },
                                    placeholder = { Text("https://ai.example.com") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("gpt_live_base_url_input")
                                )
                                OutlinedTextField(
                                    value = gptApiKeyInput,
                                    onValueChange = { gptApiKeyInput = it },
                                    label = {
                                        Text(
                                            if (gptLiveConfig.hasApiKey) {
                                                "CPA Key（已保存 ${gptLiveConfig.maskedKeyPreview}，留空不改）"
                                            } else {
                                                "CPA Key"
                                            }
                                        )
                                    },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("gpt_live_api_key_input")
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = {
                                            onSaveGptLiveConnection(gptBaseUrlInput, gptApiKeyInput)
                                            gptApiKeyInput = ""
                                        },
                                        modifier = Modifier.testTag("gpt_live_save_button")
                                    ) {
                                        Text("保存 GPT Live 连接")
                                    }
                                    if (gptLiveConfig.hasApiKey) {
                                        OutlinedButton(
                                            onClick = onClearGptLiveApiKey,
                                            modifier = Modifier.testTag("gpt_live_clear_key_button")
                                        ) {
                                            Text("清除 Key")
                                        }
                                    }
                                }
                                Text(
                                    text = "地址与 Key 只保存在本机，不同步云端。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // ③ 费用
        item(key = "settings_group_cost") {
            val isCostCapReached = monthCostUsd >= monthlyCostCapUsd
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_group_cost"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SettingsGroupHeader(title = "费用")

                OpticalFolioCard(
                    elevation = 2.5.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            onClick = { showCostCapDialog = true },
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(
                                1.dp,
                                if (isCostCapReached) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_monthly_cost_cap_entry")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isCostCapReached) {
                                                MaterialTheme.colorScheme.errorContainer
                                            } else {
                                                MaterialTheme.colorScheme.primaryContainer
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AttachMoney,
                                        contentDescription = "月度费用上限",
                                        tint = if (isCostCapReached) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "月度费用上限",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "当月已用 ${formatUsdSpent(monthCostUsd)} / 上限 ${formatUsdCap(monthlyCostCapUsd)}" +
                                            if (isCostCapReached) "（已达上限）" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isCostCapReached) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.testTag("settings_monthly_cost_cap_summary")
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "调整月度费用上限",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = onOpenQuotaLedger,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_quota_ledger_entry")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AccountBalanceWallet,
                                        contentDescription = "额度与费用明细",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "额度与费用明细",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "查看 API Token 消耗、月度预算与计费单价",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "打开额度与费用明细",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // ④ 存储
        item(key = "settings_group_storage") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_group_storage"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SettingsGroupHeader(title = "存储")

                OpticalFolioCard(
                    elevation = 2.5.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_audio_cache_section")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "音频缓存",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "离线音频缓存",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "当前占用 ${formatCacheSize(audioCacheSizeBytes)} / ${formatCacheSize(DEFAULT_TTS_CACHE_MAX_BYTES)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("settings_audio_cache_usage")
                            )
                        }
                        TextButton(
                            onClick = onClearTtsAudioCache,
                            enabled = audioCacheSizeBytes > 0L,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.testTag("settings_clear_audio_cache_button")
                        ) {
                            Text("清除音频缓存")
                        }
                    }
                }

                OpticalFolioCard(
                    elevation = 2.5.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_imported_phrases_section")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderDelete,
                                contentDescription = "导入语料",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "导入语料",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (importedPhraseCount > 0) {
                                    "已导入 $importedPhraseCount 条本地语料"
                                } else {
                                    "暂无导入语料"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("settings_imported_phrases_count")
                            )
                        }
                        TextButton(
                            onClick = { showClearImportedDialog = true },
                            enabled = importedPhraseCount > 0,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.testTag("settings_clear_imported_phrases_button")
                        ) {
                            Text("清空全部导入")
                        }
                    }
                }
            }
        }

        // ⑤ 关于
        item(key = "settings_group_about") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_group_about"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SettingsGroupHeader(title = "关于")

                OpticalFolioCard(
                    elevation = 2.5.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = "关于 VocaLab",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "VocaLab",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "版本 $appVersionLabel",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("settings_about_version")
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun SettingsGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun MonthlyCostCapDialog(
    monthSpentUsd: Double,
    currentCapUsd: Double,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    val initialText = remember(currentCapUsd) {
        val asLong = currentCapUsd.toLong()
        if (currentCapUsd == asLong.toDouble()) asLong.toString() else currentCapUsd.toString()
    }
    var inputText by remember(currentCapUsd) { mutableStateOf(initialText) }
    val parsedCap = parseMonthlyCostCapInput(inputText)
    val isInvalid = parsedCap == null
    val showAccountHardCapWarning = parsedCap != null && exceedsAccountHardCapHint(parsedCap)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("月度费用上限") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "当月已用 ${formatUsdSpent(monthSpentUsd)} / 当前上限 ${formatUsdCap(currentCapUsd)}（按本地自然月汇总，跨月自动清零）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { raw ->
                        if (raw.count { it == '.' } <= 1 && raw.all { it.isDigit() || it == '.' }) {
                            inputText = raw.take(10)
                        }
                    },
                    label = { Text("月度上限 (USD)") },
                    prefix = { Text("$") },
                    singleLine = true,
                    isError = isInvalid,
                    supportingText = {
                        when {
                            isInvalid -> Text(
                                text = "请输入大于 0 的美元数值（默认 ${formatUsdCap(DEFAULT_MONTHLY_COST_CAP_USD)}）",
                                color = MaterialTheme.colorScheme.error
                            )
                            showAccountHardCapWarning -> Text(
                                text = "账号侧硬上限为 $10，超出部分会被账号拦截",
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("monthly_cost_cap_hard_limit_hint")
                            )
                            else -> Text(
                                text = "当月累计费用达到上限后将暂停全部 AI 生成，纯本地与已缓存内容不受影响"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("monthly_cost_cap_input")
                )
                if (parsedCap != DEFAULT_MONTHLY_COST_CAP_USD) {
                    TextButton(
                        onClick = { inputText = DEFAULT_MONTHLY_COST_CAP_USD.toLong().toString() },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.testTag("monthly_cost_cap_reset_default_button")
                    ) {
                        Text("恢复默认 ${formatUsdCap(DEFAULT_MONTHLY_COST_CAP_USD)}")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsedCap != null) {
                        onSave(parsedCap)
                    }
                },
                enabled = !isInvalid,
                modifier = Modifier.testTag("monthly_cost_cap_save_button")
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
        modifier = Modifier.testTag("monthly_cost_cap_dialog")
    )
}

@Composable
private fun AnonymousAccountUpgradeSection(
    linking: Boolean,
    errorMessage: String?,
    onLinkGoogleAccount: () -> Unit,
    onDismissError: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("anonymous_account_upgrade_section")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "当前为匿名账号",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = "练习记录和账单只属于这次匿名登录，退出登录、卸载或换机后无法找回。绑定 Google 账号后数据会完整保留。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            if (errorMessage != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("link_google_account_error")
                    )
                    TextButton(onClick = onDismissError) {
                        Text("知道了")
                    }
                }
            }
            Button(
                onClick = onLinkGoogleAccount,
                enabled = !linking,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("link_google_account_button")
            ) {
                Text(if (linking) "正在绑定…" else "绑定 Google 账号（保留数据）")
            }
        }
    }
}
