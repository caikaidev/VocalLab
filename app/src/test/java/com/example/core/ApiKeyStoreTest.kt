package com.example.core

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
    fun `fresh install defaults to firebase and sets migration flag`() {
        val prefs = freshPrefs("test_api_key_store_fresh")

        val store = ApiKeyStore(prefs)

        assertEquals(AiRouteMode.FIREBASE_AI_LOGIC, store.state.value.routeMode)
        assertNull(store.getEffectiveApiKey())
        assertFalse(store.state.value.hasInAppKey)
        assertEquals(KeySource.NONE, store.state.value.keySource)
        assertFalse(store.shouldUseDirectKey())
        assertTrue(prefs.getBoolean(KEY_ROUTE_DEFAULT_MIGRATED_V1, false))
    }

    @Test
    fun `saving api key does not automatically switch route mode`() {
        val prefs = freshPrefs("test_api_key_store_save_no_switch")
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
    fun `route mode labels reflect recommended firebase and backup direct key`() {
        assertTrue(AiRouteMode.FIREBASE_AI_LOGIC.labelZh.contains("推荐"))
        assertTrue(AiRouteMode.FIREBASE_AI_LOGIC.labelZh.contains("授权登录"))
        assertTrue(AiRouteMode.FIREBASE_AI_LOGIC.badgeLabel.contains("推荐"))

        assertTrue(AiRouteMode.AI_STUDIO_KEY.labelZh.contains("备用"))
        assertTrue(AiRouteMode.AI_STUDIO_KEY.badgeLabel.contains("备用"))
    }
}
