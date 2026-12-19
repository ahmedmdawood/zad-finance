package com.ahmed.zad

import androidx.room.Entity
import androidx.room.PrimaryKey

// ---------- Transaction types ----------
// INCOME / EXPENSE: real money in or out.
// TRANSFER: moves money between the user's own accounts (not income or expense).
// DEBT_GIVEN / DEBT_COLLECTED: lending moves money to a receivable, not an expense.
// DEBT_BORROWED / DEBT_REPAID: borrowing is a liability, not income.
// CARD_PURCHASE: spending on a credit card raises the liability, not an expense out of cash.
// CARD_PAYMENT: paying a card lowers cash and the liability, without re-counting the expense.

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String, // CASH | BANK | EWALLET | CREDIT | OTHER (legacy) | CUSTOM:<name>
    val openingPiasters: Long,
    val openingExpression: String? = null,
    val creditLimitPiasters: Long? = null,
    val creditLimitExpression: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val amountPiasters: Long,
    val amountExpression: String? = null,
    val accountId: Long,
    val toAccountId: Long? = null,
    val planId: Long? = null,
    val category: String = "أخرى",
    val receiptPath: String? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val hidden: Boolean = false,
    val deletedAt: Long? = null,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "debts")
data class DebtEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val person: String,
    val direction: String, // LENT (لي) | BORROWED (عليا)
    val principalPiasters: Long,
    val remainingPiasters: Long,
    val expression: String? = null,
    val settled: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val cashTransactionId: Long? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val cashLinkKnown: Boolean = false,
)

@Entity(tableName = "debt_payments")
data class DebtPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val debtId: Long,
    val amountPiasters: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val cashTransactionId: Long? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val cashLinkKnown: Boolean = false,
    val expression: String? = null,
)

@Entity(tableName = "salary_confirmations")
data class SalaryConfirmationEntity(
    @PrimaryKey val monthKey: String, // yyyy-MM
    val transactionId: Long,
    val amountPiasters: Long,
    val expression: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "recurring_obligations")
data class ObligationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amountPiasters: Long,
    val expression: String? = null,
    val cycle: String, // MONTHLY | WEEKLY | CUSTOM_DAYS
    val customIntervalDays: Int? = null,
    val startDate: Long, // day-normalized epoch millis
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "obligation_occurrences")
data class OccurrenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val obligationId: Long,
    val dueDate: Long, // day-normalized epoch millis
    val status: String, // PENDING | PAID | SKIPPED
    val paidTransactionId: Long? = null,
    val paidAmountPiasters: Long? = null,
)

@Entity(tableName = "financial_plans")
data class PlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetPiasters: Long,
    val targetExpression: String? = null,
    val status: String = "ACTIVE", // ACTIVE | PAUSED | COMPLETED
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "custom_categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val icon: String, // an emoji chosen by the user
    val colorHex: String, // e.g. "#6F4E37"
)

@Entity(tableName = "category_budgets")
data class BudgetEntity(
    @PrimaryKey val category: String,
    val limitPiasters: Long,
    val expression: String? = null,
)

@Entity(tableName = "plan_allocation_history")
data class AllocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long,
    val amountPiasters: Long,
    val expression: String? = null,
    val kind: String, // ALLOCATE | WITHDRAW
    val createdAt: Long = System.currentTimeMillis(),
)

/** A closed month: its totals and the comparison with the month before it, kept forever. */
@Entity(tableName = "month_closes")
data class MonthCloseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val closedAt: Long,
    val periodStart: Long,
    val periodEnd: Long,
    val label: String,
    val totalPiasters: Long,
    val budgetPiasters: Long,
    val linesJson: String,
    val compareJson: String,
)
