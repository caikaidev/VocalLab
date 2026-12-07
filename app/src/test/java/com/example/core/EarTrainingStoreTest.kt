package com.example.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EarTrainingStoreTest {

    @Test
    fun `ear training duration persists locally and derives whole minutes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_ear_training_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val store = EarTrainingStore(prefs)
        assertEquals(0L, store.totalSeconds.value)
        assertEquals(0, store.totalMinutes.value)

        store.addListeningSeconds(45L)
        assertEquals(45L, store.totalSeconds.value)
        assertEquals(0, store.totalMinutes.value)

        store.addListeningSeconds(75L)
        assertEquals(120L, store.totalSeconds.value)
        assertEquals(2, store.totalMinutes.value)
        assertEquals(120L, prefs.getLong(KEY_EAR_TRAINING_TOTAL_SECONDS, -1L))

        // Non-positive deltas should be ignored
        store.addListeningSeconds(0L)
        store.addListeningSeconds(-30L)
        assertEquals(120L, store.totalSeconds.value)

        val reloaded = EarTrainingStore(prefs)
        assertEquals(120L, reloaded.totalSeconds.value)
        assertEquals(2, reloaded.totalMinutes.value)
    }
}
