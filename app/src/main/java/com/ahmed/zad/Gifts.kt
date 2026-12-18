package com.ahmed.zad

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZonedDateTime

/** What the app knows about its own life, for the "زاد في عينيك" gift. */
internal data class AppLifeStats(
    val firstDay: String?,
    val daysTogether: Int,
    val movements: Int,
    val expenseMovements: Int,
    val totalExpensesPiasters: Long,
    val busiestDay: String?,
    val busiestDayCount: Int,
)

internal fun appLifeStats(rows: List<TransactionEntity>, now: ZonedDateTime = ZonedDateTime.now()): AppLifeStats {
    val live = rows.filter { it.deletedAt == null }
    val zone = now.zone
    fun dayOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val first = live.minOfOrNull { it.createdAt }?.let(::dayOf)
    val byDay = live.groupingBy { dayOf(it.createdAt) }.eachCount()
    val busiest = byDay.maxByOrNull { it.value }
    return AppLifeStats(
        firstDay = first?.let { formatRangeDate(it.atStartOfDay(zone).toInstant().toEpochMilli(), zone) },
        daysTogether = first?.let { java.time.temporal.ChronoUnit.DAYS.between(it, now.toLocalDate()).toInt() + 1 } ?: 0,
        movements = live.size,
        expenseMovements = live.count { it.type == "EXPENSE" },
        totalExpensesPiasters = live.filter { it.type == "EXPENSE" }.sumOf { it.amountPiasters },
        busiestDay = busiest?.key?.let { formatRangeDate(it.atStartOfDay(zone).toInstant().toEpochMilli(), zone) },
        busiestDayCount = busiest?.value ?: 0,
    )
}

/** Money in exports is exact: piasters as a whole number, and the pounds as a plain decimal string. */
internal fun exactPounds(piasters: Long): String = java.math.BigDecimal.valueOf(piasters, 2).toPlainString()

internal fun ledgerCsv(rows: List<TransactionEntity>): String {
    val builder = StringBuilder("id,type,amount_piasters,amount_pounds,account_id,to_account_id,category,note,created_at,hidden,deleted_at\n")
    fun esc(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' }) "\"" + value.replace("\"", "\"\"") + "\"" else value
    rows.sortedBy { it.createdAt }.forEach { row ->
        builder.append(row.id).append(',')
            .append(row.type).append(',')
            .append(row.amountPiasters).append(',')
            .append(exactPounds(row.amountPiasters)).append(',')
            .append(row.accountId).append(',')
            .append(row.toAccountId ?: "").append(',')
            .append(esc(row.category)).append(',')
            .append(esc(row.note)).append(',')
            .append(row.createdAt).append(',')
            .append(if (row.hidden) 1 else 0).append(',')
            .append(row.deletedAt ?: "").append('\n')
    }
    return builder.toString()
}

/** Every table as JSON, with the same exact money strings as the CSV. */
internal fun dataKeyJson(
    accounts: List<AccountEntity>,
    transactions: List<TransactionEntity>,
    debts: List<DebtEntity>,
    budgets: List<BudgetEntity>,
    plans: List<PlanEntity>,
    allocations: List<AllocationEntity>,
    categories: List<CategoryEntity>,
    monthCloses: List<MonthCloseEntity>,
): String {
    val root = JSONObject()
    root.put("app", "zad")
    root.put("exported_at", System.currentTimeMillis())
    root.put("accounts", JSONArray().apply {
        accounts.forEach {
            put(
                JSONObject().put("id", it.id).put("name", it.name).put("type", it.type)
                    .put("opening_piasters", it.openingPiasters).put("opening_pounds", exactPounds(it.openingPiasters))
                    .put("credit_limit_piasters", it.creditLimitPiasters ?: JSONObject.NULL)
                    .put("created_at", it.createdAt)
            )
        }
    })
    root.put("transactions", JSONArray().apply {
        transactions.forEach {
            put(
                JSONObject().put("id", it.id).put("type", it.type)
                    .put("amount_piasters", it.amountPiasters).put("amount_pounds", exactPounds(it.amountPiasters))
                    .put("account_id", it.accountId).put("to_account_id", it.toAccountId ?: JSONObject.NULL)
                    .put("category", it.category).put("note", it.note)
                    .put("created_at", it.createdAt).put("hidden", it.hidden)
                    .put("deleted_at", it.deletedAt ?: JSONObject.NULL)
            )
        }
    })
    root.put("debts", JSONArray().apply {
        debts.forEach {
            put(
                JSONObject().put("id", it.id).put("person", it.person).put("direction", it.direction)
                    .put("principal_piasters", it.principalPiasters).put("principal_pounds", exactPounds(it.principalPiasters))
                    .put("remaining_piasters", it.remainingPiasters).put("remaining_pounds", exactPounds(it.remainingPiasters))
                    .put("settled", it.settled).put("created_at", it.createdAt)
            )
        }
    })
    root.put("budgets", JSONArray().apply {
        budgets.forEach {
            put(
                JSONObject().put("category", it.category)
                    .put("limit_piasters", it.limitPiasters).put("limit_pounds", exactPounds(it.limitPiasters))
            )
        }
    })
    root.put("plans", JSONArray().apply {
        plans.forEach {
            put(
                JSONObject().put("id", it.id).put("name", it.name).put("status", it.status)
                    .put("target_piasters", it.targetPiasters).put("target_pounds", exactPounds(it.targetPiasters))
                    .put("created_at", it.createdAt)
            )
        }
    })
    root.put("plan_allocations", JSONArray().apply {
        allocations.forEach {
            put(
                JSONObject().put("id", it.id).put("plan_id", it.planId).put("kind", it.kind)
                    .put("amount_piasters", it.amountPiasters).put("amount_pounds", exactPounds(it.amountPiasters))
                    .put("created_at", it.createdAt)
            )
        }
    })
    root.put("categories", JSONArray().apply {
        categories.forEach { put(JSONObject().put("name", it.name).put("icon", it.icon).put("color", it.colorHex)) }
    })
    root.put("month_closes", JSONArray().apply {
        monthCloses.forEach {
            put(
                JSONObject().put("id", it.id).put("label", it.label).put("closed_at", it.closedAt)
                    .put("period_start", it.periodStart).put("period_end", it.periodEnd)
                    .put("total_piasters", it.totalPiasters).put("total_pounds", exactPounds(it.totalPiasters))
                    .put("budget_piasters", it.budgetPiasters)
                    .put("lines", JSONArray(it.linesJson))
                    .put("comparison", JSONObject(it.compareJson))
            )
        }
    })
    return root.toString(2)
}
