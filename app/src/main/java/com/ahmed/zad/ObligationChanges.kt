package com.ahmed.zad

import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private val obligationCycles = setOf("MONTHLY", "WEEKLY", "CUSTOM_DAYS")

internal suspend fun saveObligation(db: ZadDatabase, id: Long?, title: String, expression: String, cycle: String,
                                    customDays: Int?, start: Long, active: Boolean = true) = db.withTransaction {
    val dao = db.dao()
    val amount = positiveAmount(expression)
    require(title.isNotBlank() && cycle in obligationCycles && (cycle != "CUSTOM_DAYS" || (customDays ?: 0) > 0)) { "راجع بيانات الالتزام" }
    val interval = customDays.takeIf { cycle == "CUSTOM_DAYS" }
    val old = id?.let { requireNotNull(dao.obligationById(it)) { "الالتزام مش موجود" } }
    val new = ObligationEntity(id = old?.id ?: 0, title = title, amountPiasters = amount,
        expression = expression, cycle = cycle, customIntervalDays = interval, startDate = start,
        active = active, createdAt = old?.createdAt ?: System.currentTimeMillis())
    if (old == null) {
        val newId = dao.insertObligation(new)
        populateFutureOccurrences(dao, new.copy(id = newId), LocalDate.now(), ZoneId.systemDefault())
    } else {
        dao.updateObligation(new)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        if (old.startDate != start || old.cycle != cycle || old.customIntervalDays != interval || old.active != active) {
            dao.clearFuturePendingOccurrences(old.id, today.atStartOfDay(zone).toInstant().toEpochMilli())
            populateFutureOccurrences(dao, new, today, zone)
        } else appendFutureOccurrences(dao, new, today, zone)
    }
}

internal suspend fun populateFutureOccurrences(dao: ZadDao, obligation: ObligationEntity, today: LocalDate, zone: ZoneId) {
    if (!obligation.active) return
    val start = Instant.ofEpochMilli(obligation.startDate).atZone(zone).toLocalDate()
    val horizon = today.plusDays(90)
    val days = when (obligation.cycle) { "WEEKLY" -> 7L; "CUSTOM_DAYS" -> (obligation.customIntervalDays ?: 30).coerceAtLeast(1).toLong(); else -> null }
    var offset = if (days != null) (ChronoUnit.DAYS.between(start, today) / days).coerceAtLeast(0)
        else ChronoUnit.MONTHS.between(start.withDayOfMonth(1), today.withDayOfMonth(1)).coerceAtLeast(0)
    val occurrences = dao.occurrencesForObligation(obligation.id)
    fun local(row: OccurrenceEntity) = Instant.ofEpochMilli(row.dueDate).atZone(zone).toLocalDate()
    val known = occurrences.map(::local).toHashSet()
    val paidMonths = if (obligation.cycle == "MONTHLY") occurrences.filter { it.status == "PAID" }
        .map { java.time.YearMonth.from(local(it)) }.toSet() else emptySet()
    while (true) {
        val next = if (days != null) start.plusDays(days * offset) else start.plusMonths(offset)
        if (next > horizon) break
        if (next >= today && java.time.YearMonth.from(next) !in paidMonths && known.add(next)) {
            dao.insertOccurrence(OccurrenceEntity(obligationId = obligation.id, dueDate = next.atStartOfDay(zone).toInstant().toEpochMilli(), status = "PENDING"))
        }
        offset++
    }
}

/** Keep the already generated cadence of older installations; do not create parallel due dates. */
private suspend fun appendFutureOccurrences(dao: ZadDao, obligation: ObligationEntity, today: LocalDate, zone: ZoneId) {
    if (!obligation.active) return
    val last = dao.maxOccurrenceDueDate(obligation.id)
    if (last == null) { populateFutureOccurrences(dao, obligation, today, zone); return }
    var next = Instant.ofEpochMilli(last).atZone(zone).toLocalDate()
    // A very old inactive schedule needs no synthetic missed payments.
    if (next < today.minusDays(366)) { populateFutureOccurrences(dao, obligation, today, zone); return }
    val horizon = today.plusDays(90)
    while (true) {
        next = when (obligation.cycle) {
            "WEEKLY" -> next.plusWeeks(1)
            "CUSTOM_DAYS" -> next.plusDays((obligation.customIntervalDays ?: 30).coerceAtLeast(1).toLong())
            else -> next.plusMonths(1)
        }
        if (next > horizon) break
        if (next >= today) dao.insertOccurrence(OccurrenceEntity(obligationId = obligation.id,
            dueDate = next.atStartOfDay(zone).toInstant().toEpochMilli(), status = "PENDING"))
    }
}

internal suspend fun refillObligations(db: ZadDatabase) = db.withTransaction {
    val dao = db.dao()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    for (obligation in dao.obligationsFlow().first()) appendFutureOccurrences(dao, obligation, today, zone)
}

internal suspend fun saveOccurrencePayment(db: ZadDatabase, id: Long, expression: String, account: Long, edit: Boolean) = db.withTransaction {
    val dao = db.dao()
    val amount = positiveAmount(expression)
    val row = requireNotNull(dao.occurrenceById(id)) { "الاستحقاق مش موجود" }
    val obligation = requireNotNull(dao.obligationById(row.obligationId)) { "الالتزام مش موجود" }
    require(row.status == if (edit) "PAID" else "PENDING") { "حالة الاستحقاق اتغيّرت" }
    val txId = if (edit) {
        val tx = row.paidTransactionId?.let { dao.transactionById(it) }
        require(tx != null && tx.deletedAt == null) { "حركة الدفع مش موجودة" }
        dao.updateTransaction(tx.copy(amountPiasters = amount, amountExpression = expression, accountId = account))
        tx.id
    } else dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = amount, amountExpression = expression,
        accountId = account, note = obligation.title))
    dao.updateOccurrence(row.copy(status = "PAID", paidTransactionId = txId, paidAmountPiasters = amount))
}

internal suspend fun cancelOccurrencePayment(db: ZadDatabase, id: Long) = db.withTransaction {
    val dao = db.dao()
    val row = requireNotNull(dao.occurrenceById(id)) { "الاستحقاق مش موجود" }
    require(row.status == "PAID") { "الاستحقاق مش مدفوع" }
    row.paidTransactionId?.let { dao.softDeleteTransaction(it, System.currentTimeMillis()) }
    dao.updateOccurrence(row.copy(status = "PENDING", paidTransactionId = null, paidAmountPiasters = null))
}

internal suspend fun deleteRecurringObligation(db: ZadDatabase, id: Long) = db.withTransaction {
    val dao = db.dao()
    dao.deleteOccurrencesForObligation(id)
    dao.deleteObligationById(id) // Keep already recorded payment transactions in the normal log.
}
