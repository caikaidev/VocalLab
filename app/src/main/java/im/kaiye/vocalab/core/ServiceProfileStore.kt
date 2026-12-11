package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val DEFAULT_TEXT_MODEL = "gemini-4-hydrogen"
private const val LEGACY_DEFAULT_TEXT_MODEL = "gemini-3.5-flash-lite"
const val DEFAULT_TTS_MODEL = "gemini-3.8-flash-lite-tts"
private const val LEGACY_DEFAULT_TTS_MODEL = "gemini-3.1-flash-tts-preview"

internal const val SERVICE_PROFILE_PREFS_NAME = "vocalab_service_profiles_prefs"
internal const val KEY_PROFILES_MIGRATED_V1 = "service_profiles_migrated_v1"
internal const val KEY_LINK_TTS_TO_TEXT = "link_tts_to_text"
internal const val KEY_TEXT_BASE_URL = "text_base_url"
internal const val KEY_TEXT_API_KEY = "text_api_key"
internal const val KEY_TEXT_MODEL = "text_model"
internal const val KEY_TEXT_RELAY_TOKEN = "text_relay_token"
internal const val KEY_TTS_BASE_URL = "tts_base_url"
internal const val KEY_TTS_API_KEY = "tts_api_key"
internal const val KEY_TTS_MODEL = "tts_model"
internal const val KEY_TTS_RELAY_TOKEN = "tts_relay_token"

internal const val INVALID_CREDENTIAL_MESSAGE = "密钥或中转令牌含空格、换行或不支持的字符，请检查后重试。"

internal fun isValidCredential(value: String): Boolean = value.trim().all { it in '!'..'~' }

enum class ServiceProfileType {
    TEXT,
    TTS
}

fun defaultModelFor(type: ServiceProfileType): String = when (type) {
    ServiceProfileType.TEXT -> DEFAULT_TEXT_MODEL
    ServiceProfileType.TTS -> DEFAULT_TTS_MODEL
}

fun defaultServiceProfile(type: ServiceProfileType): ServiceProfile = ServiceProfile(
    baseUrl = OFFICIAL_GEMINI_API_ORIGIN,
    apiKey = "",
    model = defaultModelFor(type),
    relayToken = null
)

data class ServiceProfile(
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
    val relayToken: String? = null
) {
    val hasCustomBaseUrl: Boolean
        get() {
            val normalized = baseUrl.trim().trimEnd('/')
            return normalized.isNotEmpty() &&
                !normalized.equals(OFFICIAL_GEMINI_API_ORIGIN, ignoreCase = true)
        }

    val effectiveBaseUrl: String
        get() = baseUrl.trim().trimEnd('/').ifEmpty { OFFICIAL_GEMINI_API_ORIGIN }

    val effectiveRelayToken: String?
        get() = relayToken?.trim()?.ifEmpty { null }

    val hasRelayToken: Boolean
        get() = effectiveRelayToken != null

    val hasCustomRelayConfig: Boolean
        get() = hasCustomBaseUrl && hasRelayToken

    val hasApiKey: Boolean
        get() = apiKey.trim().isNotEmpty()
}

data class ServiceProfilesConfig(
    val text: ServiceProfile = ServiceProfile(),
    val tts: ServiceProfile = ServiceProfile(),
    val linkTtsToText: Boolean = true
) {
    fun resolveProfile(type: ServiceProfileType): ServiceProfile = when (type) {
        ServiceProfileType.TEXT -> ServiceProfile(
            baseUrl = text.effectiveBaseUrl,
            apiKey = text.apiKey.trim(),
            model = text.model.trim().ifEmpty { DEFAULT_TEXT_MODEL },
            relayToken = text.effectiveRelayToken
        )

        ServiceProfileType.TTS -> if (linkTtsToText) {
            ServiceProfile(
                baseUrl = text.effectiveBaseUrl,
                apiKey = text.apiKey.trim(),
                model = tts.model.trim().ifEmpty { DEFAULT_TTS_MODEL },
                relayToken = text.effectiveRelayToken
            )
        } else {
            ServiceProfile(
                baseUrl = tts.effectiveBaseUrl,
                apiKey = tts.apiKey.trim(),
                model = tts.model.trim().ifEmpty { DEFAULT_TTS_MODEL },
                relayToken = tts.effectiveRelayToken
            )
        }
    }
}

/**
 * Local settings store for dual service profiles (TEXT and TTS) with optional link toggle.
 * Stored in SharedPreferences so updates take effect immediately offline without touching
 * Firestore schema.
 *
 * One-time migration on first initialization:
 * - Legacy [ApiKeyStore] saved key -> TEXT.apiKey
 * - Legacy [RelayConfigStore] baseUrl / relayToken -> TEXT.baseUrl / TEXT.relayToken
 */
class ServiceProfileStore internal constructor(
    private val prefs: SharedPreferences,
    private val legacyApiKeyPrefs: SharedPreferences? = null,
    private val legacyRelayPrefs: SharedPreferences? = null
) {
    constructor(context: Context) : this(
        prefs = context.applicationContext.getSharedPreferences(
            SERVICE_PROFILE_PREFS_NAME,
            Context.MODE_PRIVATE
        ),
        legacyApiKeyPrefs = context.applicationContext.getSharedPreferences(
            API_KEY_PREFS_NAME,
            Context.MODE_PRIVATE
        ),
        legacyRelayPrefs = context.applicationContext.getSharedPreferences(
            RELAY_CONFIG_PREFS_NAME,
            Context.MODE_PRIVATE
        )
    )

    private val _config: MutableStateFlow<ServiceProfilesConfig>
    val config: StateFlow<ServiceProfilesConfig>

    init {
        migrateFromLegacyStoresIfNeeded()
        _config = MutableStateFlow(readConfigFromPrefs())
        config = _config.asStateFlow()
    }

    fun currentConfig(): ServiceProfilesConfig = _config.value

    fun resolveProfile(type: ServiceProfileType): ServiceProfile =
        _config.value.resolveProfile(type)

    @Synchronized
    fun saveTextProfile(
        rawBaseUrl: String,
        rawApiKey: String,
        rawModel: String,
        rawRelayToken: String?
    ): RelayBaseUrlValidation {
        val validation = validateRelayBaseUrl(rawBaseUrl)
        if (validation is RelayBaseUrlValidation.Invalid) {
            return validation
        }
        val normalizedBaseUrl = (validation as RelayBaseUrlValidation.Valid).normalizedBaseUrl
        if (!isValidCredential(rawApiKey) || !isValidCredential(rawRelayToken.orEmpty())) {
            return RelayBaseUrlValidation.Invalid(INVALID_CREDENTIAL_MESSAGE)
        }
        val cleanedKey = rawApiKey.trim()
        val cleanedModel = rawModel.trim()
        val cleanedToken = rawRelayToken?.trim()?.ifEmpty { null }

        prefs.edit()
            .putString(KEY_TEXT_BASE_URL, normalizedBaseUrl)
            .putString(KEY_TEXT_API_KEY, cleanedKey)
            .putString(KEY_TEXT_MODEL, cleanedModel)
            .apply {
                if (cleanedToken != null) {
                    putString(KEY_TEXT_RELAY_TOKEN, cleanedToken)
                } else {
                    remove(KEY_TEXT_RELAY_TOKEN)
                }
            }
            .apply()

        _config.value = readConfigFromPrefs()
        return validation
    }

    @Synchronized
    fun saveTextRelayConfig(
        rawBaseUrl: String,
        rawRelayToken: String?
    ): RelayBaseUrlValidation {
        val current = _config.value.text
        return saveTextProfile(
            rawBaseUrl = rawBaseUrl,
            rawApiKey = current.apiKey,
            rawModel = current.model,
            rawRelayToken = rawRelayToken
        )
    }

    @Synchronized
    fun updateTextApiKey(rawApiKey: String) {
        val cleanedKey = rawApiKey.trim()
        prefs.edit()
            .putString(KEY_TEXT_API_KEY, cleanedKey)
            .apply()
        _config.value = readConfigFromPrefs()
    }

    @Synchronized
    fun setLinkTtsToText(linked: Boolean) {
        prefs.edit()
            .putBoolean(KEY_LINK_TTS_TO_TEXT, linked)
            .apply()
        _config.value = readConfigFromPrefs()
    }

    @Synchronized
    fun saveTtsLinkedModel(rawModel: String) {
        val cleanedModel = rawModel.trim()
        prefs.edit()
            .putBoolean(KEY_LINK_TTS_TO_TEXT, true)
            .putString(KEY_TTS_MODEL, cleanedModel)
            .apply()
        _config.value = readConfigFromPrefs()
    }

    @Synchronized
    fun saveTtsProfile(
        rawBaseUrl: String,
        rawApiKey: String,
        rawModel: String,
        rawRelayToken: String?
    ): RelayBaseUrlValidation {
        if (_config.value.linkTtsToText) {
            saveTtsLinkedModel(rawModel)
            return RelayBaseUrlValidation.Valid("")
        }
        val validation = validateRelayBaseUrl(rawBaseUrl)
        if (validation is RelayBaseUrlValidation.Invalid) {
            return validation
        }
        val normalizedBaseUrl = (validation as RelayBaseUrlValidation.Valid).normalizedBaseUrl
        if (!isValidCredential(rawApiKey) || !isValidCredential(rawRelayToken.orEmpty())) {
            return RelayBaseUrlValidation.Invalid(INVALID_CREDENTIAL_MESSAGE)
        }
        val cleanedKey = rawApiKey.trim()
        val cleanedModel = rawModel.trim()
        val cleanedToken = rawRelayToken?.trim()?.ifEmpty { null }

        prefs.edit()
            .putBoolean(KEY_LINK_TTS_TO_TEXT, false)
            .putString(KEY_TTS_BASE_URL, normalizedBaseUrl)
            .putString(KEY_TTS_API_KEY, cleanedKey)
            .putString(KEY_TTS_MODEL, cleanedModel)
            .apply {
                if (cleanedToken != null) {
                    putString(KEY_TTS_RELAY_TOKEN, cleanedToken)
                } else {
                    remove(KEY_TTS_RELAY_TOKEN)
                }
            }
            .apply()

        _config.value = readConfigFromPrefs()
        return validation
    }

    private fun migrateFromLegacyStoresIfNeeded() {
        if (prefs.getBoolean(KEY_PROFILES_MIGRATED_V1, false)) {
            return
        }
        val editor = prefs.edit()

        if (!prefs.contains(KEY_LINK_TTS_TO_TEXT)) {
            editor.putBoolean(KEY_LINK_TTS_TO_TEXT, true)
        }

        val legacyApiKey = legacyApiKeyPrefs?.getString(KEY_CUSTOM_API_KEY, null)?.trim().orEmpty()
        if (legacyApiKey.isNotEmpty() && prefs.getString(KEY_TEXT_API_KEY, null).isNullOrBlank()) {
            editor.putString(KEY_TEXT_API_KEY, legacyApiKey)
        }

        val legacyBaseUrlRaw = legacyRelayPrefs?.getString(KEY_RELAY_BASE_URL, null)?.trim().orEmpty()
        val legacyBaseUrl = when (val result = validateRelayBaseUrl(legacyBaseUrlRaw)) {
            is RelayBaseUrlValidation.Valid -> result.normalizedBaseUrl
            is RelayBaseUrlValidation.Invalid -> ""
        }
        if (legacyBaseUrl.isNotEmpty() && prefs.getString(KEY_TEXT_BASE_URL, null).isNullOrBlank()) {
            editor.putString(KEY_TEXT_BASE_URL, legacyBaseUrl)
        }

        val legacyRelayToken = legacyRelayPrefs?.getString(KEY_RELAY_TOKEN, null)?.trim().orEmpty()
        if (legacyRelayToken.isNotEmpty() && prefs.getString(KEY_TEXT_RELAY_TOKEN, null).isNullOrBlank()) {
            editor.putString(KEY_TEXT_RELAY_TOKEN, legacyRelayToken)
        }

        editor.putBoolean(KEY_PROFILES_MIGRATED_V1, true).apply()
    }

    private fun readConfigFromPrefs(): ServiceProfilesConfig {
        val textBaseUrl = readValidatedBaseUrl(KEY_TEXT_BASE_URL)
        val textApiKey = prefs.getString(KEY_TEXT_API_KEY, null)?.trim().orEmpty()
        val rawTextModel = prefs.getString(KEY_TEXT_MODEL, null)?.trim().orEmpty()
        // Migrate persisted legacy default text model to the new default; keep custom model names untouched.
        val textModel = if (rawTextModel == LEGACY_DEFAULT_TEXT_MODEL) {
            prefs.edit().putString(KEY_TEXT_MODEL, DEFAULT_TEXT_MODEL).apply()
            DEFAULT_TEXT_MODEL
        } else {
            rawTextModel
        }
        val textRelayToken = prefs.getString(KEY_TEXT_RELAY_TOKEN, null)?.trim()?.ifEmpty { null }

        val ttsBaseUrl = readValidatedBaseUrl(KEY_TTS_BASE_URL)
        val ttsApiKey = prefs.getString(KEY_TTS_API_KEY, null)?.trim().orEmpty()
        val rawTtsModel = prefs.getString(KEY_TTS_MODEL, null)?.trim().orEmpty()
        // Migrate persisted legacy default TTS model to the new stable default; keep custom model names untouched.
        val ttsModel = if (rawTtsModel == LEGACY_DEFAULT_TTS_MODEL) {
            prefs.edit().putString(KEY_TTS_MODEL, DEFAULT_TTS_MODEL).apply()
            DEFAULT_TTS_MODEL
        } else {
            rawTtsModel
        }
        val ttsRelayToken = prefs.getString(KEY_TTS_RELAY_TOKEN, null)?.trim()?.ifEmpty { null }

        val linkTtsToText = prefs.getBoolean(KEY_LINK_TTS_TO_TEXT, true)

        return ServiceProfilesConfig(
            text = ServiceProfile(
                baseUrl = textBaseUrl,
                apiKey = textApiKey,
                model = textModel,
                relayToken = textRelayToken
            ),
            tts = ServiceProfile(
                baseUrl = ttsBaseUrl,
                apiKey = ttsApiKey,
                model = ttsModel,
                relayToken = ttsRelayToken
            ),
            linkTtsToText = linkTtsToText
        )
    }

    private fun readValidatedBaseUrl(key: String): String {
        val savedUrl = prefs.getString(key, null)?.trim().orEmpty()
        return when (val result = validateRelayBaseUrl(savedUrl)) {
            is RelayBaseUrlValidation.Valid -> result.normalizedBaseUrl
            is RelayBaseUrlValidation.Invalid -> ""
        }
    }
}

/**
 * Process-scoped holder so VocaLabViewModel and EarTrainingRuntime share the exact same
 * [ServiceProfileStore] instance and profile updates take effect immediately everywhere.
 */
object ServiceProfileRuntime {
    @Volatile
    private var sharedStore: ServiceProfileStore? = null

    fun store(context: Context): ServiceProfileStore {
        return sharedStore ?: synchronized(this) {
            sharedStore ?: ServiceProfileStore(context.applicationContext).also { sharedStore = it }
        }
    }
}
