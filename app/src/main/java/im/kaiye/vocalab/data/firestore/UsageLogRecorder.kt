package im.kaiye.vocalab.data.firestore

import android.content.Context
import im.kaiye.vocalab.core.MonthlyCostCapGuard
import im.kaiye.vocalab.core.MonthlyCostCapRuntime
import im.kaiye.vocalab.data.model.TokenUsageResult
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** A usage log whose cost is already counted by the cap guard but not yet confirmed in Firestore. */
data class PendingUsageLog(
    val logId: String,
    val userId: String,
    val usage: TokenUsageResult,
    val recordedAtMillis: Long
)

/**
 * Writes `usage_logs` entries and keeps every unconfirmed write (failed or interrupted) in an
 * in-memory retry queue, so the monthly cost cap keeps counting the spend instead of
 * silently forgetting it. Retries reuse the same log id, so a confirmed log is never duplicated.
 */
class UsageLogRecorder(
    private val saveUsageLog: suspend (TokenUsageResult, String) -> Result<Unit>,
    private val costCapGuard: MonthlyCostCapGuard?,
    private val currentUserId: () -> String?,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() }
) {
    private val lock = Any()
    private val unconfirmed = LinkedHashMap<String, PendingUsageLog>()

    private val _failedCount = MutableStateFlow(0)

    /** Number of usage logs whose cloud write failed and are waiting for a retry. */
    val failedCount: StateFlow<Int> = _failedCount.asStateFlow()

    /** Counts [usage] towards the cost cap immediately and returns the entry to [persist]. */
    fun reserve(usage: TokenUsageResult): PendingUsageLog {
        val item = PendingUsageLog(
            logId = idGenerator(),
            userId = currentUserId().orEmpty(),
            usage = usage,
            recordedAtMillis = nowMillis()
        )
        costCapGuard?.recordPendingUsage(item.logId, usage.costUsd, item.recordedAtMillis)
        return item
    }

    /**
     * Writes [item]; returns true once Firestore confirms. On failure or cancellation the entry
     * stays queued (and stays counted by the guard) for [retryFailed].
     */
    suspend fun persist(item: PendingUsageLog): Boolean {
        var confirmed = false
        try {
            confirmed = saveUsageLog(item.usage, item.logId).isSuccess
        } finally {
            synchronized(lock) {
                if (confirmed) {
                    unconfirmed.remove(item.logId)
                } else {
                    unconfirmed[item.logId] = item
                }
                _failedCount.value = unconfirmed.size
            }
        }
        return confirmed
    }

    suspend fun record(usage: TokenUsageResult): Boolean = persist(reserve(usage))

    /** Retries queued entries that belong to the signed-in user; returns how many remain queued. */
    suspend fun retryFailed(): Int {
        val uid = currentUserId()
        if (!uid.isNullOrBlank()) {
            val snapshot = synchronized(lock) {
                unconfirmed.values.filter { it.userId == uid }
            }
            for (item in snapshot) {
                persist(item)
            }
        }
        return synchronized(lock) { unconfirmed.size }
    }

    /** Drops queued entries already present in the synced ledger (e.g. a late server ack). */
    fun markConfirmed(syncedIds: Collection<String>) {
        if (syncedIds.isEmpty()) return
        synchronized(lock) {
            var changed = false
            for (id in syncedIds) {
                if (unconfirmed.remove(id) != null) changed = true
            }
            if (changed) _failedCount.value = unconfirmed.size
        }
    }

    /**
     * Called after the guard was reset for a (re)signed-in user: discards other users' entries
     * and re-registers this user's unconfirmed spend with the guard.
     */
    fun onUserSessionStarted(userId: String) {
        val retained = synchronized(lock) {
            unconfirmed.values.removeAll { it.userId != userId }
            _failedCount.value = unconfirmed.size
            unconfirmed.values.toList()
        }
        for (item in retained) {
            costCapGuard?.recordPendingUsage(item.logId, item.usage.costUsd, item.recordedAtMillis)
        }
    }

    fun snapshot(): List<PendingUsageLog> = synchronized(lock) { unconfirmed.values.toList() }
}

/** Process-scoped recorder shared by VocaLabViewModel and the Ear Training runtime. */
object UsageLogRuntime {
    @Volatile
    private var sharedRecorder: UsageLogRecorder? = null

    fun recorder(context: Context): UsageLogRecorder {
        return sharedRecorder ?: synchronized(this) {
            sharedRecorder ?: run {
                val appContext = context.applicationContext
                val repository = VocaLabRepository(appContext)
                UsageLogRecorder(
                    saveUsageLog = { usage, logId -> repository.saveUsageLog(usage, logId = logId) },
                    costCapGuard = MonthlyCostCapRuntime.guard(appContext),
                    currentUserId = { Firebase.auth.currentUser?.uid }
                ).also { sharedRecorder = it }
            }
        }
    }
}
