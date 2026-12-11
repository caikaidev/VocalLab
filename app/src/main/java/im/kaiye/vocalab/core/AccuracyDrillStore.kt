package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val ACCURACY_DRILL_PREFS_NAME = "vocalab_accuracy_drill_prefs"
const val KEY_ACCURACY_DRILL_COUNT = "accuracy_drill_count"

class AccuracyDrillStore internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(ACCURACY_DRILL_PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val _drillCount = MutableStateFlow(prefs.getInt(KEY_ACCURACY_DRILL_COUNT, 0).coerceAtLeast(0))
    val drillCount: StateFlow<Int> = _drillCount.asStateFlow()

    fun incrementDrillCount(): Int {
        val next = (_drillCount.value + 1).coerceAtLeast(1)
        prefs.edit().putInt(KEY_ACCURACY_DRILL_COUNT, next).apply()
        _drillCount.value = next
        return next
    }
}
