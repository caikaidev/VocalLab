package com.example.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val PREFS_NAME = "vocalab_local_api_prefs"
private const val KEY_CUSTOM_API_KEY = "custom_ai_studio_api_key"
private const val KEY_ROUTE_MODE = "ai_route_mode"

enum class AiRouteMode(val code: String, val labelZh: String, val badgeLabel: String) {
    AI_STUDIO_KEY("AI_STUDIO_KEY", "AI Studio Key 直连（AI Pro 赠金）", "AI Studio Key"),
    FIREBASE_AI_LOGIC("FIREBASE_AI_LOGIC", "Firebase AI Logic（免密钥默认）", "Firebase AI");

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

class ApiKeyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(readCurrentState())
    val state: StateFlow<ApiConnectionState> = _state.asStateFlow()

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
            .putString(KEY_ROUTE_MODE, AiRouteMode.AI_STUDIO_KEY.code)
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
        val resolvedMode = when {
            storedMode == AiRouteMode.AI_STUDIO_KEY && inAppKey == null -> AiRouteMode.FIREBASE_AI_LOGIC
            storedMode != null -> storedMode
            inAppKey != null -> AiRouteMode.AI_STUDIO_KEY
            else -> AiRouteMode.FIREBASE_AI_LOGIC
        }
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
