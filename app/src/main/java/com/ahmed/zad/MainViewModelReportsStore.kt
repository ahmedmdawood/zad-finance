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

internal fun MainViewModel.monthStartForCycle(): Long = cycleMonthStart(java.time.ZonedDateTime.now(), prefs.cycleStartMillis)

    /** One alert per threshold per month: 75% then 90% of the whole month budget. */

internal fun MainViewModel.checkBudgetAlert() {
        if (!prefs.budgetAlertsEnabled) return
        viewModelScope.launch {
            runCatching {
                val budget = dao.budgetsFlow().first().sumOf { it.limitPiasters }
                if (budget <= 0L) return@launch
                val start = monthStartForCycle()
                val spent = dao.transactionsFlow().first()
                    .filter { it.deletedAt == null && it.type == "EXPENSE" && it.createdAt >= start }
                    .sumOf { it.amountPiasters }
                val key = java.time.YearMonth.now().toString()
                val already = if (prefs.budgetAlertMonth == key) prefs.budgetAlertThreshold else 0
                val reached = newBudgetThreshold(spent, budget, already)
                if (reached > 0) {
                    prefs.budgetAlertMonth = key
                    prefs.budgetAlertThreshold = reached
                    ZadNotifications.budgetAlert(getApplication(), reached, spent, budget)
                }
            }
        }
    }

    /** Closes the current month: stores its totals and comparison, then starts a fresh cycle from now. */

internal fun MainViewModel.closeCurrentMonth(result: (String?) -> Unit = {}) = manage(result) {
        val now = java.time.ZonedDateTime.now()
        val start = monthStartForCycle()
        val end = now.toInstant().toEpochMilli()
        val rows = dao.transactionsFlow().first()
        val current = monthExpenseLines(rows, start, end)
        val last = dao.lastMonthClose()
        val previous = last?.let { monthLinesFromJson(it.linesJson) } ?: run {
            val previousMonth = now.toLocalDate().minusMonths(1).withDayOfMonth(1)
            monthExpenseLines(rows, previousMonth.atStartOfDay(now.zone).toInstant().toEpochMilli(), start)
        }
        val previousLabel = last?.label ?: arabicDigits(
            java.time.Instant.ofEpochMilli(start).atZone(now.zone).toLocalDate().minusMonths(1)
                .format(java.time.format.DateTimeFormatter.ofPattern("MM/yyyy"))
        )
        val label = arabicDigits(
            java.time.Instant.ofEpochMilli(end).atZone(now.zone).toLocalDate()
                .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
        )
        val comparison = compareMonths(label, current, previousLabel, previous)
        val budget = dao.budgetsFlow().first().sumOf { it.limitPiasters }
        val id = dao.insertMonthClose(
            MonthCloseEntity(
                closedAt = end, periodStart = start, periodEnd = end, label = label,
                totalPiasters = comparison.totalPiasters, budgetPiasters = budget,
                linesJson = monthLinesJson(current), compareJson = comparison.toJson(),
            )
        )
        prefs.cycleStartMillis = end
        prefs.budgetAlertMonth = ""
        prefs.budgetAlertThreshold = 0
        openOverlay(Overlay.MonthClose(id))
    }

internal fun MainViewModel.deleteMonthClose(id: Long) { viewModelScope.launch { dao.deleteMonthClose(id) } }
