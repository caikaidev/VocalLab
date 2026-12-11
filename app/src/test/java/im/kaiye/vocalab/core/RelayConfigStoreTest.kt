package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RelayConfigStoreTest {

    private fun freshPrefs(name: String): SharedPreferences {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.getSharedPreferences(name, Context.MODE_PRIVATE).also {
            it.edit().clear().commit()
        }
    }

    @Test
    fun `validateRelayBaseUrl accepts empty and valid https urls with trailing slash normalization`() {
        assertEquals(RelayBaseUrlValidation.Valid(""), validateRelayBaseUrl(""))
        assertEquals(RelayBaseUrlValidation.Valid(""), validateRelayBaseUrl("   "))
        assertEquals(
            RelayBaseUrlValidation.Valid("https://relay.example.workers.dev"),
            validateRelayBaseUrl("https://relay.example.workers.dev")
        )
        assertEquals(
            RelayBaseUrlValidation.Valid("https://relay.example.workers.dev"),
            validateRelayBaseUrl("  https://relay.example.workers.dev/  ")
        )
        assertEquals(
            RelayBaseUrlValidation.Valid("https://relay.example.workers.dev"),
            validateRelayBaseUrl("https://relay.example.workers.dev///")
        )
        assertEquals(
            RelayBaseUrlValidation.Valid("https://relay.example.workers.dev/gemini"),
            validateRelayBaseUrl("https://relay.example.workers.dev/gemini/")
        )
    }

    @Test
    fun `validateRelayBaseUrl rejects non-https and malformed urls with readable errors`() {
        val invalidInputs = listOf(
            "http://relay.example.workers.dev",
            "relay.example.workers.dev",
            "ftp://relay.example.workers.dev",
            "https://",
            "https:///v1beta",
            "https://bad host.workers.dev",
            "https://relay.example.workers.dev?token=abc",
            "https://relay.example.workers.dev#frag"
        )
        invalidInputs.forEach { raw ->
            val result = validateRelayBaseUrl(raw)
            assertTrue("Expected Invalid for '$raw' but got $result", result is RelayBaseUrlValidation.Invalid)
            val msg = (result as RelayBaseUrlValidation.Invalid).messageZh
            assertTrue("Expected non-blank readable error for '$raw'", msg.isNotBlank())
        }
    }

    @Test
    fun `store persists normalized baseUrl and relayToken and reloads offline`() {
        val prefs = freshPrefs("test_relay_config_persist")
        val store = RelayConfigStore(prefs)

        assertEquals(RelayConfig(), store.currentConfig())
        assertFalse(store.currentConfig().hasCustomBaseUrl)
        assertFalse(store.currentConfig().hasRelayToken)

        val saveResult = store.saveConfig("https://my-cf.workers.dev///", "  secret-token-123  ")
        assertTrue(saveResult is RelayBaseUrlValidation.Valid)
        assertEquals("https://my-cf.workers.dev", store.currentConfig().baseUrl)
        assertEquals("secret-token-123", store.currentConfig().relayToken)
        assertTrue(store.currentConfig().hasCustomBaseUrl)
        assertTrue(store.currentConfig().hasRelayToken)

        val reloaded = RelayConfigStore(prefs)
        assertEquals("https://my-cf.workers.dev", reloaded.currentConfig().baseUrl)
        assertEquals("secret-token-123", reloaded.currentConfig().relayToken)
    }

    @Test
    fun `saving invalid baseUrl is intercepted without overwriting existing valid config`() {
        val prefs = freshPrefs("test_relay_config_invalid_no_overwrite")
        val store = RelayConfigStore(prefs)

        store.saveConfig("https://good-relay.workers.dev", "tok-1")
        val invalidResult = store.saveConfig("http://insecure-relay.workers.dev", "tok-2")

        assertTrue(invalidResult is RelayBaseUrlValidation.Invalid)
        assertEquals("https://good-relay.workers.dev", store.currentConfig().baseUrl)
        assertEquals("tok-1", store.currentConfig().relayToken)
    }

    @Test
    fun `saving blank baseUrl restores official direct endpoint`() {
        val prefs = freshPrefs("test_relay_config_clear_to_official")
        val store = RelayConfigStore(prefs)

        store.saveConfig("https://good-relay.workers.dev", "tok-1")
        val cleared = store.saveConfig("   ", "")

        assertEquals(RelayBaseUrlValidation.Valid(""), cleared)
        assertEquals("", store.currentConfig().baseUrl)
        assertEquals("", store.currentConfig().relayToken)
        assertFalse(store.currentConfig().hasCustomBaseUrl)
    }
}
