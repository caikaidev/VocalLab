package com.example.ui.components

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AiRouteMode
import com.example.core.ApiConnectionState
import com.example.core.KeySource
import com.example.ui.ApiKeyTestState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSemanticScoreColors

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
    modifier: Modifier = Modifier
) {
    val semantic = LocalSemanticScoreColors.current
    val isDirectRoute = connectionState.routeMode == AiRouteMode.AI_STUDIO_KEY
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
                        text = if (isDirectRoute) "AI Studio Key 直连" else "Firebase AI 通道",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        color = if (isDirectRoute) semantic.fairContainer else semantic.goodContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = connectionState.routeMode.badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isDirectRoute) semantic.fair else semantic.good,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = when {
                        isDirectActive -> "${connectionState.keySource.labelZh} · ${connectionState.maskedKeyPreview}"
                        isDirectRoute -> "未绑定 Key · 调用走你自己的 AI Studio 额度"
                        connectionState.keySource != KeySource.NONE -> "授权登录（当前生效）· 调用走开发者项目额度 · 已存本地密钥 ${connectionState.maskedKeyPreview}"
                        else -> "授权登录（当前生效）· 调用走开发者项目额度"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiKeyBindingBottomSheet(
    connectionState: ApiConnectionState,
    testState: ApiKeyTestState,
    onDismiss: () -> Unit,
    onSelectRouteMode: (AiRouteMode) -> Unit,
    onSaveInAppKey: (String) -> Unit,
    onClearInAppKey: () -> Unit,
    onVerifyKey: (String?) -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val clipboard = LocalClipboardManager.current
    val semantic = LocalSemanticScoreColors.current

    var keyDraft by remember { mutableStateOf("") }
    var showKeyText by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                            text = "正在向 Gemini API 验证密钥连通性…",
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
                                contentDescription = "验证通过",
                                tint = semantic.good,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "密钥验证成功（延迟 ${testState.latencyMs}ms）。",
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onVerifyKey(keyDraft.ifBlank { null }) },
                    enabled = testState !is ApiKeyTestState.Testing &&
                        (keyDraft.isNotBlank() || connectionState.keySource != KeySource.NONE),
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
                        }
                    },
                    enabled = keyDraft.isNotBlank() || connectionState.keySource != KeySource.NONE,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_api_key_button")
                ) {
                    Text(if (keyDraft.isNotBlank()) "保存密钥" else "切换至直连")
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

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
