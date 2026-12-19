package com.ahmed.zad

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal fun MainViewModel.addAccount(name: String, type: String, openingExpression: String, creditLimitExpression: String?) {
        viewModelScope.launch {
            val (piasters, _) = evaluateToPiasters(openingExpression)
            var limit: Long? = null
            if (type == "CREDIT" && !creditLimitExpression.isNullOrBlank()) {
                val (limitPiasters, _) = evaluateToPiasters(creditLimitExpression)
                require(limitPiasters >= 0) { "limit" }
                limit = limitPiasters
            }
            dao.insertAccount(
                AccountEntity(
                    name = name,
                    type = type,
                    openingPiasters = if (type == "CREDIT") 0L else piasters,
                    openingExpression = if (type == "CREDIT") null else openingExpression,
                    creditLimitPiasters = limit,
                    creditLimitExpression = if (type == "CREDIT") creditLimitExpression else null,
                )
            )
            closeOverlay()
        }
    }

internal fun MainViewModel.addTransaction(
        type: String,
        expression: String,
        accountId: Long,
        toAccountId: Long?,
        note: String,
        planId: Long? = null,
        category: String = "أخرى",
        receiptPath: String? = null,
    ) {
        viewModelScope.launch {
            val (piasters, _) = evaluateToPiasters(expression)
            val newId = db.withTransaction {
                val linkedPlan = planId?.takeIf { type == "EXPENSE" && dao.planById(it) != null }
                dao.insertTransaction(
                    TransactionEntity(
                        type = type,
                        amountPiasters = piasters,
                        amountExpression = expression,
                        accountId = accountId,
                        toAccountId = toAccountId,
                        planId = linkedPlan,
                        category = if (type == "EXPENSE") category else "أخرى",
                        receiptPath = if (type == "EXPENSE") receiptPath else null,
                        note = note,
                    )
                )
            }
            offerUndo("اتسجّلت الحركة") { dao.deleteTransaction(newId) }
            // secrets 24 and 30 are save-time actions: they count here, after the row exists
            if (piasters == 1L) markSecretFound(24)
            runCatching {
                val dayStart = java.time.ZonedDateTime.now().toLocalDate()
                    .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                val today = dao.transactionsFlow().first().count { it.createdAt >= dayStart }
                if (today >= 10) markSecretFound(30)
            }
            checkBudgetAlert()
            closeOverlay()
        }
    }

internal fun MainViewModel.setBudget(category: String, expression: String) {
        viewModelScope.launch {
            val (piasters, _) = evaluateToPiasters(expression)
            dao.insertBudget(BudgetEntity(category = category, limitPiasters = piasters, expression = expression))
        }
    }

internal fun MainViewModel.clearBudget(category: String) {
        viewModelScope.launch { dao.deleteBudget(category) }
    }

    /** This calendar month's spend in one category. */

internal fun MainViewModel.categorySpentThisMonth(category: String): Long {
        val monthStart = monthStartForCycle()
        var total = 0L
        for (t in transactions.value) {
            if (t.type == "EXPENSE" && t.category == category && t.createdAt >= monthStart) {
                total = Math.addExact(total, t.amountPiasters)
            }
        }
        return total
    }

    /** Categories whose monthly spend reached or passed the budget. */

internal fun MainViewModel.overBudgetCategories(): List<Pair<String, Long>> =
        budgets.value.mapNotNull { budget ->
            val spent = categorySpentThisMonth(budget.category)
            if (spent >= budget.limitPiasters && budget.limitPiasters > 0) budget.category to spent else null
        }

    /**
     * Soft delete: the transaction moves to the 30-day trash and can be restored.
     * Linked state (salary confirmations, paid occurrences) reverts immediately.
     */

internal fun MainViewModel.deleteTransaction(id: Long) {
        viewModelScope.launch {
            val occurrenceBefore = dao.occurrenceByTransaction(id)
            db.withTransaction {
                removeCashMovementKeepingDebtWhenPrincipal(dao, id)
                dao.deleteSalaryConfirmationByTransaction(id)
                val occurrence = dao.occurrenceByTransaction(id)
                if (occurrence != null) {
                    dao.updateOccurrence(
                        occurrence.copy(status = "PENDING", paidTransactionId = null, paidAmountPiasters = null)
                    )
                }
                dao.softDeleteTransaction(id, System.currentTimeMillis())
            }
            offerUndo("اتحذفت الحركة") {
                dao.restoreTransaction(id)
                occurrenceBefore?.let { dao.updateOccurrence(it) }
            }
        }
    }

    /** Update every editable field of one transaction from the edit form. */

internal fun MainViewModel.updateTransaction(
        id: Long,
        type: String,
        expression: String,
        accountId: Long,
        toAccountId: Long?,
        note: String,
        planId: Long? = null,
        category: String = "أخرى",
        receiptPath: String? = null,
        keepReceipt: Boolean = false,
        createdAt: Long? = null,
        onResult: (String?) -> Unit = {},
    ) = manage(onResult) {
        val (piasters, _) = evaluateToPiasters(expression)
        val before = dao.transactionById(id) ?: throw IllegalArgumentException("الحركة مش موجودة")
        val receipts = db.withTransaction {
            val existing = dao.transactionById(id) ?: return@withTransaction null
            val linkedPlan = planId?.takeIf { type == "EXPENSE" && dao.planById(it) != null }
            // Keep the current receipt when the user did not touch it.
            val newReceipt = if (type == "EXPENSE") (if (keepReceipt) existing.receiptPath else receiptPath) else null
            val changed = existing.copy(
                    type = type,
                    amountPiasters = piasters,
                    amountExpression = expression,
                    accountId = accountId,
                    toAccountId = toAccountId,
                    planId = linkedPlan,
                    category = if (type == "EXPENSE") category else "أخرى",
                    receiptPath = newReceipt,
                    note = note,
                    createdAt = createdAt ?: existing.createdAt,
            )
            dao.salaryByTransaction(id)?.let { salary ->
                val month = YearMonth.from(Instant.ofEpochMilli(changed.createdAt).atZone(ZoneId.systemDefault())).toString()
                require(dao.salaryByMonth(month)?.transactionId.let { it == null || it == id }) { "فيه مرتب متسجّل للشهر ده بالفعل" }
                dao.deleteSalaryConfirmationByTransaction(id)
                dao.insertSalaryConfirmation(salary.copy(monthKey = month, amountPiasters = piasters, expression = expression))
            }
            syncEditedCashMovement(dao, changed)
            dao.updateTransaction(changed)
            existing.receiptPath to newReceipt
        } ?: throw IllegalArgumentException("الحركة مش موجودة")
        val (oldReceipt, newReceipt) = receipts
        if (oldReceipt != null && oldReceipt != newReceipt) {
            withContext(Dispatchers.IO) { try { java.io.File(oldReceipt).delete() } catch (e: Exception) { } }
        }
        offerUndo("اتعدّلت الحركة") { dao.updateTransaction(before) }
        checkBudgetAlert()
        closeOverlay()
    }

internal fun MainViewModel.setTransactionHidden(id: Long, hidden: Boolean) {
        if (hidden) _logUnlocked.value = false
        viewModelScope.launch {
            dao.setTransactionHidden(id, hidden)
            offerUndo(if (hidden) "اتخفت الحركة" else "الحركة رجعت ظاهرة") { dao.setTransactionHidden(id, !hidden) }
        }
    }

internal fun MainViewModel.updateAccount(id: Long, name: String, type: String, openingExpression: String, creditLimitExpression: String?) {
        viewModelScope.launch {
            val existing = accounts.value.firstOrNull { it.id == id } ?: return@launch
            val (piasters, _) = evaluateToPiasters(openingExpression)
            var limit: Long? = null
            if (type == "CREDIT" && !creditLimitExpression.isNullOrBlank()) {
                val (limitPiasters, _) = evaluateToPiasters(creditLimitExpression)
                limit = limitPiasters
            }
            dao.updateAccount(
                existing.copy(
                    name = name,
                    type = type,
                    openingPiasters = if (type == "CREDIT") 0L else piasters,
                    openingExpression = if (type == "CREDIT") null else openingExpression,
                    creditLimitPiasters = limit,
                    creditLimitExpression = if (type == "CREDIT") creditLimitExpression else null,
                )
            )
            closeOverlay()
        }
    }

    /** Removes the account from balances while preserving the audit trail and transfer counterparts. */

internal fun MainViewModel.deleteAccount(id: Long) {
        viewModelScope.launch {
            dao.deleteAccount(id)
        }
    }

    /** Hard delete from the trash, also removing any stored receipt photo. */

internal fun MainViewModel.deleteTransactionForever(id: Long) {
        viewModelScope.launch {
            val row = dao.transactionById(id)
            dao.deleteTransaction(id)
            val path = row?.receiptPath
            if (path != null) {
                withContext(Dispatchers.IO) { try { java.io.File(path).delete() } catch (e: Exception) { } }
            }
            row?.let { saved -> offerUndo("اتحذفت نهائيًا") { dao.insertTransaction(saved) } }
        }
    }
