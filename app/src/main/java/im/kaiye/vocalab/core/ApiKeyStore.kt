package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val API_KEY_PREFS_NAME = "vocalab_local_api_prefs"
internal const val KEY_CUSTOM_API_KEY = "custom_ai_studio_api_key"
internal const val KEY_ROUTE_MODE = "ai_route_mode"
internal const val KEY_ROUTE_DEFAULT_MIGRATED_V1 = "route_default_migrated_v1"
internal const val KEY_PUBLIC_KEY_ONBOARDING_DISMISSED = "public_key_onboarding_dismissed"
internal const val KEY_LIVE_ENGINE = "live_engine"
internal const val KEY_GPT_LIVE_BASE_URL = "gpt_live_base_url"
internal const val KEY_GPT_LIVE_API_KEY = "gpt_live_api_key"

/** 实时对话引擎：Gemini Live（Firebase）或 GPT Live（经 CPA 中继的 Realtime）。 */
enum class LiveEngine(val code: String, val labelZh: String) {
    GEMINI("GEMINI", "Gemini Live"),
    GPT("GPT", "GPT Live");

    companion object {
        fun fromCode(raw: String?): LiveEngine = entries.firstOrNull { it.code == raw } ?: GEMINI
    }
}

/**
 * GPT Live 的 CPA 连接配置（BYOK 自填）。只存本机 SharedPreferences，
 * 绝不进 UserSettings（Firestore 同步会上云）。
 */
data class GptLiveConfig(
    val engine: LiveEngine = LiveEngine.GEMINI,
    val baseUrl: String = "",
    val hasApiKey: Boolean = false,
    val maskedKeyPreview: String = ""
) {
    val isReady: Boolean
        get() = baseUrl.isNotBlank() && hasApiKey
}

enum class AiRouteMode(val code: String, val labelZh: String, val badgeLabel: String) {
    FIREBASE_AI_LOGIC("FIREBASE_AI_LOGIC", "Firebase AI（自用推荐 · 授权登录）", "自用推荐"),
    AI_STUDIO_KEY("AI_STUDIO_KEY", "AI Studio Key 直连（公开版默认）", "公开版默认"),
    CF_TRANSCRIBE("CF_TRANSCRIBE", "CF 识别（临时评分 · 仅转写可懂度）", "CF 识别");

    companion object {
        fun fromCode(raw: String?): AiRouteMode? = entries.firstOrNull { it.code == raw }
    }
}

enum class KeySource(val labelZh: String) {
    IN_APP_LOCAL("本机运行时绑定（不打包进安装包）"),
    NONE("未绑定 API Key")
}

data class ApiConnectionState(
    val routeMode: AiRouteMode,
    val keySource: KeySource,
    val hasInAppKey: Boolean,
    val maskedKeyPreview: String
) {
    val isDirectKeyReady: Boolean
        get() = routeMode == AiRouteMode.AI_STUDIO_KEY && keySource != KeySource.NONE
}

fun shouldShowPublicKeyOnboardingCard(
    connectionState: ApiConnectionState,
    dismissed: Boolean
): Boolean =
    !dismissed &&
        connectionState.routeMode == AiRouteMode.AI_STUDIO_KEY &&
        !connectionState.hasInAppKey

class ApiKeyStore internal constructor(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(API_KEY_PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val _state: MutableStateFlow<ApiConnectionState>
    val state: StateFlow<ApiConnectionState>

    private val _publicKeyOnboardingDismissed: MutableStateFlow<Boolean>
    val publicKeyOnboardingDismissed: StateFlow<Boolean>

    private val _gptLiveConfig: MutableStateFlow<GptLiveConfig>
    val gptLiveConfig: StateFlow<GptLiveConfig>

    init {
        migrateDefaultRouteIfNeeded()
        _state = MutableStateFlow(readCurrentState())
        state = _state.asStateFlow()
        _publicKeyOnboardingDismissed = MutableStateFlow(
            prefs.getBoolean(KEY_PUBLIC_KEY_ONBOARDING_DISMISSED, false)
        )
        publicKeyOnboardingDismissed = _publicKeyOnboardingDismissed.asStateFlow()
        _gptLiveConfig = MutableStateFlow(readGptLiveConfig())
        gptLiveConfig = _gptLiveConfig.asStateFlow()
    }

    fun setLiveEngine(engine: LiveEngine) {
        prefs.edit()
            .putString(KEY_LIVE_ENGINE, engine.code)
            .apply()
        _gptLiveConfig.value = readGptLiveConfig()
    }

    fun saveGptLiveConnection(baseUrl: String, apiKey: String) {
        val editor = prefs.edit()
            .putString(KEY_GPT_LIVE_BASE_URL, baseUrl.trim().trimEnd('/'))
        val cleanedKey = apiKey.trim()
        if (cleanedKey.isNotEmpty()) {
            editor.putString(KEY_GPT_LIVE_API_KEY, cleanedKey)
        }
        editor.apply()
        _gptLiveConfig.value = readGptLiveConfig()
    }

    fun clearGptLiveApiKey() {
        prefs.edit()
            .remove(KEY_GPT_LIVE_API_KEY)
            .apply()
        _gptLiveConfig.value = readGptLiveConfig()
    }

    /** Raw CPA key for the GPT Live connector only; never log or sync this value. */
    fun getGptLiveApiKey(): String? {
        val raw = prefs.getString(KEY_GPT_LIVE_API_KEY, null)?.trim().orEmpty()
        return raw.ifEmpty { null }
    }

    private fun readGptLiveConfig(): GptLiveConfig {
        val key = getGptLiveApiKey()
        return GptLiveConfig(
            engine = LiveEngine.fromCode(prefs.getString(KEY_LIVE_ENGINE, null)),
            baseUrl = prefs.getString(KEY_GPT_LIVE_BASE_URL, null)?.trim().orEmpty(),
            hasApiKey = key != null,
            maskedKeyPreview = maskKey(key)
        )
    }

    private fun migrateDefaultRouteIfNeeded() {
        if (prefs.getBoolean(KEY_ROUTE_DEFAULT_MIGRATED_V1, false)) {
            return
        }
        val hasStoredRoute = !prefs.getString(KEY_ROUTE_MODE, null).isNullOrBlank()
        val hasStoredKey = readInAppKey() != null
        val targetRoute = if (!hasStoredRoute && !hasStoredKey) {
            AiRouteMode.AI_STUDIO_KEY
        } else {
            AiRouteMode.FIREBASE_AI_LOGIC
        }
        prefs.edit()
            .putString(KEY_ROUTE_MODE, targetRoute.code)
            .putBoolean(KEY_ROUTE_DEFAULT_MIGRATED_V1, true)
            .apply()
    }

    fun dismissPublicKeyOnboarding() {
        prefs.edit()
            .putBoolean(KEY_PUBLIC_KEY_ONBOARDING_DISMISSED, true)
            .apply()
        _publicKeyOnboardingDismissed.value = true
    }

    private fun readInAppKey(): String? {
        val raw = prefs.getString(KEY_CUSTOM_API_KEY, null)?.trim().orEmpty()
        return raw.ifEmpty { null }
    }

    fun getEffectiveApiKey(): String? = readInAppKey()

    fun shouldUseDirectKey(): Boolean {
        val s = _state.value
        return s.routeMode == AiRouteMode.AI_STUDIO_KEY && !readInAppKey().isNullOrBlank()
    }

    fun saveInAppApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        prefs.edit()
            .putString(KEY_CUSTOM_API_KEY, cleaned)
            .apply()
        _state.value = readCurrentState()
    }

    fun clearInAppApiKey() {
        prefs.edit()
            .remove(KEY_CUSTOM_API_KEY)
            .putString(KEY_ROUTE_MODE, AiRouteMode.FIREBASE_AI_LOGIC.code)
            .apply()
        _state.value = readCurrentState()
    }

    fun setRouteMode(mode: AiRouteMode) {
        prefs.edit()
            .putString(KEY_ROUTE_MODE, mode.code)
            .apply()
        _state.value = readCurrentState()
    }

    private fun readCurrentState(): ApiConnectionState {
        val inAppKey = readInAppKey()
        val keySource = if (inAppKey != null) KeySource.IN_APP_LOCAL else KeySource.NONE
        val storedMode = AiRouteMode.fromCode(prefs.getString(KEY_ROUTE_MODE, null))
        val resolvedMode = storedMode ?: AiRouteMode.AI_STUDIO_KEY
        return ApiConnectionState(
            routeMode = resolvedMode,
            keySource = keySource,
            hasInAppKey = inAppKey != null,
            maskedKeyPreview = maskKey(inAppKey)
        )
    }

    private fun maskKey(key: String?): String {
        if (key.isNullOrBlank()) return ""
        return if (key.length <= 10) {
            "••••${key.takeLast(3)}"
        } else {
            "${key.take(6)}••••••${key.takeLast(4)}"
        }
    }
}

/**
 * Process-scoped holder so the login screen, VocaLabViewModel, GeminiAiService and the
 * Ear Training runtime all observe the same route / key state; each instance caches the
 * route at construction, so separate instances would drift after a route switch.
 */
object ApiKeyStoreRuntime {
    @Volatile
    private var sharedStore: ApiKeyStore? = null

    fun store(context: Context): ApiKeyStore {
        return sharedStore ?: synchronized(this) {
            sharedStore ?: ApiKeyStore(context.applicationContext).also { sharedStore = it }
        }
    }
}
