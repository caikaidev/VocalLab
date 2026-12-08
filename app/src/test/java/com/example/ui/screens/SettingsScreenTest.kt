package com.example.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.BuildConfig
import com.example.core.AiRouteMode
import com.example.core.ApiConnectionState
import com.example.core.KeySource
import com.example.data.model.UserSettings
import com.example.ui.ApiKeyTestState
import com.example.ui.theme.VocaLabTheme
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
        composeRule.onNodeWithTag("settings_monthly_cost_cap_summary")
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

        composeRule.onNodeWithText(AiRouteMode.FIREBASE_AI_LOGIC.badgeLabel).assertIsDisplayed()
        composeRule.onNodeWithText(AiRouteMode.AI_STUDIO_KEY.badgeLabel).assertIsDisplayed()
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
}
