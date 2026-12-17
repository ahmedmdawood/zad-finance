package com.ahmed.zad

import androidx.room.withTransaction

internal suspend fun changePlan(db: ZadDatabase, id: Long, name: String, expression: String,
                                date: Long, status: String): Boolean {
    val target = evaluateToPiasters(expression).first
    require(name.isNotBlank() && target > 0 && status in setOf("ACTIVE", "PAUSED", "COMPLETED"))
    return db.withTransaction {
        val dao = db.dao()
        val latest = dao.planById(id) ?: return@withTransaction false
        dao.updatePlan(latest.copy(name = name.trim(), targetPiasters = target, targetExpression = expression,
            createdAt = date, status = status))
        true
    }
}

/** Deleting a plan releases earmarks without changing any real movement or account balance. */
internal suspend fun deletePlanKeepingTransactions(db: ZadDatabase, id: Long) = db.withTransaction {
    val dao = db.dao()
    dao.detachPlanTransactions(id) // Includes hidden and trashed rows that might later be restored.
    dao.deletePlanAllocations(id)
    dao.deletePlanById(id)
}

internal suspend fun editPlanAllocation(db: ZadDatabase, id: Long, expression: String, date: Long, kind: String) = db.withTransaction {
    val dao = db.dao()
    val row = requireNotNull(dao.allocationById(id)) { "التخصيص مش موجود" }
    require(kind in setOf("ALLOCATE", "WITHDRAW"))
    dao.updateAllocation(row.copy(amountPiasters = positiveAmount(expression), expression = expression, createdAt = date, kind = kind))
}

internal suspend fun removePlanAllocation(db: ZadDatabase, id: Long) { db.dao().deleteAllocationById(id) }
