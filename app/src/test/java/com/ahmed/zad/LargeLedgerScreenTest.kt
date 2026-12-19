package com.ahmed.zad

import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.withTransaction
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
@Config(sdk = [33], qualifiers = "ar-rEG-ldrtl-w393dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeLedgerScreenTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    @Before fun clearBefore() { ZadDatabase.closeInstance(); app.deleteDatabase("zad.db") }
    @After fun clearAfter() { TestVms.cancelAll(); ZadDatabase.closeInstance(); app.deleteDatabase("zad.db") }

    @Test fun exactReportAmountsAndLongAccountAndPlanNamesKeepScreenNavigable() {
        val suffix = "اسم عربي طويل جدًا لاختبار العرض ".repeat(8)
        val account = "حساب $suffix"
        val plan = "خطة $suffix"
        val db = ZadDatabase.get(app)
        runBlocking { db.withTransaction {
            val dao = db.dao()
            val id = dao.insertAccount(AccountEntity(name = account, type = "CASH", openingPiasters = 250000000000L))
            val planId = dao.insertPlan(PlanEntity(name = plan, targetPiasters = 200000000000L))
            dao.insertAllocation(AllocationEntity(planId = planId, amountPiasters = 50000000000L, kind = "ALLOCATE"))
            val monthStart = java.time.LocalDate.now().withDayOfMonth(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 99999999999L, accountId = id, category = "أكل", createdAt = monthStart + 100))
            dao.insertTransaction(TransactionEntity(type = "EXPENSE", amountPiasters = 12345678901L, accountId = id, category = "مواصلات", createdAt = monthStart + 101))
        } }
        val vm = TestVms.create(app)
        val route = mutableStateOf("reports")
        lateinit var host: android.view.View
        compose.setContent {
            host = androidx.compose.ui.platform.LocalView.current
            ZadAppTheme("gold", 0) { Surface {
                when (route.value) {
                    "reports" -> ChartsScreen(vm)
                    "accounts" -> AccountsTab(vm)
                    else -> PlansTab(vm)
                }
            } }
        }
        val exact = "١١٢٣٤٥٦٧٨٩٫٠٠ ج.م"
        await(exact)
        compose.onAllNodesWithText(exact).onFirst().assertIsDisplayed()
        capture(host, "large-report")
        compose.runOnIdle { route.value = "accounts" }
        await(account)
        compose.onNodeWithText(account).assertIsDisplayed()
        compose.onNodeWithText("١٣٧٦٥٤٣٢١١٫٠٠ ج.م").assertIsDisplayed()
        capture(host, "large-account")
        compose.runOnIdle { route.value = "plans" }
        await(plan)
        compose.onNodeWithText(plan).assertIsDisplayed()
        compose.onNodeWithText("خطة جديدة").assertIsDisplayed()
        capture(host, "large-plan")
    }

    private fun await(label: String) = compose.waitUntil(10000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
    }
    private fun capture(host: android.view.View, name: String) = compose.runOnIdle {
        val file = File("build/test-evidence/large-values/$name.png")
        file.parentFile?.mkdirs()
        screenshotOfView(host, file)
    }
}
