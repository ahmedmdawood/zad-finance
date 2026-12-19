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

internal fun MainViewModel.confirmSalary(accountId: Long, expression: String) {
        viewModelScope.launch {
            if (salaryConfirmedThisMonth()) return@launch
            val (piasters, _) = evaluateToPiasters(expression)
            db.withTransaction {
                val txId = dao.insertTransaction(
                    TransactionEntity(
                        type = "INCOME",
                        amountPiasters = piasters,
                        amountExpression = expression,
                        accountId = accountId,
                        note = "مرتب",
                    )
                )
                dao.insertSalaryConfirmation(
                    SalaryConfirmationEntity(
                        monthKey = currentMonthKey(),
                        transactionId = txId,
                        amountPiasters = piasters,
                        expression = expression,
                    )
                )
            }
        }
    }

    // ---------- recurring obligations ----------

internal fun MainViewModel.addObligation(title: String, expression: String, cycle: String, customDays: Int?, startDate: Long,
                      result: (String?) -> Unit = {}) = manage(result) {
        saveObligation(db, null, title, expression, cycle, customDays, startDate)
        closeOverlay()
    }

internal fun MainViewModel.editObligation(id: Long, title: String, expression: String, cycle: String, days: Int?, start: Long,
                       active: Boolean, result: (String?) -> Unit) = manage(result) {
        saveObligation(db, id, title, expression, cycle, days, start, active)
        openOverlay(Overlay.ObligationDetail(id))
    }

internal fun MainViewModel.deleteObligation(id: Long, result: (String?) -> Unit) = manage(result) {
        deleteRecurringObligation(db, id)
        closeOverlay()
    }

internal fun MainViewModel.ensureOccurrences() { viewModelScope.launch { refillObligations(db) } }

internal fun MainViewModel.payOccurrence(id: Long, expression: String, accountId: Long, edit: Boolean = false, result: (String?) -> Unit = {}) =
        manage(result) {
            val obligation = dao.occurrenceById(id)?.obligationId
            saveOccurrencePayment(db, id, expression, accountId, edit)
            // secret 35: every due obligation of this month is paid
            runCatching {
                val month = java.time.YearMonth.now()
                val zone = java.time.ZoneId.systemDefault()
                val pendingThisMonth = dao.occurrencesFlow().first().count { row ->
                    row.status == "PENDING" &&
                        java.time.YearMonth.from(java.time.Instant.ofEpochMilli(row.dueDate).atZone(zone)) == month
                }
                if (pendingThisMonth == 0) markSecretFound(35)
            }
            if (obligation != null) openOverlay(Overlay.ObligationDetail(obligation)) else closeOverlay()
        }

internal fun MainViewModel.cancelOccurrence(id: Long, result: (String?) -> Unit) = manage(result) { cancelOccurrencePayment(db, id) }

internal fun MainViewModel.skipOccurrence(id: Long, undo: Boolean = false) {
        viewModelScope.launch {
            db.withTransaction {
                val row = dao.occurrenceById(id) ?: return@withTransaction
                val expected = if (undo) "SKIPPED" else "PENDING"
                if (row.status == expected) dao.updateOccurrence(row.copy(status = if (undo) "PENDING" else "SKIPPED"))
            }
        }
    }

    // ---------- financial plans ----------
