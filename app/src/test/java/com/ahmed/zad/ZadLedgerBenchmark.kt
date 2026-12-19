package com.ahmed.zad

import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZonedDateTime
import kotlin.random.Random

/** Opt-in host comparison; not a device frame-time or startup benchmark. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-ldrtl-w393dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ZadLedgerBenchmark {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val readings = linkedMapOf<String, MutableList<Double>>()
    private lateinit var db: ZadDatabase

    @Before fun prepare() {
        Assume.assumeTrue("Set ZAD_RUN_BENCH=1 to run", System.getenv("ZAD_RUN_BENCH") == "1")
        ZadDatabase.closeInstance()
        app.deleteDatabase("zad.db")
        ZadPrefs(app).apply { userName = "اختبار الأداء"; dailyReminderEnabled = false; privacyHidden = false; appLockEnabled = false }
        db = ZadDatabase.get(app)
        runBlocking { seed() }
    }

    @After fun clean() { TestVms.cancelAll(); if (::db.isInitialized) { ZadDatabase.closeInstance(); app.deleteDatabase("zad.db") } }

    private suspend fun seed() = db.withTransaction {
        val dao = db.dao()
        val now = ZonedDateTime.now().minusMinutes(2)
        val dates = (0L..11L).map { now.minusMonths(it).toInstant().toEpochMilli() }
        val accounts = listOf("CASH", "BANK", "EWALLET", "CASH", "BANK", "CREDIT")
        accounts.forEachIndexed { index, type -> dao.insertAccount(AccountEntity(id = index + 1L, name = "حساب ${index + 1}", type = type, openingPiasters = 250000000L)) }
        val cats = EXPENSE_CATEGORIES + List(50 - EXPENSE_CATEGORIES.size) { "فئة اختبار $it" }
        cats.filterNot { it in EXPENSE_CATEGORIES }.forEach { dao.insertCategory(CategoryEntity(it, "ن", "#77590E")) }
        cats.take(10).forEach { dao.insertBudget(BudgetEntity(it, 850000)) }
        repeat(9) { dao.insertDebt(DebtEntity(person = "شخص $it", direction = if (it % 2 == 0) "BORROWED" else "LENT", principalPiasters = 40000, remainingPiasters = 30000)) }
        repeat(8) {
            val o = dao.insertObligation(ObligationEntity(title = "التزام $it", amountPiasters = 20000, cycle = "MONTHLY", startDate = dates.last()))
            dates.take(3).forEach { stamp -> dao.insertOccurrence(OccurrenceEntity(obligationId = o, dueDate = stamp, status = "PENDING")) }
        }
        repeat(6) {
            val p = dao.insertPlan(PlanEntity(name = "خطة $it", targetPiasters = 7000000))
            dao.insertAllocation(AllocationEntity(planId = p, amountPiasters = 150000, kind = "ALLOCATE"))
        }
        val rand = Random(1782)
        repeat(20000) { i ->
            val slot = rand.nextInt(100)
            val kind = when { slot < 77 -> "EXPENSE"; slot < 89 -> "TRANSFER"; slot < 96 -> "INCOME"; else -> "CARD_PURCHASE" }
            val from = if (kind == "CARD_PURCHASE") 6L else rand.nextLong(1, 6)
            val other = if (kind == "TRANSFER") (from % 5) + 1 else null
            val stamp = dates[i % dates.size] - (i / dates.size) * 1000L
            dao.insertTransaction(TransactionEntity(type = kind, accountId = from, toAccountId = other,
                amountPiasters = rand.nextLong(500, 80000), category = if (kind == "EXPENSE") cats[rand.nextInt(cats.size)] else "أخرى",
                note = if (i == 0) "مرجع مرئي" else if (i == 300) "تجربة البحث الوحيدة" else "ملاحظة حركة $i",
                hidden = i % 251 == 0 && i > 0, createdAt = stamp))
        }
    }

    @Test fun measureLedgerAndCompose() {
        val vm = TestVms.create(app)
        val screen = mutableStateOf("home")
        val from = System.nanoTime()
        compose.setContent {
            ZadAppTheme("gold", 0) { Surface {
                when (screen.value) {
                    "home" -> HomeTab(vm)
                    "log" -> FullLogScreen(vm)
                    else -> ChartsScreen(vm)
                }
            } }
        }
        waitReady { vm.transactions.value.size == 20000 && hasTextOnUi("اختبار الأداء") }
        record("home_open_to_ready", from)
        repeat(3) {
            sample("log_open_warm") {
                compose.runOnIdle { screen.value = "log" }
                waitReady { hasTextOnUi("مرجع مرئي") }
            }
            sample("log_scroll_jump") {
                compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)).performScrollToIndex(75 + it * 30)
                compose.waitForIdle()
            }
            val list = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
            list.performScrollToIndex(0)
            sample("log_search_to_result") {
                val field = compose.onNode(hasSetTextAction() and hasText("بحث في السجل"))
                field.performTextReplacement("تجربة البحث الوحيدة")
                waitReady { hasTextOnUi("تجربة البحث الوحيدة", excludeInputs = true) }
                field.performTextClearance()
            }
            sample("reports_open_warm") {
                compose.runOnIdle { screen.value = "reports" }
                waitReady { vm.monthlyExpenseSeries.value.size == 6 && hasTextOnUi("مقارنة الشهور (مصاريف)") }
            }
        }
        runBlocking {
            val dao = db.dao()
            val accounts = dao.accountsFlow().first()
            val rows = dao.transactionsFlow().first()
            assertEquals(20000, rows.size)
            repeat(9) {
                sampleSuspend("read_ledger_sql") { assertEquals(20000, dao.transactionsFlow().first().size) }
                sample("calculate_six_balances") { check(accounts.sumOf { accountBalance(it, rows) } != 0L) }
                sample("scan_search_arabic_text") { assertEquals(1, rows.count { it.note.contains("تجربة البحث الوحيدة", true) || it.category.contains("تجربة البحث الوحيدة", true) || containsMoney(it.amountPiasters, "تجربة البحث الوحيدة") }) }
            }
            repeat(9) {
                sampleSuspend("save_new_expense_commit") {
                    assertEquals(ExpenseSave.SAVED, saveQuickExpense(db, TransactionEntity(type = "EXPENSE", amountPiasters = 2150, accountId = 1), true))
                }
            }
        }
        for ((name, values) in readings) {
            val samples = values.joinToString(",") { java.lang.String.format(java.util.Locale.US, "%.3f", it) }
            println("ZAD_BENCH $name=$samples")
        }
    }

    private fun hasTextOnUi(label: String, excludeInputs: Boolean = false): Boolean {
        val matcher = if (excludeInputs) hasText(label) and !hasSetTextAction() else hasText(label)
        return compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitReady(predicate: () -> Boolean) = compose.waitUntil(18000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        predicate()
    }

    private fun record(label: String, start: Long) { readings.getOrPut(label) { mutableListOf() }.add((System.nanoTime() - start) / 1_000_000.0) }
    private inline fun sample(label: String, run: () -> Unit) { val start = System.nanoTime(); run(); record(label, start) }
    private suspend inline fun sampleSuspend(label: String, run: suspend () -> Unit) { val start = System.nanoTime(); run(); record(label, start) }
}
