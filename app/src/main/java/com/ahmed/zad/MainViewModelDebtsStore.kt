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

internal fun MainViewModel.addDebt(person: String, direction: String, expression: String, accountId: Long?, result: (String?) -> Unit = {}) =
        manage(result) { addDebtAndLink(db, person, direction, expression, accountId); closeOverlay() }

internal fun MainViewModel.editDebt(id: Long, person: String, direction: String, expression: String, result: (String?) -> Unit) =
        manage(result) { changeDebt(db, id, person, direction, expression); openOverlay(Overlay.DebtDetail(id)) }

internal fun MainViewModel.deleteDebt(id: Long, result: (String?) -> Unit) = manage(result) { removeDebt(db, id); closeOverlay() }

internal fun MainViewModel.payDebt(debtId: Long, expression: String, accountId: Long?, paymentId: Long? = null, result: (String?) -> Unit = {}) =
        manage(result) {
            saveDebtPayment(db, debtId, paymentId, expression, accountId)
            // secret 32 counts when a debt actually reaches zero, not when the form opens
            if (dao.debtById(debtId)?.settled == true) markSecretFound(32)
            openOverlay(Overlay.DebtDetail(debtId))
        }

internal fun MainViewModel.deleteDebtPayment(id: Long, result: (String?) -> Unit) = manage(result) { removeDebtPayment(db, id) }
