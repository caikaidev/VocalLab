package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import im.kaiye.vocalab.data.audio.DailyPassageSpeed
import im.kaiye.vocalab.data.model.localDayKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

private const val DAILY_PASSAGE_PREFS_NAME = "vocalab_daily_passage_prefs"
private const val KEY_PASSAGE_RECORDS_JSON = "daily_passage_records_v1"
private const val KEY_CHECKINS_JSON = "daily_passage_checkins_v1"
private const val MAX_STORED_CHECKINS = 120

data class DailyPassageRecord(
    val passageId: String,
    val listenPasses: Int = 0,
    val lastSentenceIndex: Int = 0,
    val speedsUsed: Set<DailyPassageSpeed> = emptySet(),
    val lastCheckedInDayKey: String? = null
)

data class DailyPassageCheckIn(
    val dayKey: String,
    val passageId: String,
    val passageTitleZh: String,
    val listenPasses: Int,
    val speedsUsed: List<String>,
    val hasShadowRecording: Boolean,
    val hasRetellRecording: Boolean,
    val comprehensionPercent: Int,
    val checkedInAtMs: Long
)

data class DailyPassageStoreSnapshot(
    val recordsByPassageId: Map<String, DailyPassageRecord> = emptyMap(),
    val checkIns: List<DailyPassageCheckIn> = emptyList(),
    val todayDayKey: String = localDayKey(),
    val streakDays: Int = 0,
    val totalCheckInDays: Int = 0
) {
    val todayCheckedIn: Boolean
        get() = checkIns.any { it.dayKey == todayDayKey }

    val checkedInPassageIdsToday: Set<String>
        get() = checkIns.filter { it.dayKey == todayDayKey }.mapTo(HashSet()) { it.passageId }

    fun recordFor(passageId: String): DailyPassageRecord =
        recordsByPassageId[passageId] ?: DailyPassageRecord(passageId = passageId)
}

/**
 * Computes consecutive check-in streak days ending on [todayDayKey] (or yesterday if not yet
 * checked in today).
 */
fun computeDailyPassageStreakDays(
    checkedInDayKeys: Set<String>,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): Int {
    if (checkedInDayKeys.isEmpty()) return 0
    val cal = Calendar.getInstance(timeZone).apply {
        timeInMillis = nowMillis
        set(Calendar.HOUR_OF_DAY, 12)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    fun currentKey(): String = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH)
    )

    if (currentKey() !in checkedInDayKeys) {
        cal.add(Calendar.DAY_OF_YEAR, -1)
        if (currentKey() !in checkedInDayKeys) return 0
    }

    var streak = 0
    while (currentKey() in checkedInDayKeys) {
        streak += 1
        cal.add(Calendar.DAY_OF_YEAR, -1)
    }
    return streak
}

class DailyPassageStore internal constructor(
    private val prefs: SharedPreferences,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() }
) {
    constructor(context: Context) : this(
        prefs = context.applicationContext.getSharedPreferences(DAILY_PASSAGE_PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val _snapshot = MutableStateFlow(loadSnapshot())
    val snapshot: StateFlow<DailyPassageStoreSnapshot> = _snapshot.asStateFlow()

    @Synchronized
    fun recordPassCompleted(passageId: String, speed: DailyPassageSpeed): DailyPassageRecord {
        if (passageId.isBlank()) return DailyPassageRecord(passageId)
        val records = _snapshot.value.recordsByPassageId.toMutableMap()
        val existing = records[passageId] ?: DailyPassageRecord(passageId = passageId)
        val updated = existing.copy(
            listenPasses = existing.listenPasses + 1,
            speedsUsed = existing.speedsUsed + speed
        )
        records[passageId] = updated
        persistRecords(records)
        emitSnapshot(records, _snapshot.value.checkIns)
        return updated
    }

    @Synchronized
    fun updateSentencePosition(passageId: String, sentenceIndex: Int) {
        if (passageId.isBlank()) return
        val safeIdx = sentenceIndex.coerceAtLeast(0)
        val records = _snapshot.value.recordsByPassageId.toMutableMap()
        val existing = records[passageId] ?: DailyPassageRecord(passageId = passageId)
        if (existing.lastSentenceIndex == safeIdx) return
        records[passageId] = existing.copy(lastSentenceIndex = safeIdx)
        persistRecords(records)
        emitSnapshot(records, _snapshot.value.checkIns)
    }

    @Synchronized
    fun recordCheckIn(
        passageId: String,
        passageTitleZh: String,
        listenPasses: Int,
        speedsUsed: Set<DailyPassageSpeed>,
        hasShadowRecording: Boolean,
        hasRetellRecording: Boolean,
        comprehensionPercent: Int
    ): DailyPassageCheckIn {
        val now = clockMs()
        val dayKey = localDayKey(now, timeZoneProvider())
        val entry = DailyPassageCheckIn(
            dayKey = dayKey,
            passageId = passageId,
            passageTitleZh = passageTitleZh,
            listenPasses = listenPasses.coerceAtLeast(0),
            speedsUsed = speedsUsed.sortedBy { it.rate }.map { it.label },
            hasShadowRecording = hasShadowRecording,
            hasRetellRecording = hasRetellRecording,
            comprehensionPercent = comprehensionPercent.coerceIn(0, 100),
            checkedInAtMs = now
        )

        val records = _snapshot.value.recordsByPassageId.toMutableMap()
        val existing = records[passageId] ?: DailyPassageRecord(passageId = passageId)
        records[passageId] = existing.copy(
            listenPasses = maxOf(existing.listenPasses, listenPasses.coerceAtLeast(0)),
            speedsUsed = existing.speedsUsed + speedsUsed,
            lastCheckedInDayKey = dayKey
        )

        // Replace same-day same-passage check-in so re-submitting updates cleanly.
        val updatedCheckIns = buildList {
            add(entry)
            _snapshot.value.checkIns
                .filterNot { it.dayKey == dayKey && it.passageId == passageId }
                .take(MAX_STORED_CHECKINS - 1)
                .forEach(::add)
        }
        persistRecords(records)
        persistCheckIns(updatedCheckIns)
        emitSnapshot(records, updatedCheckIns)
        return entry
    }

    @Synchronized
    fun refreshToday() {
        emitSnapshot(_snapshot.value.recordsByPassageId, _snapshot.value.checkIns)
    }

    private fun emitSnapshot(
        records: Map<String, DailyPassageRecord>,
        checkIns: List<DailyPassageCheckIn>
    ) {
        val now = clockMs()
        val tz = timeZoneProvider()
        val today = localDayKey(now, tz)
        val distinctDays = checkIns.mapTo(HashSet()) { it.dayKey }
        _snapshot.value = DailyPassageStoreSnapshot(
            recordsByPassageId = records,
            checkIns = checkIns,
            todayDayKey = today,
            streakDays = computeDailyPassageStreakDays(distinctDays, now, tz),
            totalCheckInDays = distinctDays.size
        )
    }

    private fun loadSnapshot(): DailyPassageStoreSnapshot {
        val records = readRecordsFromPrefs()
        val checkIns = readCheckInsFromPrefs()
        val now = clockMs()
        val tz = timeZoneProvider()
        val today = localDayKey(now, tz)
        val distinctDays = checkIns.mapTo(HashSet()) { it.dayKey }
        return DailyPassageStoreSnapshot(
            recordsByPassageId = records,
            checkIns = checkIns,
            todayDayKey = today,
            streakDays = computeDailyPassageStreakDays(distinctDays, now, tz),
            totalCheckInDays = distinctDays.size
        )
    }

    private fun persistRecords(records: Map<String, DailyPassageRecord>) {
        val arr = JSONArray()
        for (rec in records.values) {
            val speedsArr = JSONArray()
            rec.speedsUsed.sortedBy { it.rate }.forEach { speedsArr.put(it.name) }
            arr.put(
                JSONObject().apply {
                    put("passageId", rec.passageId)
                    put("listenPasses", rec.listenPasses)
                    put("lastSentenceIndex", rec.lastSentenceIndex)
                    put("speedsUsed", speedsArr)
                    rec.lastCheckedInDayKey?.let { put("lastCheckedInDayKey", it) }
                }
            )
        }
        prefs.edit().putString(KEY_PASSAGE_RECORDS_JSON, arr.toString()).apply()
    }

    private fun persistCheckIns(checkIns: List<DailyPassageCheckIn>) {
        val arr = JSONArray()
        for (c in checkIns) {
            val speedsArr = JSONArray()
            c.speedsUsed.forEach { speedsArr.put(it) }
            arr.put(
                JSONObject().apply {
                    put("dayKey", c.dayKey)
                    put("passageId", c.passageId)
                    put("passageTitleZh", c.passageTitleZh)
                    put("listenPasses", c.listenPasses)
                    put("speedsUsed", speedsArr)
                    put("hasShadowRecording", c.hasShadowRecording)
                    put("hasRetellRecording", c.hasRetellRecording)
                    put("comprehensionPercent", c.comprehensionPercent)
                    put("checkedInAtMs", c.checkedInAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_CHECKINS_JSON, arr.toString()).apply()
    }

    private fun readRecordsFromPrefs(): Map<String, DailyPassageRecord> {
        val raw = prefs.getString(KEY_PASSAGE_RECORDS_JSON, null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val map = LinkedHashMap<String, DailyPassageRecord>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("passageId").trim()
                if (id.isEmpty()) continue
                val speeds = mutableSetOf<DailyPassageSpeed>()
                val speedsArr = obj.optJSONArray("speedsUsed")
                if (speedsArr != null) {
                    for (j in 0 until speedsArr.length()) {
                        val name = speedsArr.optString(j)
                        DailyPassageSpeed.entries.firstOrNull { it.name == name }?.let(speeds::add)
                    }
                }
                map[id] = DailyPassageRecord(
                    passageId = id,
                    listenPasses = obj.optInt("listenPasses", 0).coerceAtLeast(0),
                    lastSentenceIndex = obj.optInt("lastSentenceIndex", 0).coerceAtLeast(0),
                    speedsUsed = speeds,
                    lastCheckedInDayKey = obj.optString("lastCheckedInDayKey").takeIf { it.isNotBlank() }
                )
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun readCheckInsFromPrefs(): List<DailyPassageCheckIn> {
        val raw = prefs.getString(KEY_CHECKINS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val dayKey = obj.optString("dayKey").trim()
                    val passageId = obj.optString("passageId").trim()
                    if (dayKey.isEmpty() || passageId.isEmpty()) continue
                    val speeds = buildList {
                        val sArr = obj.optJSONArray("speedsUsed")
                        if (sArr != null) {
                            for (j in 0 until sArr.length()) {
                                val s = sArr.optString(j).trim()
                                if (s.isNotEmpty()) add(s)
                            }
                        }
                    }
                    add(
                        DailyPassageCheckIn(
                            dayKey = dayKey,
                            passageId = passageId,
                            passageTitleZh = obj.optString("passageTitleZh").trim(),
                            listenPasses = obj.optInt("listenPasses", 0).coerceAtLeast(0),
                            speedsUsed = speeds,
                            hasShadowRecording = obj.optBoolean("hasShadowRecording", false),
                            hasRetellRecording = obj.optBoolean("hasRetellRecording", false),
                            comprehensionPercent = obj.optInt("comprehensionPercent", 80).coerceIn(0, 100),
                            checkedInAtMs = obj.optLong("checkedInAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
