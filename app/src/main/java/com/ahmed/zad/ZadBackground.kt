package com.ahmed.zad

import android.content.BroadcastReceiver
import android.content.Context
import android.util.Log
import androidx.room.InvalidationTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal object ZadBackground {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val widgetLock = Mutex()
    private val reminderLock = Mutex()

    fun launch(kind: String, pending: BroadcastReceiver.PendingResult? = null, block: suspend () -> Unit) {
        scope.launch {
            try {
                when (kind) {
                    "widget" -> widgetLock.withLock { block() }
                    "reminder" -> reminderLock.withLock { block() }
                    else -> block()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("ZadBackground", "Skipped $kind update", error)
            } finally {
                pending?.finish()
            }
        }
    }

    fun refreshAfterSystemChange(context: Context, pending: BroadcastReceiver.PendingResult) {
        launch("system", pending) {
            try { reminderLock.withLock { ExpenseReminders.syncNow(context, true) } }
            finally { widgetLock.withLock { BalanceWidgetProvider.refreshNow(context) } }
        }
    }

    /** Watch committed changes, including SMS, transfers and restores, even without an activity. */
    fun observe(context: Context, db: ZadDatabase) {
        db.invalidationTracker.addObserver(object : InvalidationTracker.Observer("accounts", "transactions", "category_budgets", "financial_plans", "plan_allocation_history") {
            override fun onInvalidated(tables: Set<String>) {
                BalanceWidgetProvider.refresh(context)
                if (tables.any { it.equals("transactions", ignoreCase = true) }) {
                    launch("reminder") { ExpenseReminders.onTransactionsChanged(context, db.dao()) }
                    launch("budget") { runCatching { ZadNotifications.checkBudgetAlert(context, db.dao()) } }
                }
            }
        })
    }
}
