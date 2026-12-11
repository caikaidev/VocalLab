package im.kaiye.vocalab.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import im.kaiye.vocalab.R
import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.core.ApiKeyStoreRuntime
import im.kaiye.vocalab.core.RelayBaseUrlValidation
import im.kaiye.vocalab.core.ServiceProfileRuntime
import im.kaiye.vocalab.core.ServiceProfileType
import im.kaiye.vocalab.core.attemptAutoSignIn
import im.kaiye.vocalab.core.onGoogleSignInClicked
import im.kaiye.vocalab.core.signInAnonymouslyForDirectKey
import im.kaiye.vocalab.data.ai.CONNECTION_TEST_NETWORK_ERROR_MESSAGE
import im.kaiye.vocalab.data.ai.DirectGeminiRestClient
import im.kaiye.vocalab.ui.ApiKeyTestState
import im.kaiye.vocalab.ui.components.ApiKeyBindingBottomSheet
import im.kaiye.vocalab.ui.theme.LocalOpticalSurfaceTokens
import im.kaiye.vocalab.ui.theme.OpticalFolioCard
import im.kaiye.vocalab.ui.theme.OpticalGlassSurface
import im.kaiye.vocalab.ui.theme.opticalSpecularBorder
import im.kaiye.vocalab.ui.theme.studioAmbientCanvas
import im.kaiye.vocalab.ui.theme.tactilePressScale
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val apiKeyStore = remember(appContext) { ApiKeyStoreRuntime.store(appContext) }
    val serviceProfileStore = remember(appContext) { ServiceProfileRuntime.store(appContext) }
    val directClient = remember(serviceProfileStore) {
        DirectGeminiRestClient(
            profileProvider = { type -> serviceProfileStore.resolveProfile(type) }
        )
    }

    val apiConnection by apiKeyStore.state.collectAsStateWithLifecycle()
    val serviceProfiles by serviceProfileStore.config.collectAsStateWithLifecycle()

    var checkingSession by remember { mutableStateOf(true) }
    var signingIn by remember { mutableStateOf(false) }
    var signingInWithKey by remember { mutableStateOf(false) }
    var showKeyBindingSheet by remember { mutableStateOf(false) }
    var keyTestState by remember { mutableStateOf<ApiKeyTestState>(ApiKeyTestState.Idle) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun proceedWithDirectKeySignIn(targetRouteMode: AiRouteMode = AiRouteMode.AI_STUDIO_KEY) {
        signingInWithKey = true
        errorMessage = null
        signInAnonymouslyForDirectKey(
            onAuthSuccess = {
                apiKeyStore.setRouteMode(targetRouteMode)
                signingInWithKey = false
                onAuthSuccess()
            },
            onAuthError = { msg ->
                signingInWithKey = false
                errorMessage = msg
            },
            scope = scope
        )
    }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                checkingSession = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                checkingSession = false
            },
            scope = scope
        )
    }

    if (showKeyBindingSheet) {
        ApiKeyBindingBottomSheet(
            connectionState = apiConnection,
            testState = keyTestState,
            onDismiss = {
                showKeyBindingSheet = false
                keyTestState = ApiKeyTestState.Idle
            },
            onSelectRouteMode = { mode ->
                if (mode == AiRouteMode.AI_STUDIO_KEY && apiKeyStore.getEffectiveApiKey().isNullOrBlank()) {
                    keyTestState = ApiKeyTestState.Failed("请先在下方输入或粘贴你的个人 AI Studio API Key")
                } else {
                    apiKeyStore.setRouteMode(mode)
                }
            },
            onSaveInAppKey = { rawKey ->
                val cleaned = rawKey.trim()
                if (cleaned.length < 20) {
                    keyTestState = ApiKeyTestState.Failed("密钥长度似乎不正确，请确认复制了完整的 AI Studio API Key。")
                } else {
                    apiKeyStore.saveInAppApiKey(cleaned)
                    serviceProfileStore.updateTextApiKey(cleaned)
                    keyTestState = ApiKeyTestState.Idle
                    showKeyBindingSheet = false
                    proceedWithDirectKeySignIn()
                }
            },
            onClearInAppKey = {
                apiKeyStore.clearInAppApiKey()
                serviceProfileStore.updateTextApiKey("")
                keyTestState = ApiKeyTestState.Idle
            },
            onVerifyKey = { candidateKey ->
                val textProfile = serviceProfileStore.resolveProfile(ServiceProfileType.TEXT)
                val keyToTest = candidateKey?.trim()?.ifBlank { null }
                    ?: textProfile.apiKey.ifBlank { null }
                    ?: apiKeyStore.getEffectiveApiKey()
                if (keyToTest.isNullOrBlank() && !textProfile.hasCustomRelayConfig) {
                    keyTestState = ApiKeyTestState.Failed("当前没有可验证的 API Key")
                } else {
                    scope.launch {
                        keyTestState = ApiKeyTestState.Testing
                        directClient.verifyApiKey(apiKey = keyToTest)
                            .onSuccess { result ->
                                keyTestState = ApiKeyTestState.Success(result.latencyMs, result.message)
                            }
                            .onFailure { err ->
                                keyTestState = ApiKeyTestState.Failed(
                                    err.localizedMessage ?: CONNECTION_TEST_NETWORK_ERROR_MESSAGE
                                )
                            }
                    }
                }
            },
            serviceProfiles = serviceProfiles,
            onSaveRelayConfig = { baseUrl, token ->
                val result = serviceProfileStore.saveTextRelayConfig(baseUrl, token)
                if (result is RelayBaseUrlValidation.Valid) {
                    keyTestState = ApiKeyTestState.Idle
                }
                result
            },
            onContinueWithRelayOnly = {
                val textProfile = serviceProfileStore.resolveProfile(ServiceProfileType.TEXT)
                if (!textProfile.hasCustomRelayConfig) {
                    keyTestState = ApiKeyTestState.Failed("请先在下方填写并保存自定义中转地址与中转令牌")
                } else if (keyTestState is ApiKeyTestState.Success) {
                    keyTestState = ApiKeyTestState.Idle
                    showKeyBindingSheet = false
                    proceedWithDirectKeySignIn(AiRouteMode.CF_TRANSCRIBE)
                } else {
                    scope.launch {
                        keyTestState = ApiKeyTestState.Testing
                        directClient.verifyApiKey(apiKey = null)
                            .onSuccess { result ->
                                keyTestState = ApiKeyTestState.Success(result.latencyMs, result.message)
                                showKeyBindingSheet = false
                                proceedWithDirectKeySignIn(AiRouteMode.CF_TRANSCRIBE)
                            }
                            .onFailure { err ->
                                keyTestState = ApiKeyTestState.Failed(
                                    err.localizedMessage ?: CONNECTION_TEST_NETWORK_ERROR_MESSAGE
                                )
                            }
                    }
                }
            }
        )
    }

    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        entrance.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
        )
    }
    val googleBtnInteraction = remember { MutableInteractionSource() }
    val keyBtnInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .studioAmbientCanvas()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 460.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp)
                .graphicsLayer {
                    alpha = 0.25f + 0.75f * entrance.value
                    translationY = (1f - entrance.value) * 18f
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(modifier = Modifier.weight(1f, fill = true))

            // Sculpted optical glass bezel framing the geometric app mark
            OpticalGlassSurface(
                shape = RoundedCornerShape(26.dp),
                containerColor = LocalOpticalSurfaceTokens.current.glassFill,
                elevation = 10.dp,
                borderWidth = 1.dp,
                modifier = Modifier.size(84.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_vocalab_mark_1796378069908),
                        contentDescription = "VocaLab 图标",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(21.dp))
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "VocaLab",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "极简英语口音跟读与情景对话实验室",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(34.dp))

            // Editorial optical folio feature list
            OpticalFolioCard(
                shape = MaterialTheme.shapes.large,
                elevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FeatureItemRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = "逐词口音诊断",
                        subtitle = "录音直传分析，提供 IPA 音标与四维打分"
                    )
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    FeatureItemRow(
                        icon = Icons.Rounded.Forum,
                        title = "真实情景对话",
                        subtitle = "美英双口音自然朗读，每轮附地道替代表达"
                    )
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    FeatureItemRow(
                        icon = Icons.Rounded.AccountBalanceWallet,
                        title = "透明用量账单",
                        subtitle = "按真实 Token 实时计费，练习档案云端同步"
                    )
                }
            }

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1.2f, fill = true))
            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    signingIn = true
                    errorMessage = null
                    onGoogleSignInClicked(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = {
                            signingIn = false
                            onAuthSuccess()
                        },
                        onAuthError = { msg ->
                            signingIn = false
                            errorMessage = msg
                        },
                        scope = scope,
                        onAuthCancelled = {
                            signingIn = false
                        }
                    )
                },
                enabled = !signingIn && !signingInWithKey && !checkingSession,
                interactionSource = googleBtnInteraction,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .tactilePressScale(googleBtnInteraction, pressedScale = 0.97f)
                    .testTag("google_sign_in_button")
            ) {
                if (signingIn || checkingSession) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (checkingSession) "正在恢复会话…" else "正在连接 Google…",
                        style = MaterialTheme.typography.labelLarge
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Login,
                        contentDescription = "Google 登录图标",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "使用 Google 账号继续",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = {
                    errorMessage = null
                    val existingKey = apiKeyStore.getEffectiveApiKey()
                    val textProfile = serviceProfileStore.resolveProfile(ServiceProfileType.TEXT)
                    if (!existingKey.isNullOrBlank()) {
                        if (!serviceProfileStore.currentConfig().text.hasApiKey) {
                            serviceProfileStore.updateTextApiKey(existingKey)
                        }
                        proceedWithDirectKeySignIn()
                    } else if (textProfile.hasCustomRelayConfig) {
                        proceedWithDirectKeySignIn(AiRouteMode.CF_TRANSCRIBE)
                    } else {
                        keyTestState = ApiKeyTestState.Idle
                        showKeyBindingSheet = true
                    }
                },
                enabled = !signingIn && !signingInWithKey && !checkingSession,
                interactionSource = keyBtnInteraction,
                shape = RoundedCornerShape(50),
                border = opticalSpecularBorder(width = 1.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .tactilePressScale(keyBtnInteraction, pressedScale = 0.97f)
                    .testTag("api_key_sign_in_button")
            ) {
                if (signingInWithKey) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "正在进入直连模式…",
                        style = MaterialTheme.typography.labelLarge
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = "使用 API Key 继续图标",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "使用自己的 API Key 继续",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "自动同步云端练习记录与实时额度账单",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun FeatureItemRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            shape = CircleShape,
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
