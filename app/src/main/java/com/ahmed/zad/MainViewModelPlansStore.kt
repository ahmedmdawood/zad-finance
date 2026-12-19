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

internal fun MainViewModel.addPlan(name: String, targetExpression: String, initialAllocationExpression: String?, planDate: Long) {
        viewModelScope.launch {
            val (target, _) = evaluateToPiasters(targetExpression)
            val initial = if (!initialAllocationExpression.isNullOrBlank()) evaluateToPiasters(initialAllocationExpression).first else 0L
            db.withTransaction {
                val planId = dao.insertPlan(
                    PlanEntity(name = name, targetPiasters = target, targetExpression = targetExpression, createdAt = planDate)
                )
                if (initial > 0) {
                    dao.insertAllocation(
                        AllocationEntity(
                            planId = planId,
                            amountPiasters = initial,
                            expression = initialAllocationExpression!!,
                            kind = "ALLOCATE",
                        )
                    )
                }
            }
            closeOverlay()
        }
    }

internal fun MainViewModel.editPlan(id: Long, name: String, targetExpression: String, date: Long, status: String,
                 onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                val updated = changePlan(db, id, name, targetExpression, date, status)
                if (updated) openOverlay(Overlay.PlanDetail(id))
                onResult(if (updated) null else "الخطة مش موجودة")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult("حفظ التعديل ما تمش. جرّب تاني.") }
        }
    }

internal fun MainViewModel.deletePlan(id: Long, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            try {
                deletePlanKeepingTransactions(db, id)
                closeOverlay()
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { onResult("حذف الخطة ما تمش. جرّب تاني.") }
        }
    }

internal fun MainViewModel.setPlanStatus(plan: PlanEntity, status: String) {
        viewModelScope.launch { dao.updatePlanStatus(plan.id, status) }
    }

    /** Allocating money to a plan earmarks liquidity; it is not an expense. */

internal fun MainViewModel.allocateToPlan(planId: Long, expression: String, kind: String) {
        viewModelScope.launch {
            val (piasters, _) = evaluateToPiasters(expression)
            db.withTransaction {
                if (dao.planById(planId)?.status != "ACTIVE") return@withTransaction
                dao.insertAllocation(AllocationEntity(planId = planId, amountPiasters = piasters, expression = expression, kind = kind))
            }
            // secrets 36 and 38 are about plans the user actually built, so they count after the save
            runCatching {
                val plan = dao.planById(planId) ?: return@runCatching
                val allocated = planAllocated(planId, dao.allocationsFlow().first())
                if (plan.targetPiasters > 0 && allocated >= plan.targetPiasters) markSecretFound(36)
                if (dao.plansFlow().first().count { it.status == "ACTIVE" } >= 5) markSecretFound(38)
            }
        }
    }

internal fun MainViewModel.editAllocation(id: Long, expression: String, date: Long, kind: String, result: (String?) -> Unit) =
        manage(result) { editPlanAllocation(db, id, expression, date, kind) }

internal fun MainViewModel.deleteAllocation(id: Long, result: (String?) -> Unit) = manage(result) { removePlanAllocation(db, id) }

    // ---------- totals ----------

internal fun MainViewModel.liquidAccounts(): List<AccountEntity> = accounts.value.filter { it.type != "CREDIT" }

internal fun MainViewModel.totalAssets(): Long {
        var total = 0L
        for (a in liquidAccounts()) total = Math.addExact(total, accountBalance(a, transactions.value))
        for (d in debts.value) {
            if (d.direction == "LENT" && !d.settled) total = Math.addExact(total, d.remainingPiasters)
        }
        return total
    }

internal fun MainViewModel.totalLiabilities(): Long {
        var total = 0L
        for (a in accounts.value) {
            if (a.type == "CREDIT") {
                val owed = accountBalance(a, transactions.value)
                if (owed > 0) total = Math.addExact(total, owed)
            }
        }
        for (d in debts.value) {
            if (d.direction == "BORROWED" && !d.settled) total = Math.addExact(total, d.remainingPiasters)
        }
        return total
    }

internal fun MainViewModel.totalAllocatedToActivePlans(): Long {
        var total = 0L
        for (p in plans.value) {
            if (p.status != "ACTIVE") continue
            val allocated = planAllocated(p.id, allocations.value)
            if (allocated > 0) total = Math.addExact(total, allocated)
        }
        return total
    }

    /** Allocation earmarks liquidity: it lowers free cash, never total assets. */

internal fun MainViewModel.freeLiquidity(): Long {
        var total = 0L
        for (a in liquidAccounts()) total = Math.addExact(total, accountBalance(a, transactions.value))
        return Math.subtractExact(total, totalAllocatedToActivePlans())
    }

    // ---------- Undo: five seconds after any save, edit or delete ----------
