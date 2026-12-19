package com.ahmed.zad

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ZadDao {
    @Insert
    suspend fun insertAccount(account: AccountEntity): Long

    @Query("SELECT * FROM accounts ORDER BY createdAt ASC")
    fun accountsFlow(): Flow<List<AccountEntity>>

    @Query("UPDATE accounts SET type = :newType WHERE type = :oldType") suspend fun renameAccountType(oldType: String, newType: String)
    @Query("SELECT EXISTS(SELECT 1 FROM accounts WHERE type = :type)") suspend fun accountTypeInUse(type: String): Boolean

    @Insert
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun transactionById(id: Long): TransactionEntity?

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransaction(id: Long)

    @Query("UPDATE transactions SET deletedAt = :whenMs WHERE id = :id")
    suspend fun softDeleteTransaction(id: Long, whenMs: Long)

    @Query("UPDATE transactions SET deletedAt = NULL WHERE id = :id")
    suspend fun restoreTransaction(id: Long)

    @Query("UPDATE transactions SET hidden = :hidden WHERE id = :id")
    suspend fun setTransactionHidden(id: Long, hidden: Boolean)

    @Update
    suspend fun updateTransaction(transaction: TransactionEntity)

    @Update
    suspend fun updateAccount(account: AccountEntity)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun deleteAccount(id: Long)


    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL ORDER BY createdAt DESC")
    fun transactionsFlow(): Flow<List<TransactionEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE deletedAt IS NULL AND createdAt >= :start AND createdAt < :end)")
    suspend fun hasTransactionsBetween(start: Long, end: Long): Boolean

    @Query("SELECT * FROM transactions WHERE deletedAt IS NULL AND type IN ('EXPENSE', 'CARD_PURCHASE') AND createdAt >= :start AND createdAt < :end ORDER BY createdAt DESC, id DESC")
    suspend fun recentCaptureRows(start: Long, end: Long): List<TransactionEntity>

    @Query("SELECT accountId FROM transactions WHERE deletedAt IS NULL AND hidden = 0 AND type = 'EXPENSE' AND accountId IN (:accountIds) ORDER BY createdAt DESC, id DESC LIMIT 1")
    suspend fun recentExpenseAccount(accountIds: List<Long>): Long?

    @Query("SELECT * FROM transactions WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun trashFlow(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM debts WHERE id = :id")
    suspend fun debtById(id: Long): DebtEntity?

    @Query("SELECT * FROM obligation_occurrences WHERE id = :id")
    suspend fun occurrenceById(id: Long): OccurrenceEntity?

    @Query("SELECT * FROM recurring_obligations WHERE id = :id")
    suspend fun obligationById(id: Long): ObligationEntity?

    @Query("SELECT receiptPath FROM transactions WHERE receiptPath IS NOT NULL")
    suspend fun allReceiptPaths(): List<String>

    @Query("SELECT receiptPath FROM transactions WHERE deletedAt IS NOT NULL AND deletedAt < :before AND receiptPath IS NOT NULL")
    suspend fun purgeableReceipts(before: Long): List<String>

    @Query("DELETE FROM transactions WHERE deletedAt IS NOT NULL AND deletedAt < :before")
    suspend fun purgeOldTrash(before: Long)

    @Insert
    suspend fun insertCategory(category: CategoryEntity)

    @Query("DELETE FROM custom_categories WHERE name = :name")
    suspend fun deleteCategory(name: String)

    @Query("SELECT * FROM custom_categories WHERE name = :name") suspend fun categoryByName(name: String): CategoryEntity?
    @Update suspend fun updateCategory(category: CategoryEntity)
    @Query("UPDATE transactions SET category = :newName WHERE category = :oldName")
    suspend fun renameTransactionCategory(oldName: String, newName: String)
    @Query("SELECT * FROM category_budgets WHERE category = :name") suspend fun budgetByCategory(name: String): BudgetEntity?

    @Query("SELECT * FROM custom_categories ORDER BY name ASC")
    fun categoriesFlow(): Flow<List<CategoryEntity>>

    @Insert
    suspend fun insertDebt(debt: DebtEntity): Long

    @Update
    suspend fun updateDebt(debt: DebtEntity)

    @Query("SELECT * FROM debts ORDER BY createdAt DESC")
    fun debtsFlow(): Flow<List<DebtEntity>>

    @Insert
    suspend fun insertDebtPayment(payment: DebtPaymentEntity): Long

    @Update suspend fun updateDebtPayment(payment: DebtPaymentEntity)
    @Query("SELECT * FROM debt_payments WHERE id = :id") suspend fun debtPaymentById(id: Long): DebtPaymentEntity?
    @Query("SELECT * FROM debt_payments WHERE debtId = :id") suspend fun paymentsForDebt(id: Long): List<DebtPaymentEntity>
    @Query("SELECT * FROM debt_payments WHERE cashTransactionId = :txId LIMIT 1") suspend fun paymentByCashTransaction(txId: Long): DebtPaymentEntity?
    @Query("SELECT * FROM debts WHERE cashTransactionId = :txId LIMIT 1") suspend fun debtByCashTransaction(txId: Long): DebtEntity?
    @Query("DELETE FROM debt_payments WHERE id = :id") suspend fun deleteDebtPaymentById(id: Long)
    @Query("DELETE FROM debt_payments WHERE debtId = :id") suspend fun deleteDebtPayments(id: Long)
    @Query("DELETE FROM debts WHERE id = :id") suspend fun deleteDebtById(id: Long)

    @Query("SELECT * FROM debt_payments ORDER BY createdAt ASC")
    fun debtPaymentsFlow(): Flow<List<DebtPaymentEntity>>

    @Insert
    suspend fun insertSalaryConfirmation(confirmation: SalaryConfirmationEntity)

    @Query("SELECT * FROM salary_confirmations ORDER BY monthKey DESC")
    fun salaryConfirmationsFlow(): Flow<List<SalaryConfirmationEntity>>

    @Query("SELECT * FROM salary_confirmations WHERE transactionId = :id LIMIT 1") suspend fun salaryByTransaction(id: Long): SalaryConfirmationEntity?
    @Query("SELECT * FROM salary_confirmations WHERE monthKey = :key") suspend fun salaryByMonth(key: String): SalaryConfirmationEntity?

    @Query("DELETE FROM salary_confirmations WHERE transactionId = :transactionId")
    suspend fun deleteSalaryConfirmationByTransaction(transactionId: Long)

    @Insert
    suspend fun insertObligation(obligation: ObligationEntity): Long

    @Update
    suspend fun updateObligation(obligation: ObligationEntity)

    @Query("SELECT * FROM recurring_obligations ORDER BY createdAt DESC")
    fun obligationsFlow(): Flow<List<ObligationEntity>>

    @Insert
    suspend fun insertOccurrence(occurrence: OccurrenceEntity): Long

    @Update
    suspend fun updateOccurrence(occurrence: OccurrenceEntity)

    @Query("SELECT * FROM obligation_occurrences WHERE obligationId = :id ORDER BY dueDate ASC")
    suspend fun occurrencesForObligation(id: Long): List<OccurrenceEntity>
    @Query("DELETE FROM obligation_occurrences WHERE obligationId = :id AND status = 'PENDING' AND dueDate >= :from")
    suspend fun clearFuturePendingOccurrences(id: Long, from: Long)
    @Query("DELETE FROM obligation_occurrences WHERE obligationId = :id") suspend fun deleteOccurrencesForObligation(id: Long)
    @Query("DELETE FROM recurring_obligations WHERE id = :id") suspend fun deleteObligationById(id: Long)

    @Query("SELECT * FROM obligation_occurrences ORDER BY dueDate ASC")
    fun occurrencesFlow(): Flow<List<OccurrenceEntity>>

    @Query("SELECT MAX(dueDate) FROM obligation_occurrences WHERE obligationId = :obligationId")
    suspend fun maxOccurrenceDueDate(obligationId: Long): Long?

    @Query("SELECT * FROM obligation_occurrences WHERE paidTransactionId = :transactionId LIMIT 1")
    suspend fun occurrenceByTransaction(transactionId: Long): OccurrenceEntity?

    @Insert
    suspend fun insertBudget(budget: BudgetEntity)

    @Query("SELECT * FROM category_budgets")
    fun budgetsFlow(): Flow<List<BudgetEntity>>

    @Query("DELETE FROM category_budgets WHERE category = :category")
    suspend fun deleteBudget(category: String)

    @Insert
    suspend fun insertPlan(plan: PlanEntity): Long

    @Update
    suspend fun updatePlan(plan: PlanEntity)

    @Query("SELECT * FROM financial_plans WHERE id = :id")
    suspend fun planById(id: Long): PlanEntity?

    @Query("UPDATE financial_plans SET status = :status WHERE id = :id")
    suspend fun updatePlanStatus(id: Long, status: String)

    @Query("UPDATE transactions SET planId = NULL WHERE planId = :planId")
    suspend fun detachPlanTransactions(planId: Long)

    @Query("DELETE FROM plan_allocation_history WHERE planId = :planId")
    suspend fun deletePlanAllocations(planId: Long)

    @Query("DELETE FROM financial_plans WHERE id = :id")
    suspend fun deletePlanById(id: Long): Int

    @Query("SELECT * FROM financial_plans ORDER BY createdAt DESC")
    fun plansFlow(): Flow<List<PlanEntity>>

    @Insert
    suspend fun insertAllocation(allocation: AllocationEntity): Long

    @Query("SELECT * FROM plan_allocation_history WHERE id = :id") suspend fun allocationById(id: Long): AllocationEntity?
    @Update suspend fun updateAllocation(allocation: AllocationEntity)
    @Query("DELETE FROM plan_allocation_history WHERE id = :id") suspend fun deleteAllocationById(id: Long)

    @Query("SELECT * FROM plan_allocation_history ORDER BY createdAt DESC")
    fun allocationsFlow(): Flow<List<AllocationEntity>>

    @Insert suspend fun insertMonthClose(row: MonthCloseEntity): Long
    @Query("SELECT * FROM month_closes ORDER BY closedAt DESC") fun monthClosesFlow(): Flow<List<MonthCloseEntity>>
    @Query("SELECT * FROM month_closes ORDER BY closedAt DESC LIMIT 1") suspend fun lastMonthClose(): MonthCloseEntity?
    @Query("SELECT * FROM month_closes WHERE id = :id") suspend fun monthCloseById(id: Long): MonthCloseEntity?
    @Query("DELETE FROM month_closes WHERE id = :id") suspend fun deleteMonthClose(id: Long)
}
