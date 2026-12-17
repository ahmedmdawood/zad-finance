package com.ahmed.zad

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.time.ZonedDateTime

/** One category line inside a closed month. */
internal data class MonthLine(val category: String, val piasters: Long)

internal data class MonthIncrease(val category: String, val now: Long, val before: Long)

/** What changed between the closed month and the month before it. Stored so it stays readable later. */
internal data class MonthComparison(
    val label: String,
    val totalPiasters: Long,
    val previousLabel: String?,
    val previousTotalPiasters: Long,
    val increased: List<MonthIncrease>,
    val appeared: List<MonthLine>,
    val dropped: List<MonthIncrease>,
    val vanished: List<MonthLine>,
    val previousLines: List<MonthLine>,
)

internal fun monthExpenseLines(rows: List<TransactionEntity>, start: Long, end: Long): List<MonthLine> =
    rows.asSequence()
        .filter { it.deletedAt == null && it.type == "EXPENSE" && it.createdAt >= start && it.createdAt < end }
        .groupBy { it.category }
        .map { (category, list) -> MonthLine(category, list.sumOf { it.amountPiasters }) }
        .sortedWith(compareByDescending<MonthLine> { it.piasters }.thenBy { it.category })

internal fun compareMonths(
    label: String,
    current: List<MonthLine>,
    previousLabel: String?,
    previous: List<MonthLine>,
): MonthComparison {
    val before = previous.associate { it.category to it.piasters }
    val now = current.associate { it.category to it.piasters }
    return MonthComparison(
        label = label,
        totalPiasters = current.sumOf { it.piasters },
        previousLabel = previousLabel,
        previousTotalPiasters = previous.sumOf { it.piasters },
        increased = current.mapNotNull { line ->
            before[line.category]?.let { old -> if (line.piasters > old) MonthIncrease(line.category, line.piasters, old) else null }
        }.sortedByDescending { it.now - it.before },
        appeared = current.filter { it.category !in before }.sortedByDescending { it.piasters },
        dropped = current.mapNotNull { line ->
            before[line.category]?.let { old -> if (line.piasters < old) MonthIncrease(line.category, line.piasters, old) else null }
        }.sortedByDescending { it.before - it.now },
        vanished = previous.filter { it.category !in now }.sortedByDescending { it.piasters },
        previousLines = previous,
    )
}

internal fun monthLinesJson(rows: List<MonthLine>): String = linesJson(rows).toString()

internal fun monthLinesFromJson(text: String): List<MonthLine> =
    runCatching { readLines(JSONArray(text)) }.getOrDefault(emptyList())

internal fun MonthComparison.toJson(): String = JSONObject().apply {
    put("label", label)
    put("total", totalPiasters)
    put("previousLabel", previousLabel ?: JSONObject.NULL)
    put("previousTotal", previousTotalPiasters)
    put("increased", increasesJson(increased))
    put("dropped", increasesJson(dropped))
    put("appeared", linesJson(appeared))
    put("vanished", linesJson(vanished))
    put("previous", linesJson(previousLines))
}.toString()

private fun increasesJson(rows: List<MonthIncrease>) = JSONArray().apply {
    rows.forEach { put(JSONObject().put("category", it.category).put("now", it.now).put("before", it.before)) }
}

private fun linesJson(rows: List<MonthLine>) = JSONArray().apply {
    rows.forEach { put(JSONObject().put("category", it.category).put("piasters", it.piasters)) }
}

internal fun readLines(array: JSONArray?): List<MonthLine> = buildList {
    for (index in 0 until (array?.length() ?: 0)) {
        val row = array?.optJSONObject(index) ?: continue
        add(MonthLine(row.optString("category"), row.optLong("piasters")))
    }
}

private fun readIncreases(array: JSONArray?): List<MonthIncrease> = buildList {
    for (index in 0 until (array?.length() ?: 0)) {
        val row = array?.optJSONObject(index) ?: continue
        add(MonthIncrease(row.optString("category"), row.optLong("now"), row.optLong("before")))
    }
}

/** Never throws: a damaged stored comparison shows an empty one instead of crashing the screen. */
internal fun monthComparisonFromJson(text: String): MonthComparison = runCatching {
    val json = JSONObject(text)
    MonthComparison(
        label = json.optString("label"),
        totalPiasters = json.optLong("total"),
        previousLabel = if (json.isNull("previousLabel")) null else json.optString("previousLabel"),
        previousTotalPiasters = json.optLong("previousTotal"),
        increased = readIncreases(json.optJSONArray("increased")),
        appeared = readLines(json.optJSONArray("appeared")),
        dropped = readIncreases(json.optJSONArray("dropped")),
        vanished = readLines(json.optJSONArray("vanished")),
        previousLines = readLines(json.optJSONArray("previous")),
    )
}.getOrElse { MonthComparison("", 0, null, 0, emptyList(), emptyList(), emptyList(), emptyList(), emptyList()) }

/** Start of the month the user is currently spending in: the calendar month, or the last manual close if it came later. */
internal fun cycleMonthStart(now: ZonedDateTime, storedCycleStart: Long): Long {
    val monthStart = now.toLocalDate().withDayOfMonth(1).atStartOfDay(now.zone).toInstant().toEpochMilli()
    return if (storedCycleStart in monthStart until monthStartOf(now.toLocalDate().plusMonths(1), now)) storedCycleStart else monthStart
}

private fun monthStartOf(date: java.time.LocalDate, now: ZonedDateTime): Long =
    date.withDayOfMonth(1).atStartOfDay(now.zone).toInstant().toEpochMilli()

internal fun daysLeftInMonth(now: ZonedDateTime): Int =
    now.toLocalDate().lengthOfMonth() - now.toLocalDate().dayOfMonth + 1

/** Remaining month budget spread over the days left, so a spent-out month never shows a negative daily figure. */
internal fun dailyBudgetPiasters(remainingPiasters: Long?, daysLeft: Int): Long? = when {
    remainingPiasters == null || daysLeft <= 0 -> null
    remainingPiasters <= 0L -> 0L
    else -> remainingPiasters / daysLeft
}

/** Highest budget threshold the spend has crossed: 0, 75 or 90. Uses BigInteger so huge budgets stay exact. */
internal fun budgetThreshold(spentPiasters: Long, budgetPiasters: Long): Int {
    if (budgetPiasters <= 0L) return 0
    val spent = BigInteger.valueOf(spentPiasters).multiply(BigInteger.valueOf(100))
    val budget = BigInteger.valueOf(budgetPiasters)
    return when {
        spent >= budget.multiply(BigInteger.valueOf(90)) -> 90
        spent >= budget.multiply(BigInteger.valueOf(75)) -> 75
        else -> 0
    }
}

/** The threshold worth a notification now, or 0 when it was already announced this month. */
internal fun newBudgetThreshold(spentPiasters: Long, budgetPiasters: Long, alreadyNotified: Int): Int {
    val reached = budgetThreshold(spentPiasters, budgetPiasters)
    return if (reached > alreadyNotified) reached else 0
}

internal data class WeekSummary(
    val totalPiasters: Long,
    val previousTotalPiasters: Long,
    val topCategory: String?,
    val topCategoryPiasters: Long,
    val quietDays: Int,
    val weekDays: Int = 7,
)

internal fun weekSummary(rows: List<TransactionEntity>, now: ZonedDateTime): WeekSummary {
    val today = now.toLocalDate()
    fun start(date: java.time.LocalDate) = date.atStartOfDay(now.zone).toInstant().toEpochMilli()
    val thisWeekStart = start(today.minusDays(6))
    val lastWeekStart = start(today.minusDays(13))
    val visible = rows.filter { it.deletedAt == null }
    val week = visible.filter { it.type == "EXPENSE" && it.createdAt >= thisWeekStart }
    val previous = visible.filter { it.type == "EXPENSE" && it.createdAt in lastWeekStart until thisWeekStart }
    val top = week.groupBy { it.category }
        .map { (category, list) -> category to list.sumOf { it.amountPiasters } }
        .maxByOrNull { it.second }
    val loggedDays = visible.filter { it.createdAt >= thisWeekStart }
        .map { java.time.Instant.ofEpochMilli(it.createdAt).atZone(now.zone).toLocalDate() }
        .toSet()
    return WeekSummary(
        totalPiasters = week.sumOf { it.amountPiasters },
        previousTotalPiasters = previous.sumOf { it.amountPiasters },
        topCategory = top?.first,
        topCategoryPiasters = top?.second ?: 0L,
        quietDays = (0 until 7).count { today.minusDays(it.toLong()) !in loggedDays },
    )
}

/** The Friday-evening summary text: this week, last week, top category and the days nothing was logged. */
internal fun weeklySummaryText(rows: List<TransactionEntity>, now: ZonedDateTime): String {
    val week = weekSummary(rows, now)
    if (week.totalPiasters == 0L && week.previousTotalPiasters == 0L) return "الأسبوع ده مفيش مصروفات مسجلة. برافو!"
    val comparison = when {
        week.previousTotalPiasters == 0L -> "مفيش أساس للمقارنة مع الأسبوع اللي فات."
        week.totalPiasters == week.previousTotalPiasters -> "زي الأسبوع اللي فات بالظبط."
        week.totalPiasters > week.previousTotalPiasters ->
            "أعلى من الأسبوع اللي فات بـ${formatMoney(week.totalPiasters - week.previousTotalPiasters)}."
        else -> "أقل من الأسبوع اللي فات بـ${formatMoney(week.previousTotalPiasters - week.totalPiasters)}."
    }
    val top = week.topCategory?.let { " أكتر فئة: $it (${formatMoney(week.topCategoryPiasters)})." }.orEmpty()
    val quiet = if (week.quietDays > 0)
        " أيام من غير تسجيل: ${arabicDigits(week.quietDays.toString())} من ${arabicDigits(week.weekDays.toString())}."
    else " سجلت مصروف كل يوم."
    return "صرفت ${formatMoney(week.totalPiasters)} الأسبوع ده. $comparison$top$quiet"
}
