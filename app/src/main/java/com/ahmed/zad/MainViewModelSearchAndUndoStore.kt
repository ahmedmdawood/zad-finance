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

internal fun MainViewModel.setBudgetAlertsEnabled(enabled: Boolean) {
        prefs.budgetAlertsEnabled = enabled
        _budgetAlerts.value = enabled
        if (enabled) checkBudgetAlert()
    }

internal fun MainViewModel.offerUndo(label: String, restore: suspend () -> Unit) { _undo.value = MainViewModel.UndoOffer(label, restore) }

internal fun MainViewModel.performUndo() {
        val offer = _undo.value ?: return
        _undo.value = null
        viewModelScope.launch { runCatching { offer.restore() }; checkBudgetAlert() }
    }

internal fun MainViewModel.dismissUndo() { _undo.value = null }
