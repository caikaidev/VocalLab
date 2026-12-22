package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

const val OFFICIAL_GEMINI_API_ORIGIN = "https://generativelanguage.googleapis.com"
internal const val RELAY_CONFIG_PREFS_NAME = "vocalab_relay_config_prefs"
internal const val KEY_RELAY_BASE_URL = "relay_base_url"
internal const val KEY_RELAY_TOKEN = "relay_token"

data class RelayConfig(
    val baseUrl: String = "",
    val relayToken: String = ""
) {
    val hasCustomBaseUrl: Boolean
        get() = baseUrl.isNotBlank()

    val hasRelayToken: Boolean
        get() = relayToken.isNotBlank()
}

sealed interface RelayBaseUrlValidation {
    data class Valid(val normalizedBaseUrl: String) : RelayBaseUrlValidation
    data class Invalid(val messageZh: String) : RelayBaseUrlValidation
}

fun validateRelayBaseUrl(rawBaseUrl: String): RelayBaseUrlValidation {
    val trimmed = rawBaseUrl.trim()
    if (trimmed.isEmpty()) {
        return RelayBaseUrlValidation.Valid("")
    }
    if (!trimmed.startsWith("https://", ignoreCase = true)) {
        return RelayBaseUrlValidation.Invalid("中转地址必须以 https:// 开头")
    }
    val afterScheme = trimmed.substring("https://".length)
    if (afterScheme.isEmpty() || afterScheme.startsWith("/")) {
        return RelayBaseUrlValidation.Invalid("中转地址缺少主机名")
    }
    val parsed = trimmed.toHttpUrlOrNull()
        ?: return RelayBaseUrlValidation.Invalid("中转地址不是合法的 HTTPS URL，请检查格式")
    if (parsed.scheme != "https" || parsed.host.isBlank()) {
        return RelayBaseUrlValidation.Invalid("中转地址必须是以 https:// 开头的合法 URL")
    }
    if (parsed.query != null || parsed.fragment != null) {
        return RelayBaseUrlValidation.Invalid("中转地址不能包含查询参数（?）或锚点（#）")
    }
    val normalized = trimmed.trimEnd('/')
    if (normalized.equals("https:", ignoreCase = true)) {
        return RelayBaseUrlValidation.Invalid("中转地址缺少主机名")
    }
    return RelayBaseUrlValidation.Valid(normalized)
}

/**
 * Legacy T53 local settings store for custom relay baseUrl and relay token.
 * Superseded by [ServiceProfileStore] (T55); retained only for one-time migration
 * constants and backward-compatible URL validation helpers. Runtime clients no longer
 * read from [RelayConfigStore].
 */
@Deprecated("Replaced by ServiceProfileStore in T55; runtime clients no longer read RelayConfigStore.")
class RelayConfigStore internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(RELAY_CONFIG_PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val _config = MutableStateFlow(readConfigFromPrefs())
    val config: StateFlow<RelayConfig> = _config.asStateFlow()

    fun currentConfig(): RelayConfig = _config.value

    @Synchronized
    fun saveConfig(rawBaseUrl: String, rawRelayToken: String): RelayBaseUrlValidation {
        val validation = validateRelayBaseUrl(rawBaseUrl)
        if (validation is RelayBaseUrlValidation.Invalid) {
            return validation
        }
        val normalizedBaseUrl = (validation as RelayBaseUrlValidation.Valid).normalizedBaseUrl
        val cleanedToken = rawRelayToken.trim()
        prefs.edit()
            .putString(KEY_RELAY_BASE_URL, normalizedBaseUrl)
            .putString(KEY_RELAY_TOKEN, cleanedToken)
            .apply()
        _config.value = RelayConfig(
            baseUrl = normalizedBaseUrl,
            relayToken = cleanedToken
        )
        return validation
    }

    @Synchronized
    fun clearConfig() {
        prefs.edit()
            .remove(KEY_RELAY_BASE_URL)
            .remove(KEY_RELAY_TOKEN)
            .apply()
        _config.value = RelayConfig()
    }

    private fun readConfigFromPrefs(): RelayConfig {
        val savedUrl = prefs.getString(KEY_RELAY_BASE_URL, null)?.trim().orEmpty()
        val validUrl = when (val result = validateRelayBaseUrl(savedUrl)) {
            is RelayBaseUrlValidation.Valid -> result.normalizedBaseUrl
            is RelayBaseUrlValidation.Invalid -> ""
        }
        val savedToken = prefs.getString(KEY_RELAY_TOKEN, null)?.trim().orEmpty()
        return RelayConfig(
            baseUrl = validUrl,
            relayToken = savedToken
        )
    }
}

/**
 * Process-scoped holder so VocaLabViewModel and EarTrainingRuntime share the exact same
 * [RelayConfigStore] instance and relay updates take effect immediately everywhere.
 */
object RelayConfigRuntime {
    @Volatile
    private var sharedStore: RelayConfigStore? = null

    fun store(context: Context): RelayConfigStore {
        return sharedStore ?: synchronized(this) {
            sharedStore ?: RelayConfigStore(context.applicationContext).also { sharedStore = it }
        }
    }
}
