package com.ahmed.zad

import androidx.room.Room
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LedgerChangesTest {
    private lateinit var db: ZadDatabase
    private val dao get() = db.dao()
    @Before fun open() { db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), ZadDatabase::class.java).build() }
    @After fun close() { db.close() }

    @Test fun deletingDebtReversesLinkedPrincipalAndPaymentsButPreservesUnrelatedRows() = runBlocking {
        val account = AccountEntity(id = 1L, name = "الكاش", type = "CASH", openingPiasters = 100000)
        dao.insertAccount(account)
        val debtId = addDebtAndLink(db, "محمد", "LENT", "300", 1)
        saveDebtPayment(db, debtId, null, "75", 1)
        val alive = dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 2300, accountId = 1))
        assertEquals(77500L - 2300L, accountBalance(account, dao.transactionsFlow().first()))
        val linked = dao.transactionsFlow().first().filter { it.id != alive }.map { it.id }
        removeDebt(db, debtId)
        assertNull(dao.debtById(debtId))
        assertTrue(dao.paymentsForDebt(debtId).isEmpty())
        assertEquals(listOf(alive), dao.transactionsFlow().first().map { it.id })
        assertEquals(97700L, accountBalance(account, dao.transactionsFlow().first()))
        assertTrue(linked.all { id -> dao.transactionById(id)?.deletedAt != null })
    }

    @Test fun debtPaymentEditAndDeleteSynchronizeRemainingAndCash() = runBlocking {
        val account = AccountEntity(id = 2, name = "الكاش", type = "CASH", openingPiasters = 10000)
        val id = addDebtAndLink(db, "علي", "BORROWED", "300", 2)
        saveDebtPayment(db, id, null, "50", 2)
        val payment = dao.paymentsForDebt(id).single()
        saveDebtPayment(db, id, payment.id, "80", 2)
        assertEquals(22000L, dao.debtById(id)?.remainingPiasters)
        assertEquals(8000L, dao.transactionById(checkNotNull(payment.cashTransactionId))?.amountPiasters)
        assertEquals(32000L, accountBalance(account, dao.transactionsFlow().first()))
        removeDebtPayment(db, payment.id)
        assertEquals(30000L, dao.debtById(id)?.remainingPiasters)
        assertEquals(40000L, accountBalance(account, dao.transactionsFlow().first()))
    }

    @Test fun legacyPaymentsUpdateTheirDebtWithoutGuessingTheUnlinkedAccountMovement() = runBlocking {
        val debt = dao.insertDebt(DebtEntity(person = "قديم", direction = "LENT", principalPiasters = 9000, remainingPiasters = 7000))
        val payment = dao.insertDebtPayment(DebtPaymentEntity(debtId = debt, amountPiasters = 2000))
        val unrelated = dao.insertTransaction(TransactionEntity(type = "DEBT_COLLECTED", amountPiasters = 2000, accountId = 1, note = "قديم"))
        saveDebtPayment(db, debt, payment, "30", 1)
        assertEquals(6000L, dao.debtById(debt)?.remainingPiasters)
        assertEquals(2000L, dao.transactionById(unrelated)?.amountPiasters)
        assertEquals(1, dao.transactionsFlow().first().size)
    }

    @Test fun obligationPaymentEditAndCancellationStayInSyncThenDeletingTemplateKeepsPriorPayment() = runBlocking {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        saveObligation(db, null, "إيجار", "600", "MONTHLY", null, start)
        val obligation = dao.obligationsFlow().first().single()
        val first = dao.occurrencesForObligation(obligation.id).first()
        saveOccurrencePayment(db, first.id, "600", 1, edit = false)
        val tx = checkNotNull(dao.occurrenceById(first.id)?.paidTransactionId)
        saveOccurrencePayment(db, first.id, "625", 1, edit = true)
        assertEquals(62500L, dao.transactionById(tx)?.amountPiasters)
        assertEquals(62500L, dao.occurrenceById(first.id)?.paidAmountPiasters)
        cancelOccurrencePayment(db, first.id)
        assertEquals("PENDING", dao.occurrenceById(first.id)?.status)
        assertNotNull(dao.transactionById(tx)?.deletedAt)
        val another = dao.occurrencesForObligation(obligation.id)[1]
        saveOccurrencePayment(db, another.id, "600", 1, false)
        val independent = checkNotNull(dao.occurrenceById(another.id)?.paidTransactionId)
        deleteRecurringObligation(db, obligation.id)
        assertTrue(dao.occurrencesForObligation(obligation.id).isEmpty())
        assertNull(dao.obligationById(obligation.id))
        assertEquals(60000L, dao.transactionById(independent)?.amountPiasters)
        assertNull(dao.transactionById(independent)?.deletedAt)
        refillObligations(db)
        assertTrue(dao.occurrencesForObligation(obligation.id).isEmpty())
    }

    @Test fun fullLogAmountAndDateEditsUpdateTheLinkedDebtPayment() = runBlocking {
        val debt = addDebtAndLink(db, "رامي", "LENT", "300", null)
        saveDebtPayment(db, debt, null, "20", 1)
        val payment = dao.paymentsForDebt(debt).single()
        val cash = checkNotNull(dao.transactionById(checkNotNull(payment.cashTransactionId)))
        val changed = cash.copy(amountPiasters = 3500, createdAt = 123L, amountExpression = "35")
        db.withTransaction {
            syncEditedCashMovement(dao, changed)
            dao.updateTransaction(changed)
        }
        assertEquals(26500L, dao.debtById(debt)?.remainingPiasters)
        assertEquals(123L, dao.debtPaymentById(payment.id)?.createdAt)
        assertEquals(changed, dao.transactionById(changed.id))
    }

    @Test fun refillingLegacyRecurringScheduleDoesNotAddSecondDueDateInSameMonth() = runBlocking {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun day(date: LocalDate): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val template = dao.insertObligation(ObligationEntity(title = "اختبار", amountPiasters = 10L,
            cycle = "MONTHLY", startDate = day(today.minusMonths(2).withDayOfMonth(25))))
        val oldNext = today.plusMonths(1).withDayOfMonth(23)
        dao.insertOccurrence(OccurrenceEntity(obligationId = template, dueDate = day(oldNext), status = "PENDING"))
        refillObligations(db)
        val sameMonth = dao.occurrencesForObligation(template).filter {
            java.time.YearMonth.from(java.time.Instant.ofEpochMilli(it.dueDate).atZone(zone)) == java.time.YearMonth.from(oldNext)
        }
        assertEquals(listOf(day(oldNext)), sameMonth.map { it.dueDate })
    }

    @Test fun changingCategoryMovesBudgetsAndHistoryAndDeletingAllocationReleasesEarmark() = runBlocking {
        dao.insertCategory(CategoryEntity("Old", "١", "#111111"))
        dao.insertBudget(BudgetEntity("Old", 1000L))
        val tx = dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 1, accountId = 1, category = "Old", deletedAt = 1L))
        editCategoryAndUsage(db, "Old", "New", "٢")
        assertNull(dao.categoryByName("Old"))
        assertEquals("٢", dao.categoryByName("New")?.icon)
        assertEquals("New", dao.transactionById(tx)?.category)
        assertEquals(1000L, dao.budgetByCategory("New")?.limitPiasters)
        val p = dao.insertPlan(PlanEntity(name = "خطة", targetPiasters = 1500L))
        val allocation = dao.insertAllocation(AllocationEntity(planId = p, amountPiasters = 500L, kind = "ALLOCATE"))
        editPlanAllocation(db, allocation, "10", 0, "ALLOCATE")
        assertEquals(1000L, planAllocated(p, dao.allocationsFlow().first()))
        removePlanAllocation(db, allocation)
        assertEquals(0L, planAllocated(p, dao.allocationsFlow().first()))
        assertEquals("New", dao.transactionById(tx)?.category)
    }
}
