package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val MONTHLY_COST_CAP_PREFS_NAME = "vocalab_monthly_cost_cap_prefs"
const val KEY_MONTHLY_COST_CAP_USD = "monthly_cost_cap_usd"

/**
 * Local settings store for the user's monthly AI cost cap (USD).
 * Stored via SharedPreferences (matching ApiKeyStore / EarTrainingStore / DrillStore)
 * so it does not alter Firestore UserSettings schema and takes effect immediately offline.
 */
class MonthlyCostCapStore internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(MONTHLY_COST_CAP_PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val _capUsd = MutableStateFlow(readCapFromPrefs())
    val capUsd: StateFlow<Double> = _capUsd.asStateFlow()

    @Synchronized
    fun setCapUsd(valueUsd: Double): Double {
        val normalized = normalizeMonthlyCostCapUsd(valueUsd)
        prefs.edit().putString(KEY_MONTHLY_COST_CAP_USD, normalized.toString()).apply()
        _capUsd.value = normalized
        return normalized
    }

    private fun readCapFromPrefs(): Double {
        val raw = prefs.getString(KEY_MONTHLY_COST_CAP_USD, null)
        return raw?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: DEFAULT_MONTHLY_COST_CAP_USD
    }
}

/**
 * Process-scoped holder so VocaLabViewModel and EarTrainingRuntime share the exact same
 * [MonthlyCostCapStore] and [MonthlyCostCapGuard] instance.
 */
object MonthlyCostCapRuntime {
    @Volatile
    private var sharedStore: MonthlyCostCapStore? = null

    @Volatile
    private var sharedGuard: MonthlyCostCapGuard? = null

    fun store(context: Context): MonthlyCostCapStore {
        return sharedStore ?: synchronized(this) {
            sharedStore ?: MonthlyCostCapStore(context.applicationContext).also { sharedStore = it }
        }
    }

    fun guard(context: Context): MonthlyCostCapGuard {
        return sharedGuard ?: synchronized(this) {
            sharedGuard ?: run {
                val capStore = store(context.applicationContext)
                MonthlyCostCapGuard(capProvider = { capStore.capUsd.value }).also {
                    sharedGuard = it
                }
            }
        }
    }
}
