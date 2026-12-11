package im.kaiye.vocalab.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccuracyDrillStoreTest {

    @Test
    fun `accuracy drill count persists under accuracy_drill_count key`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_accuracy_drill_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val store = AccuracyDrillStore(prefs)
        assertEquals(0, store.drillCount.value)

        assertEquals(1, store.incrementDrillCount())
        assertEquals(1, store.drillCount.value)
        assertEquals(1, prefs.getInt(KEY_ACCURACY_DRILL_COUNT, -1))
        assertEquals("accuracy_drill_count", KEY_ACCURACY_DRILL_COUNT)

        val reloaded = AccuracyDrillStore(prefs)
        assertEquals(1, reloaded.drillCount.value)

        assertEquals(2, reloaded.incrementDrillCount())
        assertEquals(2, prefs.getInt("accuracy_drill_count", -1))
    }
}
