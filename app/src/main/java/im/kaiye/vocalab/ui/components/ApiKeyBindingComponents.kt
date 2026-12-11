package im.kaiye.vocalab.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import im.kaiye.vocalab.core.INVALID_CREDENTIAL_MESSAGE
import im.kaiye.vocalab.core.isValidCredential
import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.core.ApiConnectionState
import im.kaiye.vocalab.core.DEFAULT_TEXT_MODEL
import im.kaiye.vocalab.core.DEFAULT_TTS_MODEL
import im.kaiye.vocalab.core.KeySource
import im.kaiye.vocalab.core.OFFICIAL_GEMINI_API_ORIGIN
import im.kaiye.vocalab.core.RelayBaseUrlValidation
import im.kaiye.vocalab.core.ServiceProfilesConfig
import im.kaiye.vocalab.core.validateRelayBaseUrl
import im.kaiye.vocalab.ui.ApiKeyTestState
import im.kaiye.vocalab.ui.theme.JetBrainsMonoFontFamily
import im.kaiye.vocalab.ui.theme.LocalSemanticScoreColors

@Composable
fun PublicKeyOnboardingCard(
    onGoFillKey: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .testTag("public_key_onboarding_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "公开版使用你自己的 AI Studio Key 调用 AI，额度走你自己的账号",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "可在 aistudio.google.com 免费申请",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("public_key_onboarding_dismiss_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭引导",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                FilledTonalButton(
                    onClick = onGoFillKey,
                    modifier = Modifier.testTag("public_key_onboarding_go_button")
                ) {
                    Text("去填写 Key")
                }
            }
        }
    }
}

@Composable
fun ApiChannelStatusCard(
    connectionState: ApiConnectionState,
    onOpenBindingSheet: () -> Unit,
    serviceProfiles: ServiceProfilesConfig = ServiceProfilesConfig(),
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticScoreColors.current
    val isDirectRoute = connectionState.routeMode == AiRouteMode.AI_STUDIO_KEY
    val isCfTranscribeRoute = connectionState.routeMode == AiRouteMode.CF_TRANSCRIBE
    val isDirectActive = connectionState.isDirectKeyReady

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isDirectActive) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            }
        ),
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (isDirectActive) {
                            semantic.goodContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isDirectRoute) Icons.Rounded.Key else Icons.Rounded.Link,
                    contentDescription = "AI 通道状态",
                    tint = if (isDirectActive) semantic.good else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = when {
                            isCfTranscribeRoute -> "CF 识别（临时评分）"
                            isDirectRoute -> "AI Studio Key 直连"
                            else -> "Firebase AI 通道"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        color = when {
                            isCfTranscribeRoute -> MaterialTheme.colorScheme.tertiaryContainer
                            isDirectRoute -> semantic.fairContainer
                            else -> semantic.goodContainer
                        },
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = connectionState.routeMode.badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                isCfTranscribeRoute -> MaterialTheme.colorScheme.onTertiaryContainer
                                isDirectRoute -> semantic.fair
                                else -> semantic.good
                            },
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = when {
                        isCfTranscribeRoute -> "仅跟读转写算可懂度 · 不消耗 Gemini 额度"
                        isDirectActive -> "${connectionState.keySource.labelZh} · ${connectionState.maskedKeyPreview}"
                        isDirectRoute -> "未绑定 Key · 调用走你自己的 AI Studio 额度"
                        connectionState.keySource != KeySource.NONE -> "授权登录（当前生效）· 调用走开发者项目额度 · 已存本地密钥 ${connectionState.maskedKeyPreview}"
                        else -> "授权登录（当前生效）· 调用走开发者项目额度"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (serviceProfiles.text.hasCustomBaseUrl) {
                    Text(
                        text = "自定义中转：${serviceProfiles.text.baseUrl}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("api_channel_relay_summary")
                    )
                }
            }

            FilledTonalButton(
                onClick = onOpenBindingSheet,
                modifier = Modifier.testTag("open_api_key_binding_button")
            ) {
                Text("管理")
            }
        }
    }
}

@Composable
fun ServiceProfilesCard(
    serviceProfiles: ServiceProfilesConfig,
    onSaveTextProfile: (baseUrl: String, apiKey: String, model: String, relayToken: String?) -> RelayBaseUrlValidation,
    onSetLinkTtsToText: (Boolean) -> Unit,
    onSaveTtsLinkedModel: (String) -> Unit,
    onSaveTtsProfile: (baseUrl: String, apiKey: String, model: String, relayToken: String?) -> RelayBaseUrlValidation,
    textConnectionTestState: ApiKeyTestState = ApiKeyTestState.Idle,
    ttsConnectionTestState: ApiKeyTestState = ApiKeyTestState.Idle,
    onTestTextProfile: () -> Unit = {},
    onTestTtsProfile: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val semantic = LocalSemanticScoreColors.current

    var textBaseUrlDraft by remember(serviceProfiles.text.baseUrl) {
        mutableStateOf(serviceProfiles.text.baseUrl)
    }
    var textApiKeyDraft by remember(serviceProfiles.text.apiKey) {
        mutableStateOf(serviceProfiles.text.apiKey)
    }
    var textModelDraft by remember(serviceProfiles.text.model) {
        mutableStateOf(serviceProfiles.text.model)
    }
    var textRelayTokenDraft by remember(serviceProfiles.text.relayToken) {
        mutableStateOf(serviceProfiles.text.relayToken.orEmpty())
    }
    var showTextApiKey by remember { mutableStateOf(false) }
    var showTextRelayToken by remember { mutableStateOf(false) }
    var textBaseUrlError by remember { mutableStateOf<String?>(null) }
    var textSavedNotice by remember { mutableStateOf<String?>(null) }

    var ttsBaseUrlDraft by remember(serviceProfiles.tts.baseUrl) {
        mutableStateOf(serviceProfiles.tts.baseUrl)
    }
    var ttsApiKeyDraft by remember(serviceProfiles.tts.apiKey) {
        mutableStateOf(serviceProfiles.tts.apiKey)
    }
    var ttsModelDraft by remember(serviceProfiles.tts.model) {
        mutableStateOf(serviceProfiles.tts.model)
    }
    var ttsRelayTokenDraft by remember(serviceProfiles.tts.relayToken) {
        mutableStateOf(serviceProfiles.tts.relayToken.orEmpty())
    }
    var showTtsApiKey by remember { mutableStateOf(false) }
    var showTtsRelayToken by remember { mutableStateOf(false) }
    var ttsBaseUrlError by remember { mutableStateOf<String?>(null) }
    var ttsSavedNotice by remember { mutableStateOf<String?>(null) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .testTag("service_profiles_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Section 1: 文本模型（评分/对话）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("text_profile_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "文本模型（评分/对话）",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "用于发音评分、对话教练与查词（仅直连路线生效，留空使用官方默认端点与模型）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = textBaseUrlDraft,
                    onValueChange = {
                        textBaseUrlDraft = it
                        textBaseUrlError = null
                        textSavedNotice = null
                    },
                    label = { Text("端点地址（可选）") },
                    placeholder = { Text("默认：$OFFICIAL_GEMINI_API_ORIGIN") },
                    singleLine = true,
                    isError = textBaseUrlError != null,
                    supportingText = {
                        if (textBaseUrlError != null) {
                            Text(
                                text = textBaseUrlError.orEmpty(),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("text_profile_base_url_error")
                            )
                        } else {
                            Text("留空默认官方端点 $OFFICIAL_GEMINI_API_ORIGIN")
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("text_profile_base_url_input")
                )

                OutlinedTextField(
                    value = textApiKeyDraft,
                    onValueChange = {
                        textApiKeyDraft = it.trim()
                        textSavedNotice = null
                    },
                    label = { Text("API Key") },
                    placeholder = { Text("AIza...（仅存本机）") },
                    supportingText = { Text(API_KEY_OPTIONAL_FOR_CF_RELAY_HINT) },
                    singleLine = true,
                    visualTransformation = if (showTextApiKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        Row {
                            IconButton(
                                onClick = {
                                    val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                    if (pasted.isNotEmpty()) {
                                        textApiKeyDraft = pasted
                                        textSavedNotice = null
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = "粘贴文本 API Key"
                                )
                            }
                            IconButton(onClick = { showTextApiKey = !showTextApiKey }) {
                                Icon(
                                    imageVector = if (showTextApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showTextApiKey) "隐藏密钥" else "显示密钥"
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("text_profile_api_key_input")
                )

                OutlinedTextField(
                    value = textModelDraft,
                    onValueChange = {
                        textModelDraft = it
                        textSavedNotice = null
                    },
                    label = { Text("模型名（可选）") },
                    placeholder = { Text("默认：$DEFAULT_TEXT_MODEL") },
                    supportingText = { Text("留空默认 $DEFAULT_TEXT_MODEL") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("text_profile_model_input")
                )

                OutlinedTextField(
                    value = textRelayTokenDraft,
                    onValueChange = {
                        textRelayTokenDraft = it
                        textSavedNotice = null
                    },
                    label = { Text("中转令牌（可选）") },
                    placeholder = { Text("对应 x-relay-token，无需可留空") },
                    singleLine = true,
                    visualTransformation = if (showTextRelayToken) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showTextRelayToken = !showTextRelayToken }) {
                            Icon(
                                imageVector = if (showTextRelayToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showTextRelayToken) "隐藏中转令牌" else "显示中转令牌"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("text_profile_relay_token_input")
                )

                textSavedNotice?.let { notice ->
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.good,
                        modifier = Modifier.testTag("text_profile_saved_notice")
                    )
                }

                ProfileConnectionTestResultBanner(
                    testState = textConnectionTestState,
                    testTag = "text_profile_test_result"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            when (
                                val result = onSaveTextProfile(
                                    textBaseUrlDraft,
                                    textApiKeyDraft,
                                    textModelDraft,
                                    textRelayTokenDraft.trim().ifEmpty { null }
                                )
                            ) {
                                is RelayBaseUrlValidation.Invalid -> {
                                    textBaseUrlError = result.messageZh
                                    textSavedNotice = null
                                }
                                is RelayBaseUrlValidation.Valid -> {
                                    textBaseUrlDraft = result.normalizedBaseUrl
                                    textApiKeyDraft = textApiKeyDraft.trim()
                                    textModelDraft = textModelDraft.trim()
                                    textRelayTokenDraft = textRelayTokenDraft.trim()
                                    textBaseUrlError = null
                                    textSavedNotice = "文本模型配置已保存并立即生效"
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_text_profile_button")
                    ) {
                        Text("保存文本配置", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = onTestTextProfile,
                        enabled = textConnectionTestState !is ApiKeyTestState.Testing,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("test_text_profile_button")
                    ) {
                        Text("测试连接", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // Section 2: 朗读 TTS
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tts_profile_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "朗读 TTS",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "与文本配置共用连接",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "开启时复用文本的端点、API Key 与中转令牌",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = serviceProfiles.linkTtsToText,
                        onCheckedChange = { linked ->
                            ttsBaseUrlError = null
                            ttsSavedNotice = null
                            onSetLinkTtsToText(linked)
                        },
                        modifier = Modifier.testTag("link_tts_to_text_switch")
                    )
                }

                if (!serviceProfiles.linkTtsToText) {
                    OutlinedTextField(
                        value = ttsBaseUrlDraft,
                        onValueChange = {
                            ttsBaseUrlDraft = it
                            ttsBaseUrlError = null
                            ttsSavedNotice = null
                        },
                        label = { Text("TTS 端点地址（可选）") },
                        placeholder = { Text("默认：$OFFICIAL_GEMINI_API_ORIGIN") },
                        singleLine = true,
                        isError = ttsBaseUrlError != null,
                        supportingText = {
                            if (ttsBaseUrlError != null) {
                                Text(
                                    text = ttsBaseUrlError.orEmpty(),
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.testTag("tts_profile_base_url_error")
                                )
                            } else {
                                Text("留空默认官方端点 $OFFICIAL_GEMINI_API_ORIGIN")
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tts_profile_base_url_input")
                    )

                    OutlinedTextField(
                        value = ttsApiKeyDraft,
                        onValueChange = {
                            ttsApiKeyDraft = it.trim()
                            ttsSavedNotice = null
                        },
                        label = { Text("TTS API Key") },
                        placeholder = { Text("AIza...（独立于文本配置，仅存本机）") },
                        singleLine = true,
                        visualTransformation = if (showTtsApiKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            Row {
                                IconButton(
                                    onClick = {
                                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                        if (pasted.isNotEmpty()) {
                                            ttsApiKeyDraft = pasted
                                            ttsSavedNotice = null
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentPaste,
                                        contentDescription = "粘贴 TTS API Key"
                                    )
                                }
                                IconButton(onClick = { showTtsApiKey = !showTtsApiKey }) {
                                    Icon(
                                        imageVector = if (showTtsApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showTtsApiKey) "隐藏密钥" else "显示密钥"
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tts_profile_api_key_input")
                    )

                    OutlinedTextField(
                        value = ttsRelayTokenDraft,
                        onValueChange = {
                            ttsRelayTokenDraft = it
                            ttsSavedNotice = null
                        },
                        label = { Text("TTS 中转令牌（可选）") },
                        placeholder = { Text("对应 x-relay-token，无需可留空") },
                        singleLine = true,
                        visualTransformation = if (showTtsRelayToken) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showTtsRelayToken = !showTtsRelayToken }) {
                                Icon(
                                    imageVector = if (showTtsRelayToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showTtsRelayToken) "隐藏中转令牌" else "显示中转令牌"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tts_profile_relay_token_input")
                    )
                }

                OutlinedTextField(
                    value = ttsModelDraft,
                    onValueChange = {
                        ttsModelDraft = it
                        ttsSavedNotice = null
                    },
                    label = { Text("TTS 模型名（可选）") },
                    placeholder = { Text("默认：$DEFAULT_TTS_MODEL") },
                    supportingText = {
                        Text(
                            if (serviceProfiles.linkTtsToText) {
                                "留空默认 $DEFAULT_TTS_MODEL（端点/Key/令牌跟随文本配置）"
                            } else {
                                "留空默认 $DEFAULT_TTS_MODEL"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tts_profile_model_input")
                )

                ttsSavedNotice?.let { notice ->
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.good,
                        modifier = Modifier.testTag("tts_profile_saved_notice")
                    )
                }

                ProfileConnectionTestResultBanner(
                    testState = ttsConnectionTestState,
                    testTag = "tts_profile_test_result"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (serviceProfiles.linkTtsToText) {
                                ttsModelDraft = ttsModelDraft.trim()
                                ttsBaseUrlError = null
                                onSaveTtsLinkedModel(ttsModelDraft)
                                ttsSavedNotice = "朗读 TTS 模型配置已保存"
                            } else {
                                when (
                                    val result = onSaveTtsProfile(
                                        ttsBaseUrlDraft,
                                        ttsApiKeyDraft,
                                        ttsModelDraft,
                                        ttsRelayTokenDraft.trim().ifEmpty { null }
                                    )
                                ) {
                                    is RelayBaseUrlValidation.Invalid -> {
                                        ttsBaseUrlError = result.messageZh
                                        ttsSavedNotice = null
                                    }
                                    is RelayBaseUrlValidation.Valid -> {
                                        ttsBaseUrlDraft = result.normalizedBaseUrl
                                        ttsApiKeyDraft = ttsApiKeyDraft.trim()
                                        ttsModelDraft = ttsModelDraft.trim()
                                        ttsRelayTokenDraft = ttsRelayTokenDraft.trim()
                                        ttsBaseUrlError = null
                                        ttsSavedNotice = "朗读 TTS 配置已保存并立即生效"
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_tts_profile_button")
                    ) {
                        Text("保存 TTS 配置", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = onTestTtsProfile,
                        enabled = ttsConnectionTestState !is ApiKeyTestState.Testing,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("test_tts_profile_button")
                    ) {
                        Text("测试连接", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

internal const val API_KEY_OPTIONAL_FOR_CF_RELAY_HINT =
    "使用 CF 中转的识别/朗读可不填；调用 Gemini 模型（评分/对话/Gemini 朗读）时才需要。"

@Composable
private fun ProfileConnectionTestResultBanner(
    testState: ApiKeyTestState,
    testTag: String
) {
    val semantic = LocalSemanticScoreColors.current
    when (testState) {
        ApiKeyTestState.Idle -> Unit
        ApiKeyTestState.Testing -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Text(
                    text = "正在测试连接…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        is ApiKeyTestState.Success -> {
            Surface(
                color = semantic.goodContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "连接有效",
                        tint = semantic.good,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (testState.message != null) {
                            "${testState.message}（${testState.latencyMs}ms）"
                        } else {
                            "连接有效（${testState.latencyMs}ms）"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.good
                    )
                }
            }
        }
        is ApiKeyTestState.Failed -> {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            ) {
                Text(
                    text = testState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiKeyBindingBottomSheet(
    connectionState: ApiConnectionState,
    testState: ApiKeyTestState,
    onDismiss: () -> Unit,
    onSelectRouteMode: (AiRouteMode) -> Unit,
    onSaveInAppKey: (String) -> Unit,
    onClearInAppKey: () -> Unit,
    onVerifyKey: (String?) -> Unit,
    serviceProfiles: ServiceProfilesConfig = ServiceProfilesConfig(),
    onSaveRelayConfig: (String, String) -> RelayBaseUrlValidation = { baseUrl, _ ->
        validateRelayBaseUrl(baseUrl)
    },
    onContinueWithRelayOnly: (() -> Unit)? = null
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val clipboard = LocalClipboardManager.current
    val semantic = LocalSemanticScoreColors.current

    var keyDraft by remember { mutableStateOf("") }
    var showKeyText by remember { mutableStateOf(false) }
    var relayBaseUrlDraft by remember(serviceProfiles.text.baseUrl) {
        mutableStateOf(serviceProfiles.text.baseUrl)
    }
    var relayTokenDraft by remember(serviceProfiles.text.relayToken) {
        mutableStateOf(serviceProfiles.text.relayToken.orEmpty())
    }
    var showRelayToken by remember { mutableStateOf(false) }
    var relayValidationError by remember { mutableStateOf<String?>(null) }
    var relaySavedNotice by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "AI 请求通道与 API Key",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "可在下方保存个人 AI Studio API Key（仅存于本机私有存储，不参与云备份、绝不上传服务器），并随时在上方切换请求通道。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Route Mode Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "请求通道 · ${connectionState.routeMode.labelZh}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_route_mode_selector")
                ) {
                    AiRouteMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = connectionState.routeMode == mode,
                            onClick = { onSelectRouteMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = AiRouteMode.entries.size
                            )
                        ) {
                            Text(
                                text = mode.badgeLabel,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Text(
                    text = "Firebase AI（自用推荐）：调用走开发者项目额度",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("firebase_route_quota_hint")
                )
                Text(
                    text = "AI Studio Key 直连（公开版默认）：调用走你自己的 AI Studio 额度",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("direct_key_quota_hint")
                )
                Text(
                    text = "CF 识别（临时评分）：跟读走自有 Worker /transcribe，仅算可懂度、不消耗 Gemini 额度",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("cf_transcribe_route_hint")
                )
            }

            // Current Key Source Status
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "当前密钥状态：${connectionState.keySource.labelZh}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (connectionState.maskedKeyPreview.isNotBlank()) {
                        Text(
                            text = "已绑定密钥：${connectionState.maskedKeyPreview}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Paste / Enter Key Input
            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it.trim() },
                label = { Text("粘贴 AI Studio API Key (AIza...)") },
                placeholder = { Text("输入或点击右侧一键粘贴") },
                isError = !isValidCredential(keyDraft),
                supportingText = { Text(if (isValidCredential(keyDraft)) API_KEY_OPTIONAL_FOR_CF_RELAY_HINT else INVALID_CREDENTIAL_MESSAGE) },
                singleLine = true,
                visualTransformation = if (showKeyText) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    Row {
                        IconButton(
                            onClick = {
                                val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                if (pasted.isNotEmpty()) {
                                    keyDraft = pasted
                                }
                            },
                            modifier = Modifier.testTag("paste_api_key_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = "从剪贴板粘贴 API Key"
                            )
                        }
                        IconButton(onClick = { showKeyText = !showKeyText }) {
                            Icon(
                                imageVector = if (showKeyText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showKeyText) "隐藏密钥" else "显示密钥"
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("api_key_input_field")
            )

            // Test Result Banner
            when (testState) {
                ApiKeyTestState.Idle -> Unit
                ApiKeyTestState.Testing -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = "正在测试连接…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is ApiKeyTestState.Success -> {
                    Surface(
                        color = semantic.goodContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "连接有效",
                                tint = semantic.good,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (testState.message != null) {
                                    "${testState.message}（延迟 ${testState.latencyMs}ms）"
                                } else {
                                    "连接有效（延迟 ${testState.latencyMs}ms）"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.good
                            )
                        }
                    }
                }
                is ApiKeyTestState.Failed -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = testState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            // Action Buttons
            val hasCustomRelayConfig = serviceProfiles.text.hasCustomRelayConfig
            val canContinueWithRelayOnly =
                keyDraft.isBlank() &&
                    connectionState.keySource == KeySource.NONE &&
                    hasCustomRelayConfig &&
                    onContinueWithRelayOnly != null
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onVerifyKey(keyDraft.ifBlank { null }) },
                    enabled = testState !is ApiKeyTestState.Testing &&
                        (keyDraft.isNotBlank() || connectionState.keySource != KeySource.NONE || hasCustomRelayConfig),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("verify_api_key_button")
                ) {
                    Text("测试连通性")
                }

                Button(
                    onClick = {
                        if (keyDraft.isNotBlank()) {
                            onSaveInAppKey(keyDraft)
                            keyDraft = ""
                        } else if (connectionState.keySource != KeySource.NONE) {
                            onSelectRouteMode(AiRouteMode.AI_STUDIO_KEY)
                            onDismiss()
                        } else if (canContinueWithRelayOnly) {
                            onContinueWithRelayOnly?.invoke()
                        }
                    },
                    enabled = isValidCredential(keyDraft) && (keyDraft.isNotBlank() ||
                        connectionState.keySource != KeySource.NONE ||
                        (canContinueWithRelayOnly && testState !is ApiKeyTestState.Testing)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_api_key_button")
                ) {
                    Text(
                        when {
                            keyDraft.isNotBlank() -> "保存密钥"
                            canContinueWithRelayOnly -> "仅用中转进入"
                            else -> "切换至直连"
                        }
                    )
                }
            }

            if (connectionState.hasInAppKey) {
                OutlinedButton(
                    onClick = onClearInAppKey,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("clear_api_key_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "清除本机保存的密钥",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("清除本机粘贴的 API Key")
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // Custom Relay Config (Direct Route Only)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("relay_config_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "自定义中转（CF Worker · 仅直连路线生效）",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                OutlinedTextField(
                    value = relayBaseUrlDraft,
                    onValueChange = {
                        relayBaseUrlDraft = it
                        relayValidationError = null
                        relaySavedNotice = null
                    },
                    label = { Text("自定义中转地址（可选）") },
                    placeholder = { Text("https://your-worker.workers.dev") },
                    singleLine = true,
                    isError = relayValidationError != null,
                    supportingText = {
                        if (relayValidationError != null) {
                            Text(
                                text = relayValidationError.orEmpty(),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("relay_base_url_error")
                            )
                        } else {
                            Text("留空 = 官方端点 $OFFICIAL_GEMINI_API_ORIGIN 直连")
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("relay_base_url_input")
                )

                OutlinedTextField(
                    value = relayTokenDraft,
                    onValueChange = {
                        relayTokenDraft = it
                        relaySavedNotice = null
                    },
                    label = { Text("中转令牌（可选）") },
                    placeholder = { Text("对应请求头 x-relay-token，无需令牌可留空") },
                    singleLine = true,
                    visualTransformation = if (showRelayToken) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showRelayToken = !showRelayToken }) {
                            Icon(
                                imageVector = if (showRelayToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showRelayToken) "隐藏中转令牌" else "显示中转令牌"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("relay_token_input")
                )

                relaySavedNotice?.let { notice ->
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.good,
                        modifier = Modifier.testTag("relay_config_saved_notice")
                    )
                }

                FilledTonalButton(
                    onClick = {
                        when (val result = onSaveRelayConfig(relayBaseUrlDraft, relayTokenDraft)) {
                            is RelayBaseUrlValidation.Invalid -> {
                                relayValidationError = result.messageZh
                                relaySavedNotice = null
                            }
                            is RelayBaseUrlValidation.Valid -> {
                                relayBaseUrlDraft = result.normalizedBaseUrl
                                relayTokenDraft = relayTokenDraft.trim()
                                relayValidationError = null
                                relaySavedNotice = if (result.normalizedBaseUrl.isNotEmpty()) {
                                    "自定义中转配置已保存并立即生效"
                                } else {
                                    "已恢复官方端点直连"
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_relay_config_button")
                ) {
                    Text("保存中转配置")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
