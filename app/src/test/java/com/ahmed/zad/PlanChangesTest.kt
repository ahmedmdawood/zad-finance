package com.ahmed.zad

import androidx.compose.ui.test.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlanChangesTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var db: ZadDatabase

    @Before fun setup() {
        ZadDatabase.closeInstance()
        app.deleteDatabase("zad.db")
        db = Room.inMemoryDatabaseBuilder(app, ZadDatabase::class.java).build()
    }

    @After fun close() { TestVms.cancelAll(); db.close(); ZadDatabase.closeInstance(); app.deleteDatabase("zad.db") }

    @Test fun updateKeepsExistingAllocationsAndTransaction() = runBlocking {
        val dao = db.dao()
        val id = dao.insertPlan(PlanEntity(name = "موبايل", targetPiasters = 12000, createdAt = 111L))
        val movement = dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 350, accountId = 1, planId = id))
        val allocation = AllocationEntity(planId = id, amountPiasters = 900, kind = "ALLOCATE")
        dao.insertAllocation(allocation)
        assertTrue(changePlan(db, id, " لابتوب ", "200+30", 2000L, "PAUSED"))
        val saved = checkNotNull(dao.planById(id))
        assertEquals("لابتوب", saved.name)
        assertEquals(23000L, saved.targetPiasters)
        assertEquals("200+30", saved.targetExpression)
        assertEquals(2000L, saved.createdAt)
        assertEquals("PAUSED", saved.status)
        assertEquals(id, dao.transactionById(movement)?.planId)
        assertEquals(900L, planAllocated(id, dao.allocationsFlow().first()))
    }

    @Test fun deleteClearsOnlyThisPlansLinksAndKeepsBalancesAndHistory() = runBlocking {
        val dao = db.dao()
        val plan = dao.insertPlan(PlanEntity(name = "A", targetPiasters = 500L))
        val other = dao.insertPlan(PlanEntity(name = "B", targetPiasters = 300L))
        dao.insertAllocation(AllocationEntity(planId = plan, amountPiasters = 600L, kind = "ALLOCATE"))
        dao.insertAllocation(AllocationEntity(planId = other, amountPiasters = 50L, kind = "ALLOCATE"))
        val account = AccountEntity(id = 1, name = "نقدي", type = "CASH", openingPiasters = 2500L)
        val expense = TransactionEntity(type = "EXPENSE", amountPiasters = 1000L, accountId = 1, planId = plan, note = "Keep")
        val visible = dao.insertTransaction(expense)
        val hidden = dao.insertTransaction(expense.copy(hidden = true))
        val trashed = dao.insertTransaction(expense.copy(deletedAt = 20L))
        val unrelated = dao.insertTransaction(expense.copy(planId = other))
        val before = accountBalance(account, dao.transactionsFlow().first())
        assertEquals(1, deletePlanKeepingTransactions(db, plan))
        assertNull(dao.planById(plan))
        assertEquals(listOf(other), dao.allocationsFlow().first().map { it.planId })
        assertEquals(expense.copy(id = visible, planId = null), dao.transactionById(visible))
        assertEquals(expense.copy(id = hidden, planId = null, hidden = true), dao.transactionById(hidden))
        assertEquals(expense.copy(id = trashed, planId = null, deletedAt = 20L), dao.transactionById(trashed))
        assertEquals(other, dao.transactionById(unrelated)?.planId)
        assertEquals(before, accountBalance(account, dao.transactionsFlow().first()))
    }

    @Test fun detailShowsDeleteConfirmationAndCanCancelOrEdit() {
        val id = runBlocking {
            ZadDatabase.get(app).dao().insertPlan(PlanEntity(name = "خطة اختبار", targetPiasters = 35000, targetExpression = "350"))
        }
        val vm = TestVms.create(app)
        vm.openOverlay(Overlay.PlanDetail(id))
        lateinit var hostView: android.view.View
        compose.setContent {
            hostView = androidx.compose.ui.platform.LocalView.current
            val selected = vm.overlay.collectAsState().value
            ZadAppTheme("gold", 0) { androidx.compose.material3.Surface {
                when (selected) {
                    is Overlay.EditPlan -> AddPlanScreen(vm, selected.planId)
                    is Overlay.PlanDetail -> PlanDetailScreen(vm, selected.planId)
                    else -> Unit
                }
            } }
        }
        compose.waitUntil(10000) { compose.onAllNodesWithText("حذف الخطة").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("حذف الخطة").performClick()
        compose.onNodeWithText("تحذف خطة اختبار؟").assertIsDisplayed()
        compose.onNodeWithText("إلغاء").performClick()
        compose.onNodeWithText("تحذف خطة اختبار؟").assertDoesNotExist()
        compose.onNodeWithText("تعديل الخطة").performClick()
        compose.onNodeWithText("حفظ التعديل").assertExists()
        compose.onNodeWithText("تاريخ الخطة:", substring = true).assertIsDisplayed()
        compose.onNodeWithText("تاريخ الخطة:", substring = true).performClick()
        compose.runOnIdle {
            val picker = org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.DatePickerDialog
            picker.updateDate(2026, 11, 16)
            picker.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        }
        compose.onNodeWithText("تاريخ الخطة: ١٦/١٢/٢٠٢٦").assertIsDisplayed()
        val edit = File("build/test-evidence/plan-edit.png")
        edit.parentFile?.mkdirs()
        compose.runOnIdle { screenshotOfView(hostView, edit) }
        compose.onNode(hasSetTextAction() and hasText("خطة اختبار")).performTextReplacement("الخطة بعد التعديل")
        compose.onNode(hasSetTextAction() and hasText("الخطة بعد التعديل")).assertExists()
        compose.onNodeWithText("حفظ التعديل").performSemanticsAction(SemanticsActions.OnClick)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        try {
            compose.waitUntil(10000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                compose.onAllNodesWithText("تعديل الخطة").fetchSemanticsNodes().isNotEmpty() && vm.overlay.value is Overlay.PlanDetail
            }
        } catch (e: Exception) {
            println(compose.onRoot().printToString())
            println("Stored: ${runBlocking { ZadDatabase.get(app).dao().planById(id) }}")
            throw e
        }
        val result = runBlocking { checkNotNull(ZadDatabase.get(app).dao().planById(id)) }
        assertEquals("الخطة بعد التعديل", result.name)
        assertEquals("١٦/١٢/٢٠٢٦", formatLedgerDate(result.createdAt))
    }
}
