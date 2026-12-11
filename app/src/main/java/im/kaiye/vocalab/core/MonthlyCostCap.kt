package im.kaiye.vocalab.core

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

const val DEFAULT_MONTHLY_COST_CAP_USD: Double = 6.0
const val ACCOUNT_HARD_CAP_WARNING_THRESHOLD_USD: Double = 10.0

/**
 * Pure timestamped cost record used to aggregate local calendar-month spend without
 * coupling to Android or Firestore runtime classes.
 */
data class MonthlyCostEntry(
    val timestampMillis: Long?,
    val costUsd: Double
)

/**
 * Result of checking whether a new AI generation call is permitted under the monthly cost cap.
 */
sealed interface MonthlyCostCapCheckResult {
    data class Allowed(
        val monthSpentUsd: Double,
        val capUsd: Double
    ) : MonthlyCostCapCheckResult

    data class Blocked(
        val violation: MonthlyCostCapViolation
    ) : MonthlyCostCapCheckResult
}

data class MonthlyCostCapViolation(
    val monthSpentUsd: Double,
    val capUsd: Double
) {
    val message: String
        get() = formatMonthlyCostCapBlockedMessage(monthSpentUsd, capUsd)
}

/**
 * Thrown by the unified AI service guard when the current local calendar month's spend
 * has reached or exceeded the user-configured monthly cost cap.
 */
class MonthlyCostCapExceededException(
    val violation: MonthlyCostCapViolation
) : IllegalStateException(violation.message) {
    val monthSpentUsd: Double get() = violation.monthSpentUsd
    val capUsd: Double get() = violation.capUsd
}

/**
 * Sums all valid non-negative USD costs whose timestamp falls within the same local
 * calendar year & month as [nowMillis] in [timeZone].
 *
 * Matches the existing [im.kaiye.vocalab.ui.VocaLabViewModel] usage summary convention where
 * a null timestamp (pending Firestore server timestamp) is treated as [nowMillis].
 */
fun computeLocalCalendarMonthCostUsd(
    entries: Iterable<MonthlyCostEntry>,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): Double {
    val nowCal = Calendar.getInstance(timeZone).apply {
        timeInMillis = nowMillis
    }
    val targetYear = nowCal.get(Calendar.YEAR)
    val targetMonth = nowCal.get(Calendar.MONTH)

    val itemCal = Calendar.getInstance(timeZone)
    var sum = 0.0
    for (entry in entries) {
        val cost = entry.costUsd
        if (!cost.isFinite() || cost <= 0.0) continue
        itemCal.timeInMillis = entry.timestampMillis ?: nowMillis
        if (itemCal.get(Calendar.YEAR) == targetYear &&
            itemCal.get(Calendar.MONTH) == targetMonth
        ) {
            sum += cost
        }
    }
    return sum
}

/**
 * Evaluates whether [monthSpentUsd] has reached or exceeded [capUsd].
 * Blocks when monthSpentUsd >= capUsd.
 */
fun evaluateMonthlyCostCap(
    monthSpentUsd: Double,
    capUsd: Double
): MonthlyCostCapCheckResult {
    val safeSpent = if (monthSpentUsd.isFinite()) monthSpentUsd.coerceAtLeast(0.0) else 0.0
    val safeCap = normalizeMonthlyCostCapUsd(capUsd)
    return if (safeSpent >= safeCap) {
        MonthlyCostCapCheckResult.Blocked(
            MonthlyCostCapViolation(
                monthSpentUsd = safeSpent,
                capUsd = safeCap
            )
        )
    } else {
        MonthlyCostCapCheckResult.Allowed(
            monthSpentUsd = safeSpent,
            capUsd = safeCap
        )
    }
}

fun normalizeMonthlyCostCapUsd(raw: Double): Double =
    if (raw.isFinite() && raw > 0.0) raw else DEFAULT_MONTHLY_COST_CAP_USD

/**
 * Epoch millis of 00:00:00.000 on the first day of the local calendar month containing
 * [nowMillis] in [timeZone]; used as the lower bound of month-scoped usage queries.
 */
fun localCalendarMonthStartMillis(
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): Long = Calendar.getInstance(timeZone).apply {
    timeInMillis = nowMillis
    set(Calendar.DAY_OF_MONTH, 1)
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/**
 * Unions several id-keyed cost lists (e.g. the month-range query and the recent-ledger
 * query, which overlap) so each usage log is counted once. Entries with a blank id are
 * kept as-is because they cannot be deduplicated; the first occurrence of an id wins.
 */
fun mergeCostEntriesById(
    vararg sources: List<Pair<String, MonthlyCostEntry>>
): List<Pair<String, MonthlyCostEntry>> {
    val seen = HashSet<String>()
    val merged = ArrayList<Pair<String, MonthlyCostEntry>>(sources.sumOf { it.size })
    for (source in sources) {
        for (pair in source) {
            val id = pair.first
            if (id.isBlank() || seen.add(id)) {
                merged.add(pair)
            }
        }
    }
    return merged
}

fun parseMonthlyCostCapInput(rawText: String): Double? {
    val parsed = rawText.trim().toDoubleOrNull() ?: return null
    if (!parsed.isFinite() || parsed <= 0.0) return null
    return parsed
}

fun exceedsAccountHardCapHint(capUsd: Double): Boolean =
    capUsd.isFinite() && capUsd > ACCOUNT_HARD_CAP_WARNING_THRESHOLD_USD

fun formatMonthlyCostCapBlockedMessage(monthSpentUsd: Double, capUsd: Double): String =
    "本月已用 ${formatUsdSpent(monthSpentUsd)}，达到你设置的 ${formatUsdCap(capUsd)} 上限，AI 生成已暂停"

fun formatUsdSpent(amountUsd: Double): String {
    val safe = if (amountUsd.isFinite()) amountUsd.coerceAtLeast(0.0) else 0.0
    return when {
        safe == 0.0 -> "$0.00"
        safe < 0.01 -> "$${String.format(Locale.US, "%.4f", safe)}"
        safe < 1.0 -> "$${String.format(Locale.US, "%.3f", safe)}"
        else -> "$${String.format(Locale.US, "%.2f", safe)}"
    }
}

fun formatUsdCap(capUsd: Double): String {
    val safe = normalizeMonthlyCostCapUsd(capUsd)
    val roundedInt = safe.toLong()
    if (safe == roundedInt.toDouble()) {
        return "$$roundedInt"
    }
    val twoDecimals = String.format(Locale.US, "%.2f", safe)
    if (twoDecimals.toDoubleOrNull() == safe) {
        return "$$twoDecimals"
    }
    val trimmed = String.format(Locale.US, "%.4f", safe).trimEnd('0').trimEnd('.')
    return "$$trimmed"
}
