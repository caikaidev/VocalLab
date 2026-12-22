package im.kaiye.vocalab.ui.screens

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import im.kaiye.vocalab.core.ServiceProfileStore
import im.kaiye.vocalab.core.ServiceProfileType
import im.kaiye.vocalab.core.INVALID_CREDENTIAL_MESSAGE
import im.kaiye.vocalab.data.ai.DirectGeminiRestClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import im.kaiye.vocalab.BuildConfig
import im.kaiye.vocalab.core.AiRouteMode
import im.kaiye.vocalab.core.ApiConnectionState
import im.kaiye.vocalab.core.KeySource
import im.kaiye.vocalab.core.RelayBaseUrlValidation
import im.kaiye.vocalab.core.ServiceProfilesConfig
import im.kaiye.vocalab.core.validateRelayBaseUrl
import im.kaiye.vocalab.data.model.TtsEngineMode
import im.kaiye.vocalab.data.model.UserSettings
import im.kaiye.vocalab.ui.ApiKeyTestState
import im.kaiye.vocalab.ui.components.ServiceProfilesCard
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val defaultApiConnection = ApiConnectionState(
        routeMode = AiRouteMode.FIREBASE_AI_LOGIC,
        keySource = KeySource.NONE,
        hasInAppKey = false,
        maskedKeyPreview = ""
    )

    @Test
    fun settingsScreen_rendersAllFiveGroupsAndVersionFromBuildConfig() {
        var quotaLedgerOpened = false
        var cacheCleared = false

        composeRule.setContent {
            VocaLabTheme {
                SettingsScreenContent(
                    userDisplayName = "Alice",
                    userEmail = "alice@example.com",
                    settings = UserSettings(),
                    apiConnection = defaultApiConnection,
                    keyTestState = ApiKeyTestState.Idle,
                    syncErrorMessage = null,
                    syncRetrying = false,
                    audioCacheSizeBytes = 2L * 1024L * 1024L,
                    monthCostUsd = 1.25,
                    monthlyCostCapUsd = 6.0,
                    openCostCapEditorRequest = 0,
                    onConsumeCostCapEditorRequest = {},
                    onRetryCloudSync = {},
                    onResetApiKeyTestState = {},
                    onSelectRouteMode = {},
                    onSaveInAppKey = {},
                    onClearInAppKey = {},
                    onVerifyKey = {},
                    onSwitchAccent = {},
                    onSwitchTtsEngine = {},
                    onUpdateMonthlyCostCapUsd = {},
                    onOpenQuotaLedger = { quotaLedgerOpened = true },
                    onClearTtsAudioCache = { cacheCleared = true },
                    onSignOut = {}
                )
            }
        }

        // ① 账号与连接
        composeRule.onNodeWithTag("settings_group_account").assertIsDisplayed()
        composeRule.onNodeWithText("Alice").assertIsDisplayed()
        composeRule.onNodeWithText("云端同步正常").assertIsDisplayed()

        // ② 语音
        composeRule.onNodeWithTag("settings_screen")
            .performScrollToNode(hasTestTag("settings_group_voice"))
        composeRule.onNodeWithTag("settings_group_voice").assertIsDisplayed()
        composeRule.onNodeWithTag("tts_engine_toggle_row").assertIsDisplayed()

        // ③ 费用
        composeRule.onNodeWithTag("settings_screen")
            .performScrollToNode(hasTestTag("settings_group_cost"))
        composeRule.onNodeWithTag("settings_group_cost").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_monthly_cost_cap_summary", useUnmergedTree = true)
            .assertTextContains("$1.25", substring = true)
            .assertTextContains("$6", substring = true)
        composeRule.onNodeWithTag("settings_quota_ledger_entry").performClick()
        assertTrue(quotaLedgerOpened)

        // ④ 存储
        composeRule.onNodeWithTag("settings_screen")
            .performScrollToNode(hasTestTag("settings_group_storage"))
        composeRule.onNodeWithTag("settings_group_storage").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_clear_audio_cache_button").performClick()
        assertTrue(cacheCleared)

        // ⑤ 关于
        composeRule.onNodeWithTag("settings_screen")
            .performScrollToNode(hasTestTag("settings_group_about"))
        composeRule.onNodeWithTag("settings_group_about").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_about_version")
            .assertTextContains("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", substring = true)
    }

    @Test
    fun settingsScreen_deepLinkRequest_opensMonthlyCostCapDialogAndConsumesRequest() {
        var consumedCount = 0

        composeRule.setContent {
            VocaLabTheme {
                SettingsScreenContent(
                    userDisplayName = "Alice",
                    userEmail = "alice@example.com",
                    settings = UserSettings(),
                    apiConnection = defaultApiConnection,
                    keyTestState = ApiKeyTestState.Idle,
                    syncErrorMessage = null,
                    syncRetrying = false,
                    audioCacheSizeBytes = 0L,
                    monthCostUsd = 6.0,
                    monthlyCostCapUsd = 6.0,
                    openCostCapEditorRequest = 1,
                    onConsumeCostCapEditorRequest = { consumedCount += 1 },
                    onRetryCloudSync = {},
                    onResetApiKeyTestState = {},
                    onSelectRouteMode = {},
                    onSaveInAppKey = {},
                    onClearInAppKey = {},
                    onVerifyKey = {},
                    onSwitchAccent = {},
                    onSwitchTtsEngine = {},
                    onUpdateMonthlyCostCapUsd = {},
                    onOpenQuotaLedger = {},
                    onClearTtsAudioCache = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("monthly_cost_cap_dialog").assertIsDisplayed()
        assertEquals(1, consumedCount)
    }

    @Test
    fun settingsScreen_clearImportedPhrases_requiresConfirmationDialog() {
        var clearedImported = false

        composeRule.setContent {
            VocaLabTheme {
                SettingsScreenContent(
                    userDisplayName = "Alice",
                    userEmail = "alice@example.com",
                    settings = UserSettings(),
                    apiConnection = defaultApiConnection,
                    keyTestState = ApiKeyTestState.Idle,
                    syncErrorMessage = null,
                    syncRetrying = false,
                    audioCacheSizeBytes = 0L,
                    monthCostUsd = 0.0,
                    monthlyCostCapUsd = 5.0,
                    openCostCapEditorRequest = 0,
                    onConsumeCostCapEditorRequest = {},
                    onRetryCloudSync = {},
                    onResetApiKeyTestState = {},
                    onSelectRouteMode = {},
                    onSaveInAppKey = {},
                    onClearInAppKey = {},
                    onVerifyKey = {},
                    onSwitchAccent = {},
                    onSwitchTtsEngine = {},
                    onUpdateMonthlyCostCapUsd = {},
                    onOpenQuotaLedger = {},
                    onClearTtsAudioCache = {},
                    onSignOut = {},
                    importedPhraseCount = 3,
                    onClearImportedPhrases = { clearedImported = true }
                )
            }
        }

        composeRule.onNodeWithTag("settings_screen")
            .performScrollToNode(hasTestTag("settings_group_storage"))
        composeRule.onNodeWithTag("settings_imported_phrases_count")
            .assertTextContains("3", substring = true)
        composeRule.onNodeWithTag("settings_clear_imported_phrases_button").performClick()
        composeRule.onNodeWithTag("clear_imported_phrases_confirm_dialog").assertIsDisplayed()
        assertEquals(false, clearedImported)

        composeRule.onNodeWithTag("confirm_clear_imported_phrases_button").performClick()
        assertTrue(clearedImported)
    }

    @Test
    fun settingsSheet_invalidPastedKeyCannotReplaceBoundKey() {
        composeRule.setContent {
            VocaLabTheme {
                SettingsScreenContent(
                    userDisplayName = "Alice",
                    userEmail = "alice@example.com",
                    settings = UserSettings(),
                    apiConnection = defaultApiConnection.copy(keySource = KeySource.IN_APP_LOCAL, hasInAppKey = true, maskedKeyPreview = "••••"),
                    keyTestState = ApiKeyTestState.Idle,
                    syncErrorMessage = null,
                    syncRetrying = false,
                    audioCacheSizeBytes = 0L,
                    monthCostUsd = 0.0,
                    monthlyCostCapUsd = 5.0,
                    openCostCapEditorRequest = 0,
                    onConsumeCostCapEditorRequest = {},
                    onRetryCloudSync = {},
                    onResetApiKeyTestState = {},
                    onSelectRouteMode = {},
                    onSaveInAppKey = { error("Invalid draft reached storage") },
                    onClearInAppKey = {},
                    onVerifyKey = {},
                    onSwitchAccent = {},
                    onSwitchTtsEngine = {},
                    onUpdateMonthlyCostCapUsd = {},
                    onOpenQuotaLedger = {},
                    onClearTtsAudioCache = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.onNodeWithTag("open_api_key_binding_button").performClick()
        composeRule.onNodeWithTag("api_key_input_field").performScrollTo().performTextInput("synthetic\u200Bcredential")
        composeRule.onNodeWithTag("save_api_key_button").assertIsNotEnabled()
        composeRule.onNodeWithText(im.kaiye.vocalab.core.INVALID_CREDENTIAL_MESSAGE).assertExists()
    }

    @Test
    fun settingsScreen_testSavedTextAndLinkedTtsWithoutEditingCredentials() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("settings_saved_cf_probe", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        ServiceProfileStore(prefs).saveTextProfile("https://relay.invalid", "synthetic-key", "", "synthetic-token")
        prefs.edit().putString(im.kaiye.vocalab.core.KEY_TEXT_RELAY_TOKEN, "synthetic\u200Btoken").commit()
        val reopened = ServiceProfileStore(prefs)
        val client = DirectGeminiRestClient(reopened::resolveProfile, OkHttpClient.Builder()
            .addInterceptor { error("Unexpected network request") }.build())
        fun probe(type: ServiceProfileType): ApiKeyTestState {
            val failure = runBlocking { client.testProfileConnection(type) }.exceptionOrNull()
            return ApiKeyTestState.Failed(requireNotNull(failure?.message))
        }
        var textState by mutableStateOf<ApiKeyTestState>(ApiKeyTestState.Idle)
        var ttsState by mutableStateOf<ApiKeyTestState>(ApiKeyTestState.Idle)
        composeRule.setContent {
            VocaLabTheme {
                SettingsScreenContent(
                    userDisplayName = "Alice",
                    userEmail = "alice@example.com",
                    settings = UserSettings(),
                    apiConnection = defaultApiConnection.copy(keySource = KeySource.IN_APP_LOCAL, hasInAppKey = true, maskedKeyPreview = "••••"),
                    keyTestState = ApiKeyTestState.Idle,
                    syncErrorMessage = null,
                    syncRetrying = false,
                    audioCacheSizeBytes = 0L,
                    monthCostUsd = 0.0,
                    monthlyCostCapUsd = 5.0,
                    openCostCapEditorRequest = 0,
                    onConsumeCostCapEditorRequest = {},
                    onRetryCloudSync = {},
                    onResetApiKeyTestState = {},
                    onSelectRouteMode = {},
                    onSaveInAppKey = { error("Invalid draft reached storage") },
                    onClearInAppKey = {},
                    onVerifyKey = {},
                    onSwitchAccent = {},
                    onSwitchTtsEngine = {},
                    onUpdateMonthlyCostCapUsd = {},
                    onOpenQuotaLedger = {},
                    onClearTtsAudioCache = {},
                    serviceProfiles = reopened.currentConfig(),
                    textProfileTestState = textState,
                    ttsProfileTestState = ttsState,
                    onTestTextProfile = { textState = probe(ServiceProfileType.TEXT) },
                    onTestTtsProfile = { ttsState = probe(ServiceProfileType.TTS) },
                    onSignOut = {}
                )
            }
        }

        for (section in listOf("text", "tts")) {
            composeRule.onNodeWithTag("test_${section}_profile_button").performScrollTo().performClick()
            composeRule.onNodeWithTag("${section}_profile_test_result").assertExists()
            val state = if (section == "text") textState else ttsState
            assertEquals(INVALID_CREDENTIAL_MESSAGE, (state as ApiKeyTestState.Failed).message)
        }
    }

    @Test
    fun settingsScreen_apiChannelCardAndSheetShowT51RouteBadgesAndQuotaCopy() {
        composeRule.setContent {
            VocaLabTheme {
                SettingsScreenContent(
                    userDisplayName = "Alice",
                    userEmail = "alice@example.com",
                    settings = UserSettings(),
                    apiConnection = defaultApiConnection,
                    keyTestState = ApiKeyTestState.Idle,
                    syncErrorMessage = null,
                    syncRetrying = false,
                    audioCacheSizeBytes = 0L,
                    monthCostUsd = 0.0,
                    monthlyCostCapUsd = 5.0,
                    openCostCapEditorRequest = 0,
                    onConsumeCostCapEditorRequest = {},
                    onRetryCloudSync = {},
                    onResetApiKeyTestState = {},
                    onSelectRouteMode = {},
                    onSaveInAppKey = {},
                    onClearInAppKey = {},
                    onVerifyKey = {},
                    onSwitchAccent = {},
                    onSwitchTtsEngine = {},
                    onUpdateMonthlyCostCapUsd = {},
                    onOpenQuotaLedger = {},
                    onClearTtsAudioCache = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.onNodeWithText("Firebase AI 通道").assertIsDisplayed()
        composeRule.onNodeWithText("自用推荐").assertIsDisplayed()

        composeRule.onNodeWithTag("open_api_key_binding_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNode(
            hasText(AiRouteMode.FIREBASE_AI_LOGIC.badgeLabel) and
                hasAnyAncestor(hasTestTag("ai_route_mode_selector"))
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText(AiRouteMode.AI_STUDIO_KEY.badgeLabel) and
                hasAnyAncestor(hasTestTag("ai_route_mode_selector"))
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("firebase_route_quota_hint")
            .assertIsDisplayed()
            .assertTextContains("调用走开发者项目额度", substring = true)
        composeRule.onNodeWithTag("direct_key_quota_hint")
            .assertIsDisplayed()
            .assertTextContains("调用走你自己的 AI Studio 额度", substring = true)
    }

    @Test
    fun settingsScreen_openApiKeyBindingRequestOpensSheetAndConsumesRequest() {
        var consumedCount = 0
        composeRule.setContent {
            VocaLabTheme {
                SettingsScreenContent(
                    userDisplayName = "Alice",
                    userEmail = "alice@example.com",
                    settings = UserSettings(),
                    apiConnection = defaultApiConnection.copy(routeMode = AiRouteMode.AI_STUDIO_KEY),
                    keyTestState = ApiKeyTestState.Idle,
                    syncErrorMessage = null,
                    syncRetrying = false,
                    audioCacheSizeBytes = 0L,
                    monthCostUsd = 0.0,
                    monthlyCostCapUsd = 5.0,
                    openCostCapEditorRequest = 0,
                    onConsumeCostCapEditorRequest = {},
                    openApiKeyBindingRequest = 1,
                    onConsumeApiKeyBindingRequest = { consumedCount += 1 },
                    onRetryCloudSync = {},
                    onResetApiKeyTestState = {},
                    onSelectRouteMode = {},
                    onSaveInAppKey = {},
                    onClearInAppKey = {},
                    onVerifyKey = {},
                    onSwitchAccent = {},
                    onSwitchTtsEngine = {},
                    onUpdateMonthlyCostCapUsd = {},
                    onOpenQuotaLedger = {},
                    onClearTtsAudioCache = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_route_mode_selector").assertIsDisplayed()
        assertEquals(1, consumedCount)
    }

    @Test
    fun settingsScreen_relayConfigFieldsValidateInvalidUrlAndSaveValidConfig() {
        var savedBaseUrl: String? = null
        var savedToken: String? = null

        composeRule.setContent {
            VocaLabTheme {
                SettingsScreenContent(
                    userDisplayName = "Alice",
                    userEmail = "alice@example.com",
                    settings = UserSettings(),
                    apiConnection = defaultApiConnection.copy(routeMode = AiRouteMode.AI_STUDIO_KEY),
                    keyTestState = ApiKeyTestState.Idle,
                    syncErrorMessage = null,
                    syncRetrying = false,
                    audioCacheSizeBytes = 0L,
                    monthCostUsd = 0.0,
                    monthlyCostCapUsd = 5.0,
                    openCostCapEditorRequest = 0,
                    onConsumeCostCapEditorRequest = {},
                    onRetryCloudSync = {},
                    onResetApiKeyTestState = {},
                    onSelectRouteMode = {},
                    onSaveInAppKey = {},
                    onClearInAppKey = {},
                    onVerifyKey = {},
                    onSwitchAccent = {},
                    onSwitchTtsEngine = {},
                    onUpdateMonthlyCostCapUsd = {},
                    onOpenQuotaLedger = {},
                    onClearTtsAudioCache = {},
                    onSignOut = {},
                    serviceProfiles = ServiceProfilesConfig(),
                    onSaveRelayConfig = { baseUrl, token ->
                        val result = validateRelayBaseUrl(baseUrl)
                        if (result is RelayBaseUrlValidation.Valid) {
                            savedBaseUrl = result.normalizedBaseUrl
                            savedToken = token.trim()
                        }
                        result
                    }
                )
            }
        }

        composeRule.onNodeWithTag("open_api_key_binding_button").performClick()
        composeRule.waitForIdle()

        // Invalid HTTP URL is intercepted and shows readable error
        composeRule.onNodeWithTag("relay_base_url_input").performScrollTo().performTextInput("http://bad-relay.dev")
        composeRule.onNodeWithTag("save_relay_config_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("relay_base_url_input").performScrollTo()
        composeRule.onNodeWithTag("relay_base_url_error", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(null, savedBaseUrl)
    }

    @Test
    fun settingsScreen_ttsEngineToggle_rendersThreeModesAndSelectsCfRelay() {
        var selectedEngine: TtsEngineMode? = null

        composeRule.setContent {
            VocaLabTheme {
                SettingsScreenContent(
                    userDisplayName = "Alice",
                    userEmail = "alice@example.com",
                    settings = UserSettings(ttsEngine = TtsEngineMode.GEMINI_TTS.code),
                    apiConnection = defaultApiConnection,
                    keyTestState = ApiKeyTestState.Idle,
                    syncErrorMessage = null,
                    syncRetrying = false,
                    audioCacheSizeBytes = 0L,
                    monthCostUsd = 0.0,
                    monthlyCostCapUsd = 5.0,
                    openCostCapEditorRequest = 0,
                    onConsumeCostCapEditorRequest = {},
                    onRetryCloudSync = {},
                    onResetApiKeyTestState = {},
                    onSelectRouteMode = {},
                    onSaveInAppKey = {},
                    onClearInAppKey = {},
                    onVerifyKey = {},
                    onSwitchAccent = {},
                    onSwitchTtsEngine = { selectedEngine = it },
                    onUpdateMonthlyCostCapUsd = {},
                    onOpenQuotaLedger = {},
                    onClearTtsAudioCache = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.onNodeWithTag("settings_screen")
            .performScrollToNode(hasTestTag("settings_group_voice"))
        composeRule.onNodeWithTag("tts_engine_toggle_row").assertIsDisplayed()
        composeRule.onNodeWithText("Gemini TTS").assertIsDisplayed()
        composeRule.onNodeWithText("CF 中转").assertIsDisplayed()
        composeRule.onNodeWithText("系统本地").assertIsDisplayed()

        composeRule.onNodeWithTag("tts_engine_option_CF_RELAY").performClick()
        assertEquals(TtsEngineMode.CF_RELAY, selectedEngine)
    }

    @Test
    fun settingsScreen_serviceProfilesSectionsAndLinkToggleShowExpectedFields() {
        var profilesState by mutableStateOf(ServiceProfilesConfig(linkTtsToText = true))
        var savedTextBaseUrl: String? = null

        composeRule.setContent {
            VocaLabTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ServiceProfilesCard(
                        serviceProfiles = profilesState,
                        onSaveTextProfile = { baseUrl, _, _, _ ->
                            val result = validateRelayBaseUrl(baseUrl)
                            if (result is RelayBaseUrlValidation.Valid) {
                                savedTextBaseUrl = result.normalizedBaseUrl
                            }
                            result
                        },
                        onSetLinkTtsToText = { linked ->
                            profilesState = profilesState.copy(linkTtsToText = linked)
                        },
                        onSaveTtsLinkedModel = {},
                        onSaveTtsProfile = { baseUrl, _, _, _ -> validateRelayBaseUrl(baseUrl) }
                    )
                }
            }
        }

        // Default linked = true: TEXT section + TTS section with switch and model input only
        composeRule.onNodeWithTag("text_profile_section").assertExists()
        composeRule.onNodeWithText("文本模型（评分/对话）").assertExists()
        composeRule.onNodeWithText("朗读 TTS").assertExists()
        composeRule.onNodeWithTag("link_tts_to_text_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tts_profile_model_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tts_profile_base_url_input").assertDoesNotExist()
        composeRule.onNodeWithTag("tts_profile_api_key_input").assertDoesNotExist()
        composeRule.onNodeWithTag("tts_profile_relay_token_input").assertDoesNotExist()

        // Toggle link OFF: all four independent TTS fields appear
        composeRule.onNodeWithTag("link_tts_to_text_switch").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tts_profile_base_url_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tts_profile_api_key_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tts_profile_model_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tts_profile_relay_token_input").performScrollTo().assertIsDisplayed()

        // Invalid HTTP URL in TEXT profile is rejected with readable error
        composeRule.onNodeWithTag("text_profile_base_url_input")
            .performScrollTo()
            .performTextInput("http://invalid-relay.dev")
        composeRule.onNodeWithTag("save_text_profile_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("text_profile_base_url_input").performScrollTo()
        composeRule.onNodeWithTag("text_profile_base_url_error", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(null, savedTextBaseUrl)
    }

    @Test
    fun settingsScreen_scoringEngineToggle_rendersThreeModesAndSelectsCfTranscribe() {
        var selectedMode: AiRouteMode? = null

        composeRule.setContent {
            VocaLabTheme {
                SettingsScreenContent(
                    userDisplayName = "Alice",
                    userEmail = "alice@example.com",
                    settings = UserSettings(),
                    apiConnection = defaultApiConnection,
                    keyTestState = ApiKeyTestState.Idle,
                    syncErrorMessage = null,
                    syncRetrying = false,
                    audioCacheSizeBytes = 0L,
                    monthCostUsd = 0.0,
                    monthlyCostCapUsd = 5.0,
                    openCostCapEditorRequest = 0,
                    onConsumeCostCapEditorRequest = {},
                    onRetryCloudSync = {},
                    onResetApiKeyTestState = {},
                    onSelectRouteMode = { selectedMode = it },
                    onSaveInAppKey = {},
                    onClearInAppKey = {},
                    onVerifyKey = {},
                    onSwitchAccent = {},
                    onSwitchTtsEngine = {},
                    onUpdateMonthlyCostCapUsd = {},
                    onOpenQuotaLedger = {},
                    onClearTtsAudioCache = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.onNodeWithTag("settings_screen")
            .performScrollToNode(hasTestTag("settings_group_voice"))
        composeRule.onNodeWithTag("scoring_engine_toggle_row").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("scoring_engine_option_CF_TRANSCRIBE").performClick()
        assertEquals(AiRouteMode.CF_TRANSCRIBE, selectedMode)
    }

    @Test
    fun settingsScreen_serviceProfilesTestButtonsInvokeCallbacksAndRenderInlineResults() {
        var textTested = false
        var ttsTested = false

        composeRule.setContent {
            VocaLabTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ServiceProfilesCard(
                        serviceProfiles = ServiceProfilesConfig(linkTtsToText = true),
                        onSaveTextProfile = { baseUrl, _, _, _ -> validateRelayBaseUrl(baseUrl) },
                        onSetLinkTtsToText = {},
                        onSaveTtsLinkedModel = {},
                        onSaveTtsProfile = { baseUrl, _, _, _ -> validateRelayBaseUrl(baseUrl) },
                        textConnectionTestState = ApiKeyTestState.Success(123L),
                        ttsConnectionTestState = ApiKeyTestState.Failed("Key 或中转令牌无效"),
                        onTestTextProfile = { textTested = true },
                        onTestTtsProfile = { ttsTested = true }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("test_text_profile_button").performScrollTo().performClick()
        assertTrue(textTested)
        composeRule.onNodeWithTag("text_profile_test_result")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("连接有效（123ms）").assertIsDisplayed()

        composeRule.onNodeWithTag("test_tts_profile_button").performScrollTo().performClick()
        assertTrue(ttsTested)
        composeRule.onNodeWithTag("tts_profile_test_result")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Key 或中转令牌无效").assertIsDisplayed()
    }
}
