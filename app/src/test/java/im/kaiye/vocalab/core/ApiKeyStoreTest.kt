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
class ApiKeyStoreTest {

    private fun freshPrefs(name: String): SharedPreferences {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.getSharedPreferences(name, Context.MODE_PRIVATE).also {
            it.edit().clear().commit()
        }
    }

    @Test
    fun `unmigrated install with direct route and saved key migrates to firebase and preserves key`() {
        val prefs = freshPrefs("test_api_key_store_migrate_direct")
        val legacyKey = "AIzaSyLegacyStoredKey1234567890"
        prefs.edit()
            .putString(KEY_CUSTOM_API_KEY, legacyKey)
            .putString(KEY_ROUTE_MODE, AiRouteMode.AI_STUDIO_KEY.code)
            .commit()

        val store = ApiKeyStore(prefs)

        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC, store.state.value.routeMode)
        assertEquals(legacyKey, store.getEffectiveApiKey())
        assertTrue(store.state.value.hasInAppKey)
        assertEquals(KeySource.IN_APP_LOCAL, store.state.value.keySource)
        assertFalse(store.shouldUseDirectKey())
        assertTrue(prefs.getBoolean(KEY_ROUTE_DEFAULT_MIGRATED_V1, false))
        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC.code, prefs.getString(KEY_ROUTE_MODE, null))
    }

    @Test
    fun `unmigrated install with stored route only migrates to firebase`() {
        val prefs = freshPrefs("test_api_key_store_migrate_route_only")
        prefs.edit()
            .putString(KEY_ROUTE_MODE, AiRouteMode.AI_STUDIO_KEY.code)
            .commit()

        val store = ApiKeyStore(prefs)

        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC, store.state.value.routeMode)
        assertNull(store.getEffectiveApiKey())
        assertTrue(prefs.getBoolean(KEY_ROUTE_DEFAULT_MIGRATED_V1, false))
        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC.code, prefs.getString(KEY_ROUTE_MODE, null))
    }

    @Test
    fun `unmigrated install with stored key only migrates to firebase and preserves key`() {
        val prefs = freshPrefs("test_api_key_store_migrate_key_only")
        val legacyKey = "AIzaSyLegacyOnlyKey1234567890"
        prefs.edit()
            .putString(KEY_CUSTOM_API_KEY, legacyKey)
            .commit()

        val store = ApiKeyStore(prefs)

        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC, store.state.value.routeMode)
        assertEquals(legacyKey, store.getEffectiveApiKey())
        assertTrue(store.state.value.hasInAppKey)
        assertFalse(store.shouldUseDirectKey())
        assertTrue(prefs.getBoolean(KEY_ROUTE_DEFAULT_MIGRATED_V1, false))
        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC.code, prefs.getString(KEY_ROUTE_MODE, null))
    }

    @Test
    fun `already migrated install keeps manual direct route on subsequent startup`() {
        val prefs = freshPrefs("test_api_key_store_already_migrated")
        val savedKey = "AIzaSyManualDirectKey1234567890"
        prefs.edit()
            .putString(KEY_CUSTOM_API_KEY, savedKey)
            .putString(KEY_ROUTE_MODE, AiRouteMode.AI_STUDIO_KEY.code)
            .putBoolean(KEY_ROUTE_DEFAULT_MIGRATED_V1, true)
            .commit()

        val store = ApiKeyStore(prefs)

        assertEquals(AiRouteMode.AI_STUDIO_KEY, store.state.value.routeMode)
        assertEquals(savedKey, store.getEffectiveApiKey())
        assertTrue(store.shouldUseDirectKey())
        assertTrue(store.state.value.isDirectKeyReady)
    }

    @Test
    fun `already migrated install on firebase without key stays firebase untouched`() {
        val prefs = freshPrefs("test_api_key_store_already_migrated_firebase")
        prefs.edit()
            .putString(KEY_ROUTE_MODE, AiRouteMode.FIREBASE_AI_LOGIC.code)
            .putBoolean(KEY_ROUTE_DEFAULT_MIGRATED_V1, true)
            .commit()

        val store = ApiKeyStore(prefs)

        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC, store.state.value.routeMode)
        assertNull(store.getEffectiveApiKey())
        assertFalse(store.shouldUseDirectKey())
    }

    @Test
    fun `fresh install defaults to direct key route and sets initialization flag`() {
        val prefs = freshPrefs("test_api_key_store_fresh")

        val store = ApiKeyStore(prefs)

        assertEquals(AiRouteMode.AI_STUDIO_KEY, store.state.value.routeMode)
        assertNull(store.getEffectiveApiKey())
        assertFalse(store.state.value.hasInAppKey)
        assertEquals(KeySource.NONE, store.state.value.keySource)
        assertFalse(store.shouldUseDirectKey())
        assertFalse(store.state.value.isDirectKeyReady)
        assertTrue(prefs.getBoolean(KEY_ROUTE_DEFAULT_MIGRATED_V1, false))
        assertEquals(AiRouteMode.AI_STUDIO_KEY.code, prefs.getString(KEY_ROUTE_MODE, null))

        // Subsequent startup does not re-evaluate once initialized
        store.setRouteMode(AiRouteMode.FIREBASE_AI_LOGIC)
        val reloaded = ApiKeyStore(prefs)
        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC, reloaded.state.value.routeMode)
    }

    @Test
    fun `public key onboarding card visibility follows route, key, and persisted dismissal`() {
        val prefs = freshPrefs("test_api_key_store_onboarding_visibility")
        val store = ApiKeyStore(prefs)

        // Fresh install: AI_STUDIO_KEY + no key + not dismissed -> show
        assertTrue(
            shouldShowPublicKeyOnboardingCard(
                connectionState = store.state.value,
                dismissed = store.publicKeyOnboardingDismissed.value
            )
        )

        // Firebase route -> never show
        store.setRouteMode(AiRouteMode.FIREBASE_AI_LOGIC)
        assertFalse(
            shouldShowPublicKeyOnboardingCard(
                connectionState = store.state.value,
                dismissed = store.publicKeyOnboardingDismissed.value
            )
        )

        // Back to AI_STUDIO_KEY + bind key -> hidden
        store.setRouteMode(AiRouteMode.AI_STUDIO_KEY)
        store.saveInAppApiKey("AIzaSyOnboardingBoundKey1234567890")
        assertFalse(
            shouldShowPublicKeyOnboardingCard(
                connectionState = store.state.value,
                dismissed = store.publicKeyOnboardingDismissed.value
            )
        )

        // Dismiss persists across restarts
        val freshPrefs2 = freshPrefs("test_api_key_store_onboarding_dismiss_persist")
        val store2 = ApiKeyStore(freshPrefs2)
        assertTrue(
            shouldShowPublicKeyOnboardingCard(
                connectionState = store2.state.value,
                dismissed = store2.publicKeyOnboardingDismissed.value
            )
        )
        store2.dismissPublicKeyOnboarding()
        assertFalse(
            shouldShowPublicKeyOnboardingCard(
                connectionState = store2.state.value,
                dismissed = store2.publicKeyOnboardingDismissed.value
            )
        )
        val reloaded = ApiKeyStore(freshPrefs2)
        assertTrue(reloaded.publicKeyOnboardingDismissed.value)
        assertFalse(
            shouldShowPublicKeyOnboardingCard(
                connectionState = reloaded.state.value,
                dismissed = reloaded.publicKeyOnboardingDismissed.value
            )
        )
    }

    @Test
    fun `saving api key does not automatically switch route mode when on firebase`() {
        val prefs = freshPrefs("test_api_key_store_save_no_switch")
        prefs.edit()
            .putString(KEY_ROUTE_MODE, AiRouteMode.FIREBASE_AI_LOGIC.code)
            .putBoolean(KEY_ROUTE_DEFAULT_MIGRATED_V1, true)
            .commit()
        val store = ApiKeyStore(prefs)
        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC, store.state.value.routeMode)

        val newKey = "AIzaSyBackupKey1234567890abcdef"
        store.saveInAppApiKey("  $newKey  ")

        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC, store.state.value.routeMode)
        assertEquals(newKey, store.getEffectiveApiKey())
        assertTrue(store.state.value.hasInAppKey)
        assertFalse(store.shouldUseDirectKey())

        // Manual switch to direct key works and persists across restarts
        store.setRouteMode(AiRouteMode.AI_STUDIO_KEY)
        assertEquals(AiRouteMode.AI_STUDIO_KEY, store.state.value.routeMode)
        assertTrue(store.shouldUseDirectKey())

        val reloaded = ApiKeyStore(prefs)
        assertEquals(AiRouteMode.AI_STUDIO_KEY, reloaded.state.value.routeMode)
        assertEquals(newKey, reloaded.getEffectiveApiKey())
    }

    @Test
    fun `clearing api key removes key and returns to firebase route`() {
        val prefs = freshPrefs("test_api_key_store_clear")
        val store = ApiKeyStore(prefs)
        store.saveInAppApiKey("AIzaSyClearMeKey1234567890abcdef")
        store.setRouteMode(AiRouteMode.AI_STUDIO_KEY)
        assertTrue(store.shouldUseDirectKey())

        store.clearInAppApiKey()

        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC, store.state.value.routeMode)
        assertNull(store.getEffectiveApiKey())
        assertFalse(store.state.value.hasInAppKey)
        assertFalse(store.shouldUseDirectKey())
    }

    @Test
    fun `route mode labels and badges reflect self-hosted firebase and public default direct key`() {
        assertEquals("自用推荐", AiRouteMode.FIREBASE_AI_LOGIC.badgeLabel)
        assertTrue(AiRouteMode.FIREBASE_AI_LOGIC.labelZh.contains("自用推荐"))
        assertTrue(AiRouteMode.FIREBASE_AI_LOGIC.labelZh.contains("授权登录"))

        assertEquals("公开版默认", AiRouteMode.AI_STUDIO_KEY.badgeLabel)
        assertTrue(AiRouteMode.AI_STUDIO_KEY.labelZh.contains("公开版默认"))
    }
}
