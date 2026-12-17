package com.ahmed.zad

import androidx.room.withTransaction
import java.math.BigInteger

internal fun debtPrincipalType(direction: String) = if (direction == "LENT") "DEBT_GIVEN" else "DEBT_BORROWED"
internal fun debtPaymentType(direction: String) = if (direction == "LENT") "DEBT_COLLECTED" else "DEBT_REPAID"

private fun paidAmount(payments: List<DebtPaymentEntity>) = payments.fold(BigInteger.ZERO) { sum, p -> sum + BigInteger.valueOf(p.amountPiasters) }
private fun DebtEntity.withRemaining(payments: List<DebtPaymentEntity>): DebtEntity {
    val left = (BigInteger.valueOf(principalPiasters) - paidAmount(payments)).max(BigInteger.ZERO).toLong()
    return copy(remainingPiasters = left, settled = left == 0L)
}

internal suspend fun addDebtAndLink(db: ZadDatabase, name: String, direction: String, expression: String, accountId: Long?) = db.withTransaction {
    val dao = db.dao()
    val amount = positiveAmount(expression)
    require(name.isNotBlank() && direction in setOf("LENT", "BORROWED"))
    val now = System.currentTimeMillis()
    val movement = accountId?.let {
        dao.insertTransaction(TransactionEntity(type = debtPrincipalType(direction), amountPiasters = amount,
            amountExpression = expression, accountId = it, note = name, createdAt = now))
    }
    dao.insertDebt(DebtEntity(person = name, direction = direction, principalPiasters = amount, remainingPiasters = amount,
        expression = expression, createdAt = now, cashTransactionId = movement, cashLinkKnown = true))
}

internal suspend fun changeDebt(db: ZadDatabase, id: Long, name: String, direction: String, expression: String) = db.withTransaction {
    val dao = db.dao()
    val old = requireNotNull(dao.debtById(id)) { "الدين مش موجود" }
    val amount = positiveAmount(expression)
    val payments = dao.paymentsForDebt(id)
    require(name.isNotBlank() && direction in setOf("LENT", "BORROWED")) { "راجع الاسم ونوع الدين" }
    require(BigInteger.valueOf(amount) >= paidAmount(payments)) { "أصل الدين مينفعش يبقى أقل من إجمالي الدفعات" }
    require(direction == old.direction || old.cashLinkKnown && payments.all { it.cashLinkKnown }) {
        "اتجاه الدين القديم غير قابل للتغيير لأن حركات حسابه غير مربوطة بدقة."
    }
    old.cashTransactionId?.let { txId -> dao.transactionById(txId)?.let { tx ->
        dao.updateTransaction(tx.copy(type = debtPrincipalType(direction), amountPiasters = amount,
            amountExpression = expression, note = name))
    } }
    for (payment in payments) payment.cashTransactionId?.let { txId -> dao.transactionById(txId)?.let { tx ->
        dao.updateTransaction(tx.copy(type = debtPaymentType(direction), note = name))
    } }
    dao.updateDebt(old.copy(person = name, direction = direction, principalPiasters = amount, expression = expression).withRemaining(payments))
}

internal suspend fun saveDebtPayment(db: ZadDatabase, debtId: Long, existingId: Long?, expression: String, accountId: Long?) = db.withTransaction {
    val dao = db.dao()
    val debt = requireNotNull(dao.debtById(debtId)) { "الدين مش موجود" }
    val amount = positiveAmount(expression)
    val payments = dao.paymentsForDebt(debtId)
    val old = existingId?.let { id -> requireNotNull(payments.firstOrNull { it.id == id }) { "الدفعة مش موجودة" } }
    val others = payments.filterNot { it.id == existingId }
    require(paidAmount(others) + BigInteger.valueOf(amount) <= BigInteger.valueOf(debt.principalPiasters)) { "الدفعة أكبر من باقي الدين" }
    val date = old?.createdAt ?: System.currentTimeMillis()
    val tx = old?.cashTransactionId?.let { dao.transactionById(it) }
    val linked = when {
        old != null && !old.cashLinkKnown -> old.cashTransactionId // Never guess legacy links or create a second movement.
        accountId == null -> { if (tx != null) dao.softDeleteTransaction(tx.id, System.currentTimeMillis()); null }
        tx == null -> dao.insertTransaction(TransactionEntity(type = debtPaymentType(debt.direction), amountPiasters = amount,
            amountExpression = expression, accountId = accountId, note = debt.person, createdAt = date))
        else -> { dao.updateTransaction(tx.copy(amountPiasters = amount, amountExpression = expression, accountId = accountId)); tx.id }
    }
    val edited = DebtPaymentEntity(id = old?.id ?: 0, debtId = debtId, amountPiasters = amount, createdAt = date,
        cashTransactionId = linked, cashLinkKnown = old?.cashLinkKnown ?: true, expression = expression)
    if (old == null) dao.insertDebtPayment(edited) else dao.updateDebtPayment(edited)
    dao.updateDebt(debt.withRemaining(others + edited))
}

internal suspend fun removeDebtPayment(db: ZadDatabase, id: Long) = db.withTransaction {
    val dao = db.dao()
    val payment = requireNotNull(dao.debtPaymentById(id)) { "الدفعة مش موجودة" }
    val debt = requireNotNull(dao.debtById(payment.debtId)) { "الدين مش موجود" }
    payment.cashTransactionId?.let { dao.softDeleteTransaction(it, System.currentTimeMillis()) }
    dao.deleteDebtPaymentById(id)
    dao.updateDebt(debt.withRemaining(dao.paymentsForDebt(debt.id)))
}

internal suspend fun removeDebt(db: ZadDatabase, id: Long) = db.withTransaction {
    val dao = db.dao()
    val debt = requireNotNull(dao.debtById(id)) { "الدين مش موجود" }
    val now = System.currentTimeMillis()
    debt.cashTransactionId?.let { dao.softDeleteTransaction(it, now) }
    dao.paymentsForDebt(id).forEach { it.cashTransactionId?.let { tx -> dao.softDeleteTransaction(tx, now) } }
    dao.deleteDebtPayments(id)
    dao.deleteDebtById(id)
}

/** Called inside the same transaction as a full-log edit so both ledgers agree. */
internal suspend fun syncEditedCashMovement(dao: ZadDao, row: TransactionEntity) {
    dao.paymentByCashTransaction(row.id)?.let { payment ->
        val debt = checkNotNull(dao.debtById(payment.debtId))
        val payments = dao.paymentsForDebt(debt.id)
        val changed = payment.copy(amountPiasters = row.amountPiasters, expression = row.amountExpression, createdAt = row.createdAt)
        require(paidAmount(payments.filterNot { it.id == payment.id } + changed) <= BigInteger.valueOf(debt.principalPiasters)) {
            "الدفعة أكبر من باقي الدين"
        }
        dao.updateDebtPayment(changed)
        dao.updateDebt(debt.withRemaining(payments.filterNot { it.id == payment.id } + changed))
    }
    dao.debtByCashTransaction(row.id)?.let { debt ->
        val payments = dao.paymentsForDebt(debt.id)
        require(BigInteger.valueOf(row.amountPiasters) >= paidAmount(payments)) { "أصل الدين مينفعش يبقى أقل من إجمالي الدفعات" }
        dao.updateDebt(debt.copy(principalPiasters = row.amountPiasters, expression = row.amountExpression,
            createdAt = row.createdAt).withRemaining(payments))
    }
    dao.occurrenceByTransaction(row.id)?.let { dao.updateOccurrence(it.copy(paidAmountPiasters = row.amountPiasters)) }
}

internal suspend fun removeCashMovementKeepingDebtWhenPrincipal(dao: ZadDao, id: Long) {
    dao.paymentByCashTransaction(id)?.let { payment ->
        val debt = dao.debtById(payment.debtId)
        dao.deleteDebtPaymentById(payment.id)
        if (debt != null) dao.updateDebt(debt.withRemaining(dao.paymentsForDebt(debt.id)))
    }
    dao.debtByCashTransaction(id)?.let { dao.updateDebt(it.copy(cashTransactionId = null)) }
}

internal fun positiveAmount(expression: String): Long = evaluateToPiasters(expression).first.also {
    require(it > 0L) { "المبلغ لازم يكون أكبر من صفر" }
}
