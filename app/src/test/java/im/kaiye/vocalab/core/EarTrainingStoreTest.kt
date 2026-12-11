package im.kaiye.vocalab.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import im.kaiye.vocalab.data.audio.EarTrainingCategory
import im.kaiye.vocalab.data.audio.EarTrainingCheckpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun `checkpoint persists, overwrites single slot, and clears in same SharedPreferences`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_ear_training_checkpoint_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val store = EarTrainingStore(prefs)
        assertNull(store.loadCheckpoint())
        assertNull(store.checkpoint.value)

        val first = EarTrainingCheckpoint(
            category = EarTrainingCategory.WORK,
            shuffleEnabled = true,
            currentIndex = 4,
            playlistFingerprint = "10:w1:w10:abcd",
            currentPhraseId = "w5"
        )
        store.saveCheckpoint(first)
        assertEquals(first, store.checkpoint.value)
        assertEquals(first, EarTrainingStore(prefs).loadCheckpoint())

        val second = EarTrainingCheckpoint(
            category = EarTrainingCategory.DAILY,
            shuffleEnabled = false,
            currentIndex = 1,
            playlistFingerprint = "5:d1:d5:ef01",
            currentPhraseId = "d2"
        )
        store.saveCheckpoint(second)
        assertEquals(second, EarTrainingStore(prefs).loadCheckpoint())

        store.clearCheckpoint()
        assertNull(store.checkpoint.value)
        assertNull(EarTrainingStore(prefs).loadCheckpoint())
    }

    @Test
    fun `corrupt or unknown checkpoint values in prefs safely return null`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_ear_training_corrupt_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        prefs.edit()
            .putString(KEY_EAR_TRAINING_CHECKPOINT_CATEGORY, "UNKNOWN_CATEGORY")
            .putInt(KEY_EAR_TRAINING_CHECKPOINT_INDEX, 2)
            .putString(KEY_EAR_TRAINING_CHECKPOINT_FINGERPRINT, "3:a:c:1234")
            .commit()
        assertNull(EarTrainingStore(prefs).loadCheckpoint())

        prefs.edit()
            .putString(KEY_EAR_TRAINING_CHECKPOINT_CATEGORY, EarTrainingCategory.ALL.name)
            .putInt(KEY_EAR_TRAINING_CHECKPOINT_INDEX, -1)
            .putString(KEY_EAR_TRAINING_CHECKPOINT_FINGERPRINT, "3:a:c:1234")
            .commit()
        assertNull(EarTrainingStore(prefs).loadCheckpoint())
    }
}
