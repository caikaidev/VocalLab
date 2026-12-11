package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ServiceProfileStoreTest {

    private fun freshPrefs(name: String): SharedPreferences {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.getSharedPreferences(name, Context.MODE_PRIVATE).also {
            it.edit().clear().commit()
        }
    }

    @Test
    fun `fresh store defaults to official endpoints, default models, and linkTtsToText enabled`() {
        val prefs = freshPrefs("test_service_profiles_defaults")
        val store = ServiceProfileStore(prefs = prefs)

        assertTrue(store.currentConfig().linkTtsToText)

        val textResolved = store.resolveProfile(ServiceProfileType.TEXT)
        assertEquals(OFFICIAL_GEMINI_API_ORIGIN, textResolved.baseUrl)
        assertEquals("", textResolved.apiKey)
        assertEquals(DEFAULT_TEXT_MODEL, textResolved.model)
        assertNull(textResolved.relayToken)
        assertFalse(textResolved.hasCustomBaseUrl)

        val ttsResolved = store.resolveProfile(ServiceProfileType.TTS)
        assertEquals(OFFICIAL_GEMINI_API_ORIGIN, ttsResolved.baseUrl)
        assertEquals("", ttsResolved.apiKey)
        assertEquals(DEFAULT_TTS_MODEL, ttsResolved.model)
        assertNull(ttsResolved.relayToken)
        assertFalse(ttsResolved.hasCustomBaseUrl)
    }

    @Test
    fun `when linkTtsToText is enabled, TTS resolves baseUrl, apiKey, and relayToken live from TEXT while keeping its own model`() {
        val prefs = freshPrefs("test_service_profiles_linked")
        val store = ServiceProfileStore(prefs = prefs)

        val textResult = store.saveTextProfile(
            rawBaseUrl = "https://shared-relay.workers.dev/",
            rawApiKey = "AIzaSyTextKey1234567890",
            rawModel = "gemini-3.5-pro",
            rawRelayToken = "  tok-shared-1  "
        )
        assertEquals(RelayBaseUrlValidation.Valid("https://shared-relay.workers.dev"), textResult)

        store.saveTtsLinkedModel("gemini-3.1-flash-tts-custom")

        val ttsResolved = store.resolveProfile(ServiceProfileType.TTS)
        assertEquals("https://shared-relay.workers.dev", ttsResolved.baseUrl)
        assertEquals("AIzaSyTextKey1234567890", ttsResolved.apiKey)
        assertEquals("gemini-3.1-flash-tts-custom", ttsResolved.model)
        assertEquals("tok-shared-1", ttsResolved.relayToken)

        // Linked mode only stores link switch and TTS.model, not copied TEXT connection fields
        assertFalse(prefs.contains(KEY_TTS_BASE_URL))
        assertFalse(prefs.contains(KEY_TTS_API_KEY))
        assertFalse(prefs.contains(KEY_TTS_RELAY_TOKEN))
        assertEquals("gemini-3.1-flash-tts-custom", prefs.getString(KEY_TTS_MODEL, null))

        // Updating TEXT immediately propagates to resolved TTS profile
        store.saveTextProfile(
            rawBaseUrl = "https://new-relay.workers.dev",
            rawApiKey = "AIzaSyUpdatedTextKey999999",
            rawModel = "",
            rawRelayToken = "tok-shared-2"
        )
        val ttsAfterUpdate = store.resolveProfile(ServiceProfileType.TTS)
        assertEquals("https://new-relay.workers.dev", ttsAfterUpdate.baseUrl)
        assertEquals("AIzaSyUpdatedTextKey999999", ttsAfterUpdate.apiKey)
        assertEquals("gemini-3.1-flash-tts-custom", ttsAfterUpdate.model)
        assertEquals("tok-shared-2", ttsAfterUpdate.relayToken)
    }

    @Test
    fun `when linkTtsToText is disabled, TTS persists and resolves all four fields independently`() {
        val prefs = freshPrefs("test_service_profiles_unlinked")
        val store = ServiceProfileStore(prefs = prefs)

        store.saveTextProfile(
            rawBaseUrl = "https://text-relay.workers.dev",
            rawApiKey = "AIzaSyTextOnlyKey1234567890",
            rawModel = "gemini-text-custom",
            rawRelayToken = "tok-text"
        )
        store.setLinkTtsToText(false)

        val invalidResult = store.saveTtsProfile(
            rawBaseUrl = "http://insecure.workers.dev",
            rawApiKey = "AIzaSyTtsOnlyKey1234567890",
            rawModel = "gemini-tts-v2",
            rawRelayToken = "tok-tts"
        )
        assertTrue(invalidResult is RelayBaseUrlValidation.Invalid)

        val validResult = store.saveTtsProfile(
            rawBaseUrl = "https://tts-relay.workers.dev///",
            rawApiKey = "AIzaSyTtsOnlyKey1234567890",
            rawModel = "gemini-tts-v2",
            rawRelayToken = "  tok-tts  "
        )
        assertEquals(RelayBaseUrlValidation.Valid("https://tts-relay.workers.dev"), validResult)

        val reloaded = ServiceProfileStore(prefs = prefs)
        assertFalse(reloaded.currentConfig().linkTtsToText)

        val textResolved = reloaded.resolveProfile(ServiceProfileType.TEXT)
        assertEquals("https://text-relay.workers.dev", textResolved.baseUrl)
        assertEquals("AIzaSyTextOnlyKey1234567890", textResolved.apiKey)
        assertEquals("gemini-text-custom", textResolved.model)
        assertEquals("tok-text", textResolved.relayToken)

        val ttsResolved = reloaded.resolveProfile(ServiceProfileType.TTS)
        assertEquals("https://tts-relay.workers.dev", ttsResolved.baseUrl)
        assertEquals("AIzaSyTtsOnlyKey1234567890", ttsResolved.apiKey)
        assertEquals("gemini-tts-v2", ttsResolved.model)
        assertEquals("tok-tts", ttsResolved.relayToken)

        // Turning link back on immediately resolves TTS connection fields from TEXT
        reloaded.setLinkTtsToText(true)
        val relinkedTts = reloaded.resolveProfile(ServiceProfileType.TTS)
        assertEquals("https://text-relay.workers.dev", relinkedTts.baseUrl)
        assertEquals("AIzaSyTextOnlyKey1234567890", relinkedTts.apiKey)
        assertEquals("gemini-tts-v2", relinkedTts.model)
        assertEquals("tok-text", relinkedTts.relayToken)
    }

    @Test
    fun `migrates legacy ApiKeyStore key and RelayConfigStore baseUrl and token into TEXT profile once`() {
        val prefs = freshPrefs("test_service_profiles_migrate_target")
        val legacyApiPrefs = freshPrefs("test_service_profiles_migrate_legacy_key")
        val legacyRelayPrefs = freshPrefs("test_service_profiles_migrate_legacy_relay")

        legacyApiPrefs.edit()
            .putString(KEY_CUSTOM_API_KEY, "  AIzaSyMigratedKey1234567890  ")
            .commit()
        legacyRelayPrefs.edit()
            .putString(KEY_RELAY_BASE_URL, "https://legacy-cf.workers.dev/")
            .putString(KEY_RELAY_TOKEN, "  legacy-secret-token  ")
            .commit()

        val store = ServiceProfileStore(
            prefs = prefs,
            legacyApiKeyPrefs = legacyApiPrefs,
            legacyRelayPrefs = legacyRelayPrefs
        )

        assertTrue(prefs.getBoolean(KEY_PROFILES_MIGRATED_V1, false))
        assertTrue(store.currentConfig().linkTtsToText)

        val textResolved = store.resolveProfile(ServiceProfileType.TEXT)
        assertEquals("https://legacy-cf.workers.dev", textResolved.baseUrl)
        assertEquals("AIzaSyMigratedKey1234567890", textResolved.apiKey)
        assertEquals(DEFAULT_TEXT_MODEL, textResolved.model)
        assertEquals("legacy-secret-token", textResolved.relayToken)

        // Linked TTS inherits migrated TEXT connection values immediately
        val ttsResolved = store.resolveProfile(ServiceProfileType.TTS)
        assertEquals("https://legacy-cf.workers.dev", ttsResolved.baseUrl)
        assertEquals("AIzaSyMigratedKey1234567890", ttsResolved.apiKey)
        assertEquals(DEFAULT_TTS_MODEL, ttsResolved.model)
        assertEquals("legacy-secret-token", ttsResolved.relayToken)

        // Subsequent startups do not re-read legacy stores even if legacy prefs change
        store.saveTextProfile(
            rawBaseUrl = "https://post-migration.workers.dev",
            rawApiKey = "AIzaSyPostMigrationKey999999",
            rawModel = "gemini-custom",
            rawRelayToken = "post-tok"
        )
        legacyApiPrefs.edit().putString(KEY_CUSTOM_API_KEY, "AIzaSyShouldNotBeReadAgain").commit()
        legacyRelayPrefs.edit()
            .putString(KEY_RELAY_BASE_URL, "https://should-not-be-read.workers.dev")
            .putString(KEY_RELAY_TOKEN, "stale-tok")
            .commit()

        val reloaded = ServiceProfileStore(
            prefs = prefs,
            legacyApiKeyPrefs = legacyApiPrefs,
            legacyRelayPrefs = legacyRelayPrefs
        )
        val reloadedText = reloaded.resolveProfile(ServiceProfileType.TEXT)
        assertEquals("https://post-migration.workers.dev", reloadedText.baseUrl)
        assertEquals("AIzaSyPostMigrationKey999999", reloadedText.apiKey)
        assertEquals("gemini-custom", reloadedText.model)
        assertEquals("post-tok", reloadedText.relayToken)
    }

    @Test
    fun `migrates persisted legacy default text model to hydrogen and leaves custom models untouched`() {
        val legacyPrefs = freshPrefs("test_service_profiles_text_legacy_migration")
        legacyPrefs.edit()
            .putString(KEY_TEXT_MODEL, "gemini-3.5-flash-lite")
            .commit()

        val migratedStore = ServiceProfileStore(prefs = legacyPrefs)
        assertEquals("gemini-4-hydrogen", DEFAULT_TEXT_MODEL)
        assertEquals(DEFAULT_TEXT_MODEL, migratedStore.currentConfig().text.model)
        assertEquals(DEFAULT_TEXT_MODEL, migratedStore.resolveProfile(ServiceProfileType.TEXT).model)
        assertEquals(DEFAULT_TEXT_MODEL, legacyPrefs.getString(KEY_TEXT_MODEL, null))

        val customPrefs = freshPrefs("test_service_profiles_text_custom_preserved")
        customPrefs.edit()
            .putString(KEY_TEXT_MODEL, "my-custom-text-model")
            .commit()

        val customStore = ServiceProfileStore(prefs = customPrefs)
        assertEquals("my-custom-text-model", customStore.currentConfig().text.model)
        assertEquals("my-custom-text-model", customStore.resolveProfile(ServiceProfileType.TEXT).model)
        assertEquals("my-custom-text-model", customPrefs.getString(KEY_TEXT_MODEL, null))
    }

    @Test
    fun `migrates persisted legacy default TTS model to stable model and leaves custom models untouched`() {
        val legacyPrefs = freshPrefs("test_service_profiles_tts_legacy_migration")
        legacyPrefs.edit()
            .putString(KEY_TTS_MODEL, "gemini-3.1-flash-tts-preview")
            .commit()

        val migratedStore = ServiceProfileStore(prefs = legacyPrefs)
        assertEquals("gemini-3.8-flash-lite-tts", DEFAULT_TTS_MODEL)
        assertEquals(DEFAULT_TTS_MODEL, migratedStore.currentConfig().tts.model)
        assertEquals(DEFAULT_TTS_MODEL, migratedStore.resolveProfile(ServiceProfileType.TTS).model)
        assertEquals(DEFAULT_TTS_MODEL, legacyPrefs.getString(KEY_TTS_MODEL, null))

        val customPrefs = freshPrefs("test_service_profiles_tts_custom_preserved")
        customPrefs.edit()
            .putString(KEY_TTS_MODEL, "my-custom-tts-model")
            .commit()

        val customStore = ServiceProfileStore(prefs = customPrefs)
        assertEquals("my-custom-tts-model", customStore.currentConfig().tts.model)
        assertEquals("my-custom-tts-model", customStore.resolveProfile(ServiceProfileType.TTS).model)
        assertEquals("my-custom-tts-model", customPrefs.getString(KEY_TTS_MODEL, null))
    }
}
