package com.ahmed.zad

import java.util.Calendar

fun todayStartMillis(): Long {
    val cal = java.util.Calendar.getInstance()
    cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
    cal.set(java.util.Calendar.MINUTE, 0)
    cal.set(java.util.Calendar.SECOND, 0)
    cal.set(java.util.Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}

fun daysInCurrentMonth(): Int = java.util.Calendar.getInstance().getActualMaximum(java.util.Calendar.DAY_OF_MONTH)

fun dayOfMonth(): Int = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH)

/** Inclusive start and exclusive end of the month at the given offset from the current one. */
fun monthBounds(offset: Int): Pair<Long, Long> {
    val cal = java.util.Calendar.getInstance()
    cal.set(java.util.Calendar.DAY_OF_MONTH, 1)
    cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
    cal.set(java.util.Calendar.MINUTE, 0)
    cal.set(java.util.Calendar.SECOND, 0)
    cal.set(java.util.Calendar.MILLISECOND, 0)
    cal.add(java.util.Calendar.MONTH, offset)
    val start = cal.timeInMillis
    cal.add(java.util.Calendar.MONTH, 1)
    return start to cal.timeInMillis
}

fun accountBalance(account: AccountEntity, transactions: List<TransactionEntity>): Long {
    var bal = account.openingPiasters
    if (account.type == "CREDIT") {
        // A credit account's balance is the current liability (amount owed).
        for (t in transactions) {
            when {
                t.type == "CARD_PURCHASE" && t.accountId == account.id ->
                    bal = Math.addExact(bal, t.amountPiasters)
                t.type == "CARD_PAYMENT" && t.toAccountId == account.id ->
                    bal = Math.subtractExact(bal, t.amountPiasters)
            }
        }
        return bal
    }
    for (t in transactions) {
        when (t.type) {
            "INCOME", "DEBT_COLLECTED", "DEBT_BORROWED" ->
                if (t.accountId == account.id) bal = Math.addExact(bal, t.amountPiasters)
            "EXPENSE", "DEBT_GIVEN", "DEBT_REPAID" ->
                if (t.accountId == account.id) bal = Math.subtractExact(bal, t.amountPiasters)
            "CARD_PAYMENT" ->
                if (t.accountId == account.id) bal = Math.subtractExact(bal, t.amountPiasters)
            "TRANSFER" -> {
                if (t.accountId == account.id) bal = Math.subtractExact(bal, t.amountPiasters)
                if (t.toAccountId == account.id) bal = Math.addExact(bal, t.amountPiasters)
            }
        }
    }
    return bal
}

fun planAllocated(planId: Long, allocations: List<AllocationEntity>): Long {
    var total = 0L
    for (a in allocations) {
        if (a.planId != planId) continue
        total = if (a.kind == "ALLOCATE") Math.addExact(total, a.amountPiasters)
        else Math.subtractExact(total, a.amountPiasters)
    }
    return total
}

fun planSpent(planId: Long, transactions: List<TransactionEntity>): Long {
    var total = 0L
    for (t in transactions) {
        if (t.planId == planId && t.type == "EXPENSE") total = Math.addExact(total, t.amountPiasters)
    }
    return total
}

// ---------- Local preferences ----------

fun shouldWarnOverspend(type: String, amount: Long, available: Long): Boolean = type == "EXPENSE" && amount > available
