package com.ahmed.zad

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The undo that 2.0.8 shipped: deleting a movement offers a restore, and pressing «رجّع»
 * actually puts the movement back in the ledger. This drives the real view model, not a copy of its logic.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UndoTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun clearBefore() { ZadDatabase.closeInstance(); app.deleteDatabase("zad.db") }
    @After fun clearAfter() { TestVms.cancelAll(); ZadDatabase.closeInstance(); app.deleteDatabase("zad.db") }

    /** Idles the main looper, where viewModelScope runs, until the condition holds. */
    private fun pumpUntil(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(20)
        }
        fail("timed out waiting for $what")
    }

    private fun visibleIds(dao: ZadDao): List<Long> = runBlocking { dao.transactionsFlow().first() }.map { it.id }

    private fun seed(): Pair<ZadDao, Long> {
        val dao: ZadDao = ZadDatabase.get(app).dao()
        val accountId = runBlocking {
            dao.insertAccount(AccountEntity(name = "البنك", type = "BANK", openingPiasters = 1_000_000))
        }
        val txId = runBlocking {
            dao.insertTransaction(
                TransactionEntity(
                    type = "EXPENSE", amountPiasters = 12_500, accountId = accountId,
                    category = "أكل", note = "عصير", createdAt = System.currentTimeMillis(),
                )
            )
        }
        return dao to txId
    }

    @Test fun deletingAMovementOffersUndoAndTheUndoBringsItBack() {
        val (dao, txId) = seed()
        assertTrue("the movement starts out visible", txId in visibleIds(dao))
        val vm = TestVms.create(app)

        vm.deleteTransaction(txId)
        pumpUntil("the delete to land") { runBlocking { dao.transactionById(txId)?.deletedAt } != null }
        assertFalse("a deleted movement leaves the visible ledger", txId in visibleIds(dao))

        // The row is written inside the delete transaction and the offer is posted after it
        // commits, so the row can be visible a moment before the offer exists: wait for it.
        pumpUntil("the undo offer to appear") { vm.undo.value != null }
        val offer = vm.undo.value
        assertNotNull("deleting must offer an undo", offer)
        assertEquals("اتحذفت الحركة", offer!!.label)

        vm.performUndo()
        pumpUntil("the movement to come back") { runBlocking { dao.transactionById(txId)?.deletedAt } == null }
        assertNull("the offer is used up once the undo runs", vm.undo.value)

        val back = runBlocking { dao.transactionById(txId) }
        assertNotNull(back)
        assertEquals(12_500L, back!!.amountPiasters)
        assertEquals("أكل", back.category)
        assertTrue("the restored movement is visible again", txId in visibleIds(dao))
    }

    @Test fun ignoringTheUndoLeavesTheMovementDeleted() {
        val (dao, txId) = seed()
        val vm = TestVms.create(app)

        vm.deleteTransaction(txId)
        pumpUntil("the delete to land") { runBlocking { dao.transactionById(txId)?.deletedAt } != null }
        pumpUntil("the undo offer to appear") { vm.undo.value != null }

        vm.dismissUndo()
        assertNull("dismissing clears the offer", vm.undo.value)
        vm.performUndo()
        assertNull("undo without an offer does nothing", vm.undo.value)
        assertNotNull("the movement stays deleted", runBlocking { dao.transactionById(txId)?.deletedAt })
        assertFalse(txId in visibleIds(dao))
    }
}
