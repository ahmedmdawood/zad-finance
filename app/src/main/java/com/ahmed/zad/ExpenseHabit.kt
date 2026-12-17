package com.ahmed.zad

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

internal data class ExpenseHabit(
    val sourceId: Long, val date: LocalDate, val minute: Int, val amountPiasters: Long,
    val accountId: Long, val category: String, val note: String, val label: String,
) {
    fun entry() = TransactionEntity(type = "EXPENSE", amountPiasters = amountPiasters,
        amountExpression = java.math.BigDecimal.valueOf(amountPiasters, 2).toPlainString(),
        accountId = accountId, category = category, note = note)

    fun matches(row: TransactionEntity) = row.type == "EXPENSE" && row.accountId == accountId &&
        row.category == category && habitText(row.note.ifBlank { row.category }) == habitText(label)
}

private fun habitText(text: String) = text.trim().replace(Regex("\\s+"), " ").lowercase(java.util.Locale.ROOT)

/** Same label, category, amount and account on each of the last 3 local days; times within 45 min. */
internal fun findExpenseHabit(rows: List<TransactionEntity>, accountIds: Set<Long>, now: ZonedDateTime): ExpenseHabit? {
    val day = now.toLocalDate()
    fun local(row: TransactionEntity) = Instant.ofEpochMilli(row.createdAt).atZone(now.zone)
    val visible = rows.filter { it.type == "EXPENSE" && it.deletedAt == null && !it.hidden &&
        it.planId == null && it.accountId in accountIds && it.amountPiasters > 0 }
    val previous = (1L..3L).map { offset -> visible.filter { local(it).toLocalDate() == day.minusDays(offset) } }
    val habits = previous.first().mapNotNull { sample ->
        val name = sample.note.trim().ifBlank { sample.category }.trim()
        if (name.equals("أخرى") || name.isBlank() || name.length > 38 || name.contains('\n') || name == "من رسالة بنك SMS") return@mapNotNull null
        val model = ExpenseHabit(sample.id, day, 0, sample.amountPiasters, sample.accountId, sample.category, sample.note, name)
        val similar = previous.map { list -> list.filter { model.matches(it) && it.amountPiasters == sample.amountPiasters }.singleOrNull() }
        if (similar.any { it == null }) return@mapNotNull null
        // Even a hidden expense of the same description today suppresses the prompt; never show its contents.
        if (rows.any { it.deletedAt == null && local(it).toLocalDate() == day && model.matches(it) }) return@mapNotNull null
        val minutes = similar.filterNotNull().map { local(it).hour * 60 + local(it).minute }
        if (minutes.max() - minutes.min() > 45) return@mapNotNull null
        model.copy(minute = (minutes.sorted()[1] + 15).coerceAtLeast(480))
    }.distinctBy { it.accountId to habitText(it.label) }
    return habits.singleOrNull()?.takeIf { it.minute < 1380 }
}

internal suspend fun loadExpenseHabit(context: Context, now: ZonedDateTime = ZonedDateTime.now()): ExpenseHabit? {
    val db = ZadDatabase.get(context)
    return db.withTransaction {
        val ids = db.dao().accountsFlow().first().filterNot { it.type == "CREDIT" }.map { it.id }.toSet()
        val day = now.toLocalDate()
        val rows = db.dao().recentCaptureRows(day.minusDays(3).atStartOfDay(now.zone).toInstant().toEpochMilli(),
            day.plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli())
        findExpenseHabit(rows, ids, now)
    }
}
