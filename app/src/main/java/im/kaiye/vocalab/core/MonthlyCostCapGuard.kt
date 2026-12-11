package im.kaiye.vocalab.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.TimeZone

/**
 * Unified AI generation cost cap guard shared across ViewModel and EarTrainingRuntime.
 *
 * Uses the exact same local calendar-month cost basis as QuotaLedgerScreen (`usage_logs`),
 * with optional optimistic pending tracking so rapid sequential calls (e.g. Ear Training
 * pre-download) immediately observe freshly incurred spend before Firestore's snapshot echoes back.
 */
class MonthlyCostCapGuard(
    private val capProvider: () -> Double,
    private val nowMillisProvider: () -> Long = { System.currentTimeMillis() },
    private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() }
) {
    private data class PendingUsage(
        val id: String,
        val timestampMillis: Long,
        val costUsd: Double
    )

    private val lock = Any()
    private var syncedEntries: List<MonthlyCostEntry> = emptyList()
    private var syncedIds: Set<String> = emptySet()
    private val pendingUsages = LinkedHashMap<String, PendingUsage>()

    private val _activeViolation = MutableStateFlow<MonthlyCostCapViolation?>(null)
    val activeViolation: StateFlow<MonthlyCostCapViolation?> = _activeViolation.asStateFlow()

    fun syncUsageLogs(entries: List<Pair<String, MonthlyCostEntry>>) {
        synchronized(lock) {
            val idSet = HashSet<String>(entries.size)
            val entryList = ArrayList<MonthlyCostEntry>(entries.size)
            for ((id, entry) in entries) {
                if (id.isNotBlank()) idSet.add(id)
                entryList.add(entry)
            }
            syncedIds = idSet
            syncedEntries = entryList
            pendingUsages.keys.removeAll(idSet)
        }
    }

    fun recordPendingUsage(id: String, costUsd: Double, timestampMillis: Long = nowMillisProvider()) {
        if (!costUsd.isFinite() || costUsd <= 0.0) return
        synchronized(lock) {
            if (id.isNotBlank() && id !in syncedIds) {
                pendingUsages[id] = PendingUsage(
                    id = id,
                    timestampMillis = timestampMillis,
                    costUsd = costUsd
                )
            }
        }
    }

    fun removePendingUsage(id: String) {
        if (id.isBlank()) return
        synchronized(lock) {
            pendingUsages.remove(id)
        }
    }

    fun currentMonthSpentUsd(): Double {
        val now = nowMillisProvider()
        val tz = timeZoneProvider()
        val combined = synchronized(lock) {
            val list = ArrayList<MonthlyCostEntry>(syncedEntries.size + pendingUsages.size)
            list.addAll(syncedEntries)
            for (pending in pendingUsages.values) {
                if (pending.id !in syncedIds) {
                    list.add(MonthlyCostEntry(pending.timestampMillis, pending.costUsd))
                }
            }
            list
        }
        return computeLocalCalendarMonthCostUsd(
            entries = combined,
            nowMillis = now,
            timeZone = tz
        )
    }

    fun check(): MonthlyCostCapCheckResult =
        evaluateMonthlyCostCap(
            monthSpentUsd = currentMonthSpentUsd(),
            capUsd = capProvider()
        )

    /**
     * Enforces the monthly cost cap before any AI generation request is sent.
     * Emits [activeViolation] and throws [MonthlyCostCapExceededException] when blocked.
     */
    fun requireWithinCap() {
        when (val result = check()) {
            is MonthlyCostCapCheckResult.Allowed -> Unit
            is MonthlyCostCapCheckResult.Blocked -> {
                _activeViolation.value = result.violation
                throw MonthlyCostCapExceededException(result.violation)
            }
        }
    }

    fun dismissViolation() {
        _activeViolation.value = null
    }

    fun resetForUserSwitch() {
        synchronized(lock) {
            syncedEntries = emptyList()
            syncedIds = emptySet()
            pendingUsages.clear()
        }
        _activeViolation.value = null
    }
}
